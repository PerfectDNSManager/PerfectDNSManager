# UncensoredDNS HTTP/3 diagnosis — 2026-12-11

## Conclusion

UncensoredDNS really implements HTTP/3. Successful authenticated HTTP/3 DNS responses were obtained from both advertised endpoints with aioquic. The previous catalogue/VPS checks describe failures of those particular tests, not absence of protocol support.

The failure is intermittent and sensitive to client and network path. The current PDM QUIC stack and curl frequently fail; aioquic works more often locally, while the independent VPS encounters failures too. No deterministic, validated client workaround emerged. DoH/HTTP2 remains functional. Keep the existing DoH/DoT profiles; do not promote a DoH3 preset based on occasional successes.

## Official endpoints

The operator [announced DoQ and DoH3 support on 2025-10-23](https://blog.uncensoreddns.org/blog/43-full-doq-and-doh3-support/), using UDP/853 and UDP/443. The [server list](https://blog.uncensoreddns.org/dns-servers/) identifies:

- `anycast.uncensoreddns.org` / `91.239.100.100`
- `unicast.uncensoreddns.org` / `89.233.43.71`
- `/dns-query` for HTTPS DNS

Tests retain hostname/certificate verification. No HTTP/2 fallback is accepted as HTTP/3 success.

## Controlled comparisons

The curl matrix sends the same `example.com A` DNS question with GET and POST, DNS IDs zero and nonzero, over forced HTTP/3 and HTTP/2, from both local and VPS egress. Cloudflare is the positive control.

| Client / egress | Anycast HTTP/3 | Unicast HTTP/3 | Control |
| --- | --- | --- | --- |
| curl local, four method/ID combinations | 0/4 | 1/4 | Cloudflare 4/4 |
| curl directly on VPS, same combinations | 0/4 | 0/4 | Cloudflare 4/4 |
| aioquic local, initial GET/POST pair | 0/2 | 2/2 | Cloudflare 2/2 |
| aioquic directly on VPS, initial GET/POST pair | 0/2 | 0/2 | Cloudflare 2/2 |
| aioquic local, three repeats of stream limits 3 and 128 | 4/6 | 6/6 | Separate controls above |

Both UncensoredDNS endpoints pass all four HTTP/2 combinations from both egresses. A larger ClientHello diagnostic obtained one successful unicast POST on the VPS, but other requests still failed. Padding datagrams to 1200 bytes did not make the service reliable. Changing unidirectional stream allowance from 3 to 128 did not remove the failures. These small diagnostic samples are not a long-term availability benchmark.

A JVM reproduction using PDM's Kwik 0.12.5 and the same HTTP/3 module also times out during connection establishment for both UncensoredDNS endpoints, with P-256 and default group configurations. Its Cloudflare control completes HTTP/3. This reproduction is independent of Android's UI/VPN integration.

## What the QUIC traces establish

1. UDP/443 is reachable: servers send QUIC Retry and Initial/Handshake packets. This is not a blanket UDP block.
2. In successful/partially successful connections, ALPN is `h3` and the certificate validates for the requested hostname.
3. A reproducible failure stops midway through the TLS crypto stream. For example, the VPS aioquic unicast POST receives crypto ranges starting at offsets 0 and 995, but never receives the rest of the certificate flight. Handshake ACKs/probes continue without further response.
4. In other failures TLS finishes, but the client gets server control streams and no HTTP response to the DNS request. The connection eventually becomes idle.
5. The peer advertises a 5000 ms idle timeout. `Idle timeout` in aioquic is a local expiration event; it must not be misreported as a remote error explaining the root cause.
6. Direct probing of the published node address `130.225.244.166`, while retaining the official anycast SNI/authority, can complete TLS but also stalls before the HTTP response. That does not implicate the anycast address alone.

A bad DNS question, wrong URL, GET versus POST choice, DNS transaction ID, certificate bypass requirement, and Android-only issue do not explain the complete observations. Increasing application timeouts alone cannot restore missing transport progress.

## What remains unknown

Client traces cannot distinguish a server QUIC implementation/configuration problem from loss/filtering/routing affecting its packets. Interoperability and packet-timing sensitivity remain possible. We do not know the deployed QUIC frontend version or its logs, and no specific dnsdist/QUIC upstream issue has been established as the cause. The `version.bind` answer is a DNS backend version, not proof of the HTTP/3 frontend version.

The operator would need to correlate a failing client's tuple/CID with server-side packet captures and QUIC logs: incoming Handshake ACKs, remaining certificate-flight transmission, connection routing, loss recovery, and idle expiration. No message or issue has been sent to the operator.

## PDM disposition

No application or catalogue changes and no APK publication. Keep the tested DoH/DoT profiles. Revisit DoH3 after it passes repeatable GET/POST and A/AAAA tests using the production client on both old and recent Android, including independent egress.
