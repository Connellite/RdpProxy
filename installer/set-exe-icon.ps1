# Writes installer/assets/logo.ico and VERSIONINFO into the native executable.
param(
    [string]$Exe = (Join-Path $PSScriptRoot '..\target\RdpProxy.exe'),
    [string]$Ico = (Join-Path $PSScriptRoot 'assets\logo.ico'),
    [string]$Version = '1.0.0'
)

$ErrorActionPreference = 'Stop'
$Exe = (Resolve-Path -LiteralPath $Exe).Path
$Ico = (Resolve-Path -LiteralPath $Ico).Path

Add-Type -TypeDefinition @'
using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;

public static class ExeResources {
    [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    static extern IntPtr BeginUpdateResource(string pFileName, bool bDeleteExistingResources);

    [DllImport("kernel32.dll", SetLastError = true)]
    static extern bool UpdateResource(IntPtr hUpdate, IntPtr lpType, IntPtr lpName, ushort wLanguage, byte[] lpData, uint cbData);

    [DllImport("kernel32.dll", SetLastError = true)]
    static extern bool EndUpdateResource(IntPtr hUpdate, bool fDiscard);

    public static void Set(string exePath, string icoPath, string version) {
        IntPtr update = BeginUpdateResource(exePath, false);
        if (update == IntPtr.Zero) throw new InvalidOperationException("BeginUpdateResource failed: " + Marshal.GetLastWin32Error());

        try {
            WriteIcon(update, icoPath);
            byte[] versionInfo = BuildVersionInfo(version);
            if (!UpdateResource(update, (IntPtr)16, (IntPtr)1, 0, versionInfo, (uint)versionInfo.Length)) {
                throw new InvalidOperationException("UpdateResource RT_VERSION failed: " + Marshal.GetLastWin32Error());
            }
            if (!EndUpdateResource(update, false)) {
                throw new InvalidOperationException("EndUpdateResource failed: " + Marshal.GetLastWin32Error());
            }
            update = IntPtr.Zero;
        } finally {
            if (update != IntPtr.Zero) EndUpdateResource(update, true);
        }
    }

    static void WriteIcon(IntPtr update, string icoPath) {
        byte[] ico = File.ReadAllBytes(icoPath);
        if (ico.Length < 6) throw new InvalidDataException("ICO file is too small");
        ushort count = BitConverter.ToUInt16(ico, 4);
        if (count == 0) throw new InvalidDataException("ICO file has no images");

        byte[] group = new byte[6 + (14 * count)];
        Buffer.BlockCopy(ico, 0, group, 0, 6);
        for (int i = 0; i < count; i++) {
            int entry = 6 + (16 * i);
            uint size = BitConverter.ToUInt32(ico, entry + 8);
            uint offset = BitConverter.ToUInt32(ico, entry + 12);
            byte[] image = new byte[size];
            Buffer.BlockCopy(ico, (int)offset, image, 0, (int)size);
            ushort id = (ushort)(i + 1);
            if (!UpdateResource(update, (IntPtr)3, (IntPtr)id, 0, image, size)) {
                throw new InvalidOperationException("UpdateResource RT_ICON failed: " + Marshal.GetLastWin32Error());
            }
            int groupEntry = 6 + (14 * i);
            Buffer.BlockCopy(ico, entry, group, groupEntry, 12);
            BitConverter.GetBytes(id).CopyTo(group, groupEntry + 12);
        }
        if (!UpdateResource(update, (IntPtr)14, (IntPtr)1, 0, group, (uint)group.Length)) {
            throw new InvalidOperationException("UpdateResource RT_GROUP_ICON failed: " + Marshal.GetLastWin32Error());
        }
    }

    static byte[] BuildVersionInfo(string version) {
        uint[] parts = ParseVersion(version);
        var root = new Block("VS_VERSION_INFO", 0, FixedFileInfo(parts));
        var stringFileInfo = new Block("StringFileInfo", 1, null);
        var table = new Block("040904B0", 1, null);
        table.Children.Add(StringBlock("CompanyName", "io.github.connellite"));
        table.Children.Add(StringBlock("FileDescription", "RdpProxy"));
        table.Children.Add(StringBlock("FileVersion", version));
        table.Children.Add(StringBlock("InternalName", "RdpProxy"));
        table.Children.Add(StringBlock("LegalCopyright", "Copyright (c) io.github.connellite"));
        table.Children.Add(StringBlock("OriginalFilename", "RdpProxy.exe"));
        table.Children.Add(StringBlock("ProductName", "RdpProxy"));
        table.Children.Add(StringBlock("ProductVersion", version));
        stringFileInfo.Children.Add(table);
        var varFileInfo = new Block("VarFileInfo", 1, null);
        var translation = new Block("Translation", 0, BitConverter.GetBytes(0x04B00409));
        varFileInfo.Children.Add(translation);
        root.Children.Add(stringFileInfo);
        root.Children.Add(varFileInfo);
        return root.ToArray();
    }

    static uint[] ParseVersion(string version) {
        string[] raw = version.Split('.');
        uint[] parts = new uint[4];
        for (int i = 0; i < raw.Length && i < 4; i++) parts[i] = uint.Parse(raw[i]);
        return parts;
    }

    static byte[] FixedFileInfo(uint[] parts) {
        var data = new byte[52];
        WriteUInt32(data, 0, 0xFEEF04BD);
        WriteUInt32(data, 4, 0x00010000);
        WriteUInt32(data, 8, (parts[0] << 16) | parts[1]);
        WriteUInt32(data, 12, (parts[2] << 16) | parts[3]);
        WriteUInt32(data, 16, (parts[0] << 16) | parts[1]);
        WriteUInt32(data, 20, (parts[2] << 16) | parts[3]);
        WriteUInt32(data, 24, 0x3F);
        WriteUInt32(data, 28, 0);
        WriteUInt32(data, 32, 0x00040004);
        WriteUInt32(data, 36, 0x00000001);
        return data;
    }

    static Block StringBlock(string key, string value) {
        return new Block(key, 1, Encoding.Unicode.GetBytes(value + "\0"), (ushort)(value.Length + 1));
    }

    static void WriteUInt32(byte[] data, int offset, uint value) {
        BitConverter.GetBytes(value).CopyTo(data, offset);
    }

    sealed class Block {
        public readonly string Key;
        public readonly ushort Type;
        public readonly byte[] Value;
        public readonly ushort ValueLength;
        public readonly List<Block> Children = new List<Block>();

        public Block(string key, ushort type, byte[] value, ushort valueLength = 0) {
            Key = key;
            Type = type;
            Value = value ?? new byte[0];
            ValueLength = valueLength != 0 ? valueLength : (ushort)Value.Length;
        }

        public byte[] ToArray() {
            var stream = new MemoryStream();
            Write(stream);
            return stream.ToArray();
        }

        public void Write(Stream stream) {
            long start = stream.Position;
            stream.Write(new byte[6], 0, 6);
            WriteUnicode(stream, Key);
            Align(stream);
            stream.Write(Value, 0, Value.Length);
            foreach (var child in Children) {
                Align(stream);
                child.Write(stream);
            }
            long end = stream.Position;
            ushort length = (ushort)(end - start);
            stream.Position = start;
            stream.Write(BitConverter.GetBytes(length), 0, 2);
            stream.Write(BitConverter.GetBytes(ValueLength), 0, 2);
            stream.Write(BitConverter.GetBytes(Type), 0, 2);
            stream.Position = end;
        }

        static void WriteUnicode(Stream stream, string text) {
            byte[] bytes = Encoding.Unicode.GetBytes(text + "\0");
            stream.Write(bytes, 0, bytes.Length);
        }

        static void Align(Stream stream) {
            while ((stream.Position % 4) != 0) stream.WriteByte(0);
        }
    }
}
'@

[ExeResources]::Set($Exe, $Ico, $Version)
Write-Output "Icon and version metadata written to $Exe"
