## Device target

This preview targets the Redmi Note 10 Pro (chopin), MIUI 14 V14.0.8.0.TKPCNXM, Android 13. It hooks the Android 13 `DhcpLeaseRepository` loaded by `com.android.networkstack.inprocess` and the Wi-Fi `IpServer` in `com.android.networkstack.tethering.inprocess`. DHCP replies and lease reporting remain owned by Android NetworkStack.

The current hotspot subnet is `192.168.104.0/24`, with gateway `192.168.104.95` on `ap0`. SoftApHelper is responsible for keeping that gateway stable. This module does not itself assign the gateway address.

## Install

1. Install the APK attached to the HotspotGate preview release.
2. Enable HotspotGate DHCP 保留 in Vector and include both NetworkStack in-process packages in scope.
3. Open the module settings activity and save a MAC address with an unused IP in `192.168.104.0/24`. Avoid the gateway `.95`, network `.0`, and broadcast `.255` addresses.
4. Vector must reload the affected processes before the hook runs. A full phone reboot is the predictable activation method. Do not reload NetworkStack while depending on this hotspot.

Reservations can be managed in the module settings activity, the HotspotGate Android app, or its Web device details. The main app reads and writes the module provider when the module is installed.

## Preview status

The module APK and HotspotGate debug APK build successfully. Both APKs installed without changing the hotspot. The live interface remained `ap0` at `192.168.104.95/24` after installation. The DHCP hooks have not been enabled or invoked on-device. Static offers, DHCPREQUEST, conflict handling, renewal, automatic lease learning and 30-day lease duration remain unverified on the target phone.

The Vector hook currently guards reservation addresses in Android's allocator, directs an offer and request to the selected reservation, and records committed leases in the module database. It should be treated as experimental until those paths have been activated and verified with a second client or a controlled reconnect.
