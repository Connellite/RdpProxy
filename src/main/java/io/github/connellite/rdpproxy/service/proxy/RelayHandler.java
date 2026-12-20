package io.github.connellite.rdpproxy.service.proxy;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;

// One outstanding read per direction bounds buffering when one peer is slow.
public class RelayHandler extends ChannelInboundHandlerAdapter {
    private final Channel peer;

    public RelayHandler(Channel peer) {
        this.peer = peer;
    }

    @Override public void channelRead(ChannelHandlerContext ctx, Object data) {
        peer.writeAndFlush(data).addListener(sent -> {
            if (sent.isSuccess()) ctx.read();
            else ctx.close();
        });
    }

    @Override public void exceptionCaught(ChannelHandlerContext ctx, Throwable error) {
        ctx.close();
    }
}
