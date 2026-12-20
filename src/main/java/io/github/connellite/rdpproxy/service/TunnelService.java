package io.github.connellite.rdpproxy.service;

import io.github.connellite.rdpproxy.service.proxy.RelayHandler;
import io.github.connellite.rdpproxy.entity.Settings;
import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.proxy.ProxyConnectionEvent;
import io.netty.handler.proxy.Socks5ProxyHandler;
import io.netty.resolver.NoopAddressResolverGroup;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

@Service
public final class TunnelService implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(TunnelService.class);
    private static final int TIMEOUT = 15_000;
    private final EventLoopGroup loops = new MultiThreadIoEventLoopGroup(1, NioIoHandler.newFactory());
    private final EventLoop loop = loops.next();
    private final ExecutorService resolver = Executors.newVirtualThreadPerTaskExecutor();
    private Run current;

    private final class Run {
        final DefaultChannelGroup channels = new DefaultChannelGroup(loop, true);
        final CompletableFuture<Integer> started = new CompletableFuture<>();
        final Settings settings;
        final Consumer<Boolean> sessionStatus;
        InetSocketAddress proxy;

        Run(Settings settings, Consumer<Boolean> sessionStatus) {
            this.settings = settings;
            this.sessionStatus = sessionStatus;
        }

        void bind(InetSocketAddress local) {
            log.debug("Binding TCP listener");
            try {
                var listener = new ServerBootstrap().group(loops).channelFactory(NioServerSocketChannel::new)
                    .childOption(ChannelOption.AUTO_READ, false)
                    .childOption(ChannelOption.TCP_NODELAY, true)
                    .childHandler(new ChannelInitializer<>() {
                        @Override protected void initChannel(Channel client) {
                            channels.add(client);
                            if (current == Run.this) connect(client);
                        }
                    }).bind(local);
                channels.add(listener.channel());
                listener.addListener(done -> {
                    if (!done.isSuccess()) fail(done.cause());
                    else started.complete(((InetSocketAddress) listener.channel().localAddress()).getPort());
                });
            } catch (Throwable error) {
                fail(error);
            }
        }

        void fail(Throwable error) {
            if (current == this) {
                current = null;
                channels.close();
                log.warn("Listener startup failed: {}", error.getClass().getSimpleName());
                started.completeExceptionally(error);
            }
        }

        void connect(Channel client) {
            log.debug("Negotiating SOCKS5 for channel {}", client.id());
            var socks = new Socks5ProxyHandler(proxy, settings.user(), settings.password());
            socks.setConnectTimeoutMillis(TIMEOUT);
            var target = InetSocketAddress.createUnresolved(Settings.host(settings.target()),
                Integer.parseInt(settings.targetPort()));
            var remote = new Bootstrap().group(loop).channelFactory(NioSocketChannel::new)
                .resolver(NoopAddressResolverGroup.INSTANCE)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, TIMEOUT)
                .option(ChannelOption.TCP_NODELAY, true)
                .option(ChannelOption.AUTO_READ, false)
                .handler(new ChannelInitializer<Channel>() {
                    @Override protected void initChannel(Channel channel) {
                        channel.pipeline().addLast(socks, new RelayHandler(client) {
                            @Override public void userEventTriggered(ChannelHandlerContext ctx, Object event) {
                                if (event instanceof ProxyConnectionEvent && current == Run.this) {
                                    log.debug("SOCKS5 tunnel established for channel {}", client.id());
                                    sessionStatus.accept(true);
                                    client.read();
                                    ctx.read();
                                }
                            }

                            @Override public void exceptionCaught(ChannelHandlerContext ctx, Throwable error) {
                                log.debug("Channel {} failed: {}", client.id(), error.getClass().getSimpleName());
                                if (current == Run.this) sessionStatus.accept(false);
                                super.exceptionCaught(ctx, error);
                            }
                        });
                    }
                }).connect(target);
            channels.add(remote.channel());
            client.pipeline().addLast(new RelayHandler(remote.channel()));
            client.closeFuture().addListener(done -> remote.channel().close());
            remote.channel().closeFuture().addListener(done -> client.close());
            remote.addListener(done -> {
                if (!done.isSuccess()) {
                    if (current == Run.this) sessionStatus.accept(false);
                    client.close();
                }
            });
        }
    }

    public CompletableFuture<Integer> start(Settings settings, Consumer<Boolean> sessionStatus) {
        var run = new Run(settings, sessionStatus);
        loop.execute(() -> {
            if (current != null || !settings.valid()) {
                run.started.completeExceptionally(new IllegalStateException());
                return;
            }
            log.debug("Resolving listener and SOCKS5 addresses");
            current = run;
            // Keep name resolution off both the FX thread and Netty's event loop.
            CompletableFuture.supplyAsync(() -> {
                var local = new InetSocketAddress(Settings.host(settings.local()), Integer.parseInt(settings.localPort()));
                run.proxy = new InetSocketAddress(Settings.host(settings.proxy()), Integer.parseInt(settings.proxyPort()));
                if (local.isUnresolved() || run.proxy.isUnresolved()) throw new IllegalArgumentException();
                return local;
            }, resolver).orTimeout(TIMEOUT, TimeUnit.MILLISECONDS).whenCompleteAsync((local, error) -> {
                if (current != run) return;
                if (error != null) run.fail(error);
                else run.bind(local);
            }, loop);
        });
        return run.started;
    }

    public CompletableFuture<Void> stop() {
        var result = new CompletableFuture<Void>();
        loop.execute(() -> {
            Run run = current;
            current = null;
            if (run == null) {
                result.complete(null);
                return;
            }
            log.debug("Stopping listener, closing {} channels", run.channels.size());
            run.started.cancel(false);
            run.channels.close().addListener(done -> {
                if (done.isSuccess()) result.complete(null);
                else result.completeExceptionally(done.cause());
            });
        });
        return result;
    }

    @Override public void close() {
        try {
            stop().join();
        } finally {
            log.debug("Shutting down resolver and Netty event loop");
            resolver.shutdownNow();
            loops.shutdownGracefully(0, 3, TimeUnit.SECONDS).syncUninterruptibly();
        }
    }
}
