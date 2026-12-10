// SPDX-License-Identifier: GPL-3.0-or-later
//
// The guest's resolver: the DNS servers of this phone, written into the guest's root.
//
// Upstream's kernel answers the guest's sockets with Android's (kernel/bsd_net.cpp) and
// has a syscall for a name lookup, net.idroid.resolve4, which the idroid-dns daemon (a
// program that runs inside iOS) calls to have Android's resolver answer. That daemon is
// built with the iOS SDK, which a Mac has and this build does not.
//
// Without it the guest's own resolver has no server to ask: the guest's /etc/resolv.conf
// is the firmware's, and it names nothing the guest can reach. Writing the phone's own
// DNS servers there gives the guest's resolver (the classic path, mDNSResponder) a server
// to ask over the sockets the kernel bridges.

#pragma once

namespace idroid::net {

// Writes the phone's DNS servers into the guest's /etc/resolv.conf, if it has none.
// Does nothing when the phone names no server, or the root has no /etc.
void write_resolv_conf();

}  // namespace idroid::net
