# Optional local anti-DPI engine

PDM embeds ByeDPI and hev-socks5-tunnel 2.21.0, the engines also used by ByeByeDPI.
No second VPN, remote proxy, root access or runtime executable download.
Sources and exact commits are pinned in tools/build_antidpi_native.py.

- hufrea/byedpi: ba532298de7b28cfe854aea83d061369d13ca290 (MIT)
- heiher/hev-socks5-tunnel: 74a76b9eca60f34b72f333f8664d353a0c9adf20 (MIT)
- heiher/hev-socks5-core: d9c3901151692cd890f4a441f84d7c9cdb84540a (MIT)
- heiher/hev-task-system: 9d9ecaeda89b063111def23cce37c4737a5c177d (MIT)
- heiher/lwip: 8115cd6150ab32500db3d4d8bd8ad7ec6648534c (BSD)
- heiher/yaml: 0c82efd10dc67b9e7f159d2c7f5d1dc3c1b5bc11 (MIT)

PDM changes: kernel-assigned loopback port, readiness callback, JNI wrappers,
private one-session Android worker, bounded packet bridge, IPv6 setting,
64-session limit and ARMv7 baseline without mandatory NEON. No arbitrary CLI,
daemon, file-based strategies or certificate-validation bypass is exposed.
Licenses are bundled alongside this notice.

PDM disables upstream Android proxy traffic logs; HEV logs go to /dev/null.
Generic PDM lifecycle/error notifications remain available.
