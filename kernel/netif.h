// SPDX-License-Identifier: GPL-3.0-or-later

// The guest's network interface, as the interface list says it (bsd_net.cpp).
//
// The list the NECP copies is Network.framework's struct if_id: the interface's name, its
// index, its generation, its type, its delegate, its flags and its MTU. The phone's
// interface is the network it is on: a Wi-Fi one, up and running, so that what is on the
// phone is what iOS says it has.
//
// The type is in the numbers Apple's own header gives them: Network.framework's
// nw_interface_type_t (System/Library/Frameworks/Network.framework/Headers/interface.h):
// other 0, Wi-Fi 1, cellular 2, wired 3, loopback 4. Upstream gave the Wi-Fi interface the
// number of a wired one (3) and the loopback the number of a Wi-Fi one (1): the two were
// the other's, so the guest was told that the phone's network is a cable.
//
// The flags are the kernel's own (usr/include/net/if.h): IFF_UP 0x1, IFF_BROADCAST 0x2,
// IFF_RUNNING 0x40, IFF_LINK0 0x1000, IFF_MULTICAST 0x8000. Upstream's word (0x1400) had
// neither IFF_UP nor IFF_RUNNING in it, so the interface read as a link that is down.
//
// What is left unverified is which of the two numberings the list's type field uses: the
// framework's own (1 is the Wi-Fi one) or the registry's (71 is the IEEE 802.11 one, and
// XNU's net/if_types.h keeps the registry's numbers). Both are options: --wifi-if-type
// and --wifi-if-flags put them right from the device, without a rebuild.
#pragma once
#include <cstdint>

namespace idroid::net {

// The type of the interface, in the list's own numbers: 1, the one that means Wi-Fi.
extern uint32_t g_if_type;
// Its flags: up, running, broadcast, multicast, and the link's own bit.
extern uint32_t g_if_flags;

}  // namespace idroid::net
