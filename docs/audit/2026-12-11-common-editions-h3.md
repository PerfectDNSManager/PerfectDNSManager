# Shared editions and HTTP/3 verification — 2026-12-11

## Host network probe

Strict curl HTTP/3-only, DNS wire POST for example.com A and AAAA. No HTTP/2 fallback. All existing catalogue DoH URLs plus the UncensoredDNS unicast URL and the pre-existing Cloudflare HTTP/3 hostname were considered. Failed initial checks were retried.

| Provider | Endpoints passing both questions | Endpoints tested |
| --- | ---: | ---: |
| AdGuard | 3 | 3 |
| Cloudflare | 1 | 1 |
| Cloudflare control | 1 | 1 |
| ControlD | 16 | 16 |
| DNS4EU | 0 | 5 |
| DNSForge | 0 | 4 |
| Digitale Gesellschaft | 1 | 1 |
| FDN | 0 | 2 |
| Gcore | 0 | 1 |
| Google | 1 | 1 |
| NextDNS | 1 | 1 |
| UncensoredDNS | 0 | 1 |
| UncensoredDNS unicast | 0 | 1 |
| Yandex | 0 | 3 |
| dns.sb | 1 | 1 |
| xdp.es | 2 | 2 |

These results are network-dependent. A timeout does not establish that a provider does not implement HTTP/3. In particular UncensoredDNS advertises it officially, but could not be validated from this test network.

## Android verification

API 21: all 27 candidate endpoints passed both A and AAAA through the PDM client (54 answers, 27.706 seconds). Lite feature-boundary and protocol-filter instrumentation also passed. API 36 and final catalogue regression checks are pending.

## Common source

Both APKs are built from `app/src/main` using the `edition` flavor dimension. Optional binaries and assets reside in `app/src/advanced`. Historical package identities are preserved. No stable publication is authorized for this change.
