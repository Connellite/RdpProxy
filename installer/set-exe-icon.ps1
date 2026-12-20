# Writes installer/assets/logo.ico into the native executable.
param(
    [string]$Exe = (Join-Path $PSScriptRoot '..\target\RdpProxy.exe'),
    [string]$Ico = (Join-Path $PSScriptRoot 'assets\logo.ico')
)

$ErrorActionPreference = 'Stop'
$Exe = (Resolve-Path -LiteralPath $Exe).Path
$Ico = (Resolve-Path -LiteralPath $Ico).Path

Add-Type -TypeDefinition @'
using System;
using System.IO;
using System.Runtime.InteropServices;

public static class ExeIcon {
    [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    static extern IntPtr BeginUpdateResource(string pFileName, bool bDeleteExistingResources);

    [DllImport("kernel32.dll", SetLastError = true)]
    static extern bool UpdateResource(IntPtr hUpdate, IntPtr lpType, IntPtr lpName, ushort wLanguage, byte[] lpData, uint cbData);

    [DllImport("kernel32.dll", SetLastError = true)]
    static extern bool EndUpdateResource(IntPtr hUpdate, bool fDiscard);

    public static void Set(string exePath, string icoPath) {
        byte[] ico = File.ReadAllBytes(icoPath);
        if (ico.Length < 6) throw new InvalidDataException("ICO file is too small");
        ushort count = BitConverter.ToUInt16(ico, 4);
        if (count == 0) throw new InvalidDataException("ICO file has no images");

        IntPtr update = BeginUpdateResource(exePath, false);
        if (update == IntPtr.Zero) throw new InvalidOperationException("BeginUpdateResource failed: " + Marshal.GetLastWin32Error());

        try {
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
            if (!EndUpdateResource(update, false)) {
                throw new InvalidOperationException("EndUpdateResource failed: " + Marshal.GetLastWin32Error());
            }
            update = IntPtr.Zero;
        } finally {
            if (update != IntPtr.Zero) EndUpdateResource(update, true);
        }
    }
}
'@

[ExeIcon]::Set($Exe, $Ico)
Write-Output "Icon written to $Exe"
