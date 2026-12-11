# DoH3 in PDM (local beta work)

Enable **Advanced DNS settings → Show DoH3 profiles**. DoH remains the default.
The Cloudflare Standard DoH3 preset uses `h3://cloudflare-dns.com/dns-query`.
Custom profiles use `h3://host[:port]/path`; port 443 is the default. Encoded paths
and query parameters are preserved. The speedtest includes these profiles.

This is DNS over HTTP/3 (HTTP semantics over QUIC/TLS 1.3), distinct from DoQ on
port 853. The implementation negotiates ALPN `h3`; it never silently measures or
uses HTTP/2 as DoH3. Networks that block UDP/443 require selecting another profile.

The VPN reuses its connection and protects the upstream UDP socket from its own
DNS tunnel. It validates certificate chain, server usage and hostname, validates
DNS questions/response IDs, and restores each caller's DNS ID. DNS responses are
limited to 8192 bytes and HTTP header fields to 16 KiB. A watchdog closes stalled
QUIC connections/streams. P-256 avoids Android API 21's missing X25519 API.
Flupke/QPACK and the future backport are pure Java: no new ABI/native dependency.
Minimum Android version and native 16 KiB alignment requirements are unchanged.

UncensoredDNS is offered in DoH/DoT. Its published DoQ/DoH3 services failed from the
validation network, including an independent curl HTTP/3 client; no working QUIC
preset is claimed for that provider. A custom endpoint can still be entered.

The VPN bootstrap currently uses an IPv4 upstream address, as the existing DoQ
transport does. This does not strip AAAA answers or enable the IPv6-block setting.
A/AAAA response checks do not prove external end-to-end IPv6 connectivity.

Provenance and local library adaptations: `http3/UPSTREAM.txt`.
Supplemental roots for old Android: `DNS-TLS-ROOTS.md`.
