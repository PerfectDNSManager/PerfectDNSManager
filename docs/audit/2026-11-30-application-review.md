# PDM beta audit — 2026-11-30

Scope: Android application, native adapters, build/dependency configuration and existing automated functional tests. Automated analysis covers the project; manual review concentrates on DNS/VPN lifecycle, native resource ownership, TLS, updates, imported configuration, encrypted sharing, WebView and activity cancellation. This is not a claim that every possible interaction or every third-party native source line has been verified. No physical ARM/Fire TV device is available. The website/Worker backend is not re-audited in this pass.

## Independent proof of autonomous Unbound

The published **2.4.15-beta.1**, code 20415, was downloaded and SHA-256 verified before testing. Only a disposable copy was re-signed with a test certificate to permit Android framework instrumentation; application code/resources were not rebuilt or changed.

Successful run: https://github.com/PerfectDNSManager/PerfectDNSManager/actions/runs/46510873570

On that independent GitHub network, UDP and TCP queries to the reserved negative-control address 192.0.2.254 received no DNS answer. Two actual root servers answered authoritative root NS queries over both transports. The actual APK then passed:

- Autonomous Unbound through the PDM VPN: A and AAAA, DNSSEC authenticated answer, rejection of deliberately bogus DNSSEC, local prefilter and an HTTPS request.
- Autonomous Unbound plus ByeDPI: separate-UID TCP/TLS/UDP traffic, selected DNS A/AAAA and local prefilter.
- Authenticated DoT forwarding through Unbound to Cloudflare, including DNSSEC and prefilter controls.

The result demonstrates autonomous recursion outside the locally intercepted DNS network. It does not imply that UDP/TCP 53 is usable on every ISP, nor that autonomous recursion is encrypted. DNSSEC authenticates answers; the DoT forwarding mode encrypts the connection to the chosen provider.

The first CI attempt was cancelled because newer avdmanager and emulator disagreed about the default AVD directory. An explicit ANDROID_AVD_HOME and bounded device wait fixed the test harness; the second run passed. No release or deployment workflow was invoked.

## Findings and local corrections

1. **Profile cache correctness — fixed locally.** `ProfileManager.saveProfiles` cached invalid personal profiles retained for recovery. A subsequent add/edit could expose those hidden entries and duplicate them on disk. Keep the disk copy but filter the selectable cache. A regression test verifies that the invalid profile remains stored exactly once and cannot re-enter selection.
2. **Domain tester lifecycle — fixed locally.** Leaving the activity did not interrupt the test thread. Stopping and starting another test also allowed stale callbacks to overwrite the new results. Destroy/stop now retire the worker, and UI callbacks check worker identity. In-flight blocking I/O still completes within the existing transport timeout; this is not immediate socket cancellation.
3. **Virtual DNS TCP transport — remaining functional limitation.** `DnsVpnService.onTunPacket` accepts IPv4 UDP/53 only. TCP to the virtual DNS address is not serviced, including when ByeDPI is active (virtual DNS is intentionally retained by PDM). Clients requiring DNS TCP fallback may fail. TCP to upstream authoritative servers used internally by Unbound is a separate path and was exercised by the independent root control. A dedicated client-facing TCP implementation needs separate implementation and tests.
4. **Low-memory donation WebView — observed resource risk.** On the experimental Android 16/16-KiB emulator with 1536 MiB guest RAM, opening the donation WebView caused the low-memory killer to kill the foreground test app (about 304348 KiB RSS at that instant), and System UI also became unresponsive. This is not evidence of a Java exception or a general WebView memory leak. A lighter, explicit external-browser/QR fallback on low-memory devices is worth implementing and testing on real boxes.

## Security and dependency review

- No newly confirmed critical exploit in the reviewed paths. This is a bounded assessment, not an absence-of-vulnerabilities guarantee.
- TLS resolver checks validate certificate chains and hostnames. Lint's trust-all findings inside Kwik/BouncyCastle are not evidence that PDM uses those permissive implementations: PDM supplies its own resolver trust manager.
- Update downloads enforce HTTPS/host policy, bounded size, package identity and signing-certificate compatibility before installation; the Android installer remains the final signature verifier. Downloads use a scoped non-exported FileProvider.
- Imported configuration is size/nesting bounded and validated before preference writes. Sharing uses Argon2id and authenticated AES-GCM; password material is not sent to the backend. Optional report sections have regression coverage.
- The donation WebView has no JavaScript-to-native bridge, disables file/content access and mixed content, and confines embedded navigation to the configured HTTPS origin. It still loads server-owned JavaScript and depends on the system WebView implementation.
- Native Unbound has bounded pending queries/caches/timeouts, explicit recursion selection, no silent DoT-to-plaintext fallback and callback ownership coordinated with shutdown. Anti-DPI uses a non-exported private process and a loopback listener. It is not a kill switch and does not hide the public IP.
- HTTP remains globally permitted for legacy Ookla speed-test servers. Sensitive application endpoints use HTTPS with no HTTPS-to-HTTP redirects. Narrowing the HTTP policy is a hardening opportunity, not a confirmed disclosure in those HTTPS paths.
- OSV query of 19 directly declared dependency coordinates and 74 coordinates from the release runtime dependency report returned no published matching advisories at audit time. This does not cover unpublished issues or every native vendored component. Evidence: `2026-11-30-osv-runtime.json`.
- Bundled Unbound 1.26.2 and OpenSSL 3.5.9 include the security releases identified in the upstream [Unbound advisories](https://nlnetlabs.nl/projects/unbound/security-advisories/) and [OpenSSL 3.5 advisories](https://www.openssl-library.org/news/vulnerabilities-3.5/).
- Lint reports newer OkHttp, BouncyCastle, Conscrypt, Kwik, Kotlin and AndroidX versions. No blind dependency upgrade was made: newer AndroidX/test versions must first be checked against the Android 5/minSdk 21 requirement. Target SDK 34 and future Gradle 10 compatibility are maintenance items.
- Lint initially reported 0 errors / 340 warnings, mostly modernization, formatting, typography and layout hints. The two missing-layout-ID warnings are guarded by null checks in MainActivity. No UnusedResources warning was reported; this is not proof of no dead code.
- Build-time optimization: regenerating `BUILD_TIMESTAMP` for each Gradle invocation invalidates otherwise unchanged compilation. A reproducible timestamp supplied by release CI would reduce rebuilds without touching Android compatibility.

## Storage of the published beta

APK: **21,203,342 bytes**, i.e. **21.20 MB** decimal / **20.22 MiB**.

On the owned API 21 x86 emulator, the installed APK was pulled back and its SHA-256 matched the published APK exactly. Allocated filesystem usage:

| Component | KiB |
| --- | ---: |
| Package directory, including extracted native libraries | 30184 |
| Optimized application dex in dalvik-cache | 9864 |
| Private application data, including cache | 88 |
| Total | 40136 |

Total: **41,099,264 bytes ≈ 41.10 MB / 39.20 MiB**. Cache alone is 4 KiB and is already included, not added twice. This is an existing small-data installation, not a factory-fresh measurement. Test/probe APKs and the separate debug application are excluded. ABI, Android compilation strategy, WebView/cache and retained update APKs can change actual device usage; a downloaded update can temporarily add roughly another APK's size.

## Verification evidence

See `2026-11-30-beta-verification.json` and the independent network JSON.

- Final application build, debug assembly, Android test assembly and lint succeeded. JVM suite: **56 tests, zero failures/errors/skips**. Translation structure/format checks: **520 resources × 12 languages**. This is not a fresh native-speaker review of every translated sentence.
- API 21 x86: targeted regression suite reports **20 tests / OK**, including cache correction, preferences, navigation, updates, translations and available native functionality. API-30-only wireless pairing is not exercised on Android 5. The migration test separately passes in a fresh process, as its fixture requires.
- API 36 x86_64 with actual 16-KiB pages: broad suite reports **35 cases**, initially with three prefilter harness failures. The other cases include ByeDPI, TCP/TLS/UDP, IPv6 allow/block and live preference changes, DoH, DoQ concurrency, donation rendering, report privacy, update download progress/cancellation/invalid signature rejection, stable APK storage, external system DoT detection, navigation and native cryptography. The optional all-provider matrix is not enabled; do not interpret this as an exhaustive availability test of every public provider.
- Prefilter harness corrections wait for network publication/removal, bind probes to the actual VPN on supported Android versions, allow route propagation and retry assertions only inside explicitly asynchronous waits. The old harness could receive intercepted responses outside the VPN or query a network being replaced by imported settings. Application filtering assertions are unchanged. The final rerun of all four prefilter tests and three native Unbound tests reports **7 tests / OK**, including authenticated DoT/DNSSEC, wrong TLS name rejection, safe pending-query shutdown and no implicit recursion fallback.
- Published optimized APK on actual 16-KiB Android: verified after a fresh streamed install of a test-signed copy; nine application screens, real Argon2, native ADB, Gson import/export, Unbound DoT DNSSEC A/AAAA, bogus rejection, prefilter and HTTPS all pass. The first attempt on the existing installation crashed; the successful streamed reinstall is the evidence used, not that failed attempt.
- Four ABIs remain in the published APK; native alignment check passes. Physical ARM devices, real ADB pairing against a box, all-provider availability and a sustained battery/load benchmark remain untested here. Donation tests render the shared page but make no financial transaction; encrypted-report upload is not sent to production.

The published stable and beta release assets remain unchanged; local fixes require a future beta build before users receive them.
