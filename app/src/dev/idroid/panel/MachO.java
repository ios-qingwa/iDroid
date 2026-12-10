// SPDX-License-Identifier: GPL-3.0-or-later

package dev.idroid.panel;

/**
 * What a Mach-O executable is that iOS will not take: no 64-bit ARM code (this iOS runs on
 * arm64 only), or encrypted by the App Store (nothing here can decrypt it). The head of
 * the file is enough to tell: the header and its load commands.
 *
 * A signature is not asked for: the kernel reports every executable of the guest as a
 * validated platform binary (kernel/codesign.cpp), so dyld does not check it, and the
 * installer in iOS does not look at it either (guest/installer/idroid-installd.m).
 *
 * The numbers are the ones of Apple's headers (mach-o/loader.h).
 */
final class MachO {
    /** How much of the executable's head is read: the header and its load commands. */
    static final int HEAD_BYTES = 1 << 16;

    /** The fat header's magic, as the bytes are read here (little-endian). */
    private static final int FAT_CIGAM = 0xbebafeca;
    /** The 64-bit Mach-O's magic (little-endian). */
    private static final int MH_MAGIC_64 = 0xfeedfacf;
    private static final int CPU_TYPE_ARM64 = 0x0100000c;
    private static final int LC_ENCRYPTION_INFO_64 = 0x2c;
    private static final int MACH_HEADER_64_SIZE = 32;
    private static final int FAT_ARCH_SIZE = 20;

    private MachO() {}

    /** Whether the bytes are the head of a Mach-O: a fat one or a 64-bit one. */
    static boolean isMachO(byte[] b) {
        if (b.length < 4) return false;
        int magic = le(b, 0);
        return magic == MH_MAGIC_64 || magic == FAT_CIGAM;
    }

    /**
     * What is wrong with the executable, as a string resource: 0 when there is nothing wrong
     * (or when the head is too short to tell, which is no reason to refuse).
     */
    static int problem(byte[] b) {
        int magic = le(b, 0);
        if (magic == FAT_CIGAM) {  // the archs are in big-endian fields
            int n = be(b, 4);
            for (int i = 0; i < n; i++) {
                int at = 8 + i * FAT_ARCH_SIZE;
                if (at + FAT_ARCH_SIZE > b.length) break;
                if (be(b, at) == CPU_TYPE_ARM64) return sliceProblem(b, be(b, at + 8));
            }
            return R.string.ipa_no_arm64;
        }
        if (magic == MH_MAGIC_64) return sliceProblem(b, 0);
        return 0;
    }

    /** The one slice of the fat file, or the file itself. */
    private static int sliceProblem(byte[] b, int base) {
        if (base < 0 || base + MACH_HEADER_64_SIZE > b.length) return 0;  // not enough read: say nothing
        if (le(b, base + 4) != CPU_TYPE_ARM64) return R.string.ipa_no_arm64;
        int ncmds = le(b, base + 16);
        int at = base + MACH_HEADER_64_SIZE;
        int end = at + le(b, base + 20);
        if (end > b.length) return 0;  // the head is short of the load commands: say nothing
        for (int i = 0; i < ncmds; i++) {
            if (at + 8 > end) return 0;  // the commands do not fit where the header says: say nothing
            int cmd = le(b, at), size = le(b, at + 4);
            if (size < 8) return 0;
            if (cmd == LC_ENCRYPTION_INFO_64 && at + 20 <= b.length && le(b, at + 16) != 0)
                return R.string.ipa_encrypted;
            at += size;
        }
        return 0;  // a signature is not needed here: the kernel does not check it
    }

    /** A little-endian 32-bit number at `at`. */
    private static int le(byte[] b, int at) {
        if (at + 4 > b.length) return 0;
        return (b[at] & 255) | ((b[at + 1] & 255) << 8) | ((b[at + 2] & 255) << 16) | ((b[at + 3] & 255) << 24);
    }

    /** A big-endian 32-bit number at `at`. */
    private static int be(byte[] b, int at) {
        if (at + 4 > b.length) return 0;
        return ((b[at] & 255) << 24) | ((b[at + 1] & 255) << 16) | ((b[at + 2] & 255) << 8) | (b[at + 3] & 255);
    }
}
