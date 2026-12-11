# VPS egress validation — 2026-12-11

## Follow-up

[The deeper UncensoredDNS investigation](2026-12-11-uncensored-http3-diagnosis.md) later obtained intermittent successful HTTP/3 answers with another QUIC client. The negative results below are test observations, not proof that the provider lacks HTTP/3 support.

## Method

A temporary WireGuard tunnel connects an isolated local Linux network namespace to a dedicated temporary container on the existing VPS. The AVD and its network simulator run inside this namespace. PDM retains its Android VPN slot. The ordinary workstation route and existing VPS services are unchanged.

The Android instrumentation verifies that its public egress address is the VPS before querying DNS. The catalogue probe sends DNS wire POST requests for `example.com` A and AAAA over strict HTTP/3, checks the response ID/question, successful response code and expected answer type. There is no HTTP/2 fallback.

44 endpoint URLs cover the current catalogue and both UncensoredDNS endpoints. The 27 previously validated URLs correspond to 26 built-in profiles because Cloudflare has two aliases. Failed endpoints are observations from this egress, not declarations of permanent protocol incompatibility.

## Independent controls

Host curl probes through the tunnel cover all 44 endpoints, with failed probes retried. Direct execution on the VPS checks one endpoint of each failing provider, both UncensoredDNS endpoints, and Cloudflare as a positive control. Cloudflare succeeds; Gcore, UncensoredDNS, FDN, Yandex, DNSForge and DNS4EU do not produce valid HTTP/3 DNS responses in that control. Thus these failures are also reproducible without the AVD or WireGuard tunnel. UncensoredDNS negotiates HTTP/3 but the observed connection then closes without an HTTP DNS response.

Direct UDP queries through the tunnel to root servers A and B return authoritative root NS answers with recursion unavailable. This is the expected root-server behavior and differs from the earlier locally intercepted DNS path.

## Android results

API 21: Lite and Advanced each tested all 44 URLs. Both received valid A and AAAA responses for exactly the same 27 URLs, matching the prior local-network validation. The six providers listed above remain unvalidated for HTTP/3; ordinary DoH/DoT support is outside that failure claim.

Advanced API 21 also passed standalone Unbound recursion against the public DNS hierarchy: A and AAAA answers, DNSSEC authenticated-data flag, and rejection of `dnssec-failed.org`. Unbound forwarding over authenticated DoT passed as well.

API 36: Lite repeated all 44 URLs with the identical 27 successful URLs. Advanced verified all 26 built-in HTTP/3 profiles with strict assertions; all passed. Both the recursive and authenticated DoT Unbound tests also passed, including DNSSEC checks.

| Android API | Edition | URLs tested | URLs passing A and AAAA |
| --- | --- | ---: | ---: |
| 21 | Lite | 44 | 27 |
| 21 | Advanced | 44 | 27 |
| 36 | Lite | 44 | 27 |
| 36 | Advanced, retained presets | 26 | 26 |

Every row includes an Android-side public-egress assertion. No application behavior change or release is part of this verification. The results support keeping the current HTTP/3 catalogue; no additional provider was validated.

## Scope

The tunnel uses IPv4 egress. AAAA answer validation checks DNS record handling, not native IPv6 Internet reachability. These are emulator tests, not physical TV/Fire Stick tests. Public endpoint failures may depend on the provider/backend or network path and should be rechecked before removing a protocol from a provider's advertised capabilities.
