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

Official provider references consulted: [DNS.SB FAQ](https://dns.sb/faq/), [Digitale Gesellschaft DNS](https://www.digitale-gesellschaft.ch/dns/), [xdp.es](https://xdp.es/), [Control D public DNS](https://docs.controld.com/docs/free-dns), and the [UncensoredDNS HTTP/3 announcement](https://blog.uncensoreddns.org/). The catalogue decision uses successful strict protocol probes, not the mere availability of a HTTPS endpoint.

## Android verification

API 21 (Android 5, x86, 4 KiB pages): both edition matrices passed. All 26 final catalogue HTTP/3 profiles resolved A and AAAA through the PDM client. Coverage includes edition boundaries, TLS rejection, settings/imports, navigation, six speedtest/VPN configurations, and Advanced Unbound/ByeDPI/prefilter checks.

API 36 (x86_64, 16 KiB pages): both edition matrices passed, including all 26 HTTP/3 profiles and Advanced engines. Across the four matrices, 136 DNS response/latency rows were checked beyond the test-runner status. Production artifact and upgrade validation is recorded separately below.

Unit tests: Lite 71 and Advanced 83, zero failures. Both edition lint tasks pass with no errors; pre-existing warnings remain. Translation consistency: 524 resources across 12 languages. Native packaging checks cover all four ABIs and 16 KiB alignment for 64-bit libraries.

Instrumentation synchronization: navigation waits for the activity window and focus layout. The DoT toggle test waits for the visible activation state after the asynchronous Settings write, before issuing the next click. Initial API 36 failures included a System UI ANR intercepting navigation input; these were not DNS failures.

## Common source

Both APKs are built from `app/src/main` using the `edition` flavor dimension. Optional binaries and assets reside in `app/src/advanced`. Historical package identities are preserved. No stable publication is authorized for this change.

## Limits of this validation

Public resolver results are observations from this test network, not availability guarantees for every ISP. Emulator coverage does not replace tests on physical Fire TV/Thomson hardware. The controlled recursive fixture verifies Unbound root referrals and A/AAAA resolution independently of the network DNS interception; it does not establish access to public authoritative DNS over every customer network. Personal Control D account endpoints need a real account identifier for end-to-end subscription validation.

## Reproduction

Run shared unit tests and both lint tasks as documented in `docs/BUILD-VARIANTS.md`. Instrumented tests include `Doh3CatalogInstrumentedTest` with `publicH3Catalog=true` and `h3Builtins=true`, `DnsSpeedtestInstrumentedTest` with `publicSpeedtest=true` and each VPN mode, and the Advanced-only native tests. Supply the prefilter and anti-DPI local fixtures before those tests. Release UI tests use `tools/android-smoke/SmokeRunner.java` against a separately re-signed test copy; verify and launch the original production-signed APK afterwards. Production artifacts are never modified for instrumentation.

## Signed beta artifacts

All three distribution identities are built from the same application commit `475287798f3e263a894ee6c48c080446b5ca467b`, version `2.4.19-beta.1` / code `20419`, with the existing production signing certificate. The third identity is the historical Lite upgrade route, not a third edition.

| Artifact | Bytes | SHA-256 |
| --- | ---: | --- |
| Classic Lite beta | 8,993,624 | `131c23a0ff1deb6bbcb13fbe6dfb0f45b9db7e5f51eb07e68f28903ac731adbe` |
| Separate Lite beta | 8,993,632 | `776256f9df7d6942933f072bbb86660372079c2096a493c9edebce050946ecdf` |
| Advanced beta | 21,337,669 | `0dd1acef4cae08eb18b01d72cea66cff1f70c21bdef31bb6bf5b297867e3059c` |

Later audit/test documentation commits do not change the application payload.

## Upgrade and optimized application checks

On API 36, all three production-signed identities upgrade from 2.4.18-beta.1 without uninstalling. UID, personal profile, selected profile and preferences (including IPv6, autoconnect, adblock and HTTP/3 choices) are preserved. The 26 HTTP/3 presets synchronize automatically; only Advanced receives Unbound profiles.

The optimized APK smoke checks cover the real Gcore speedtest UI (DoH, DoT and plain DNS), Argon2 vector, native ADB bounds/close, Gson configuration import/export, launch of eight Lite/nine Advanced screens and opt-in/scrolling of both personal-provider forms. The original signed APK is installed and launched after each test copy.

Final optimized APK smoke checks and original production-signed launches passed on both API 21 and API 36 for all three distribution identities. The controlled API 36 recursive fixture also passed and removed its temporary UID-scoped interception rules. No physical-device coverage is claimed.
