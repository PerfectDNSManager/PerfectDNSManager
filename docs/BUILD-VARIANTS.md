# Shared Lite / Advanced codebase

`codex/pdm-common` is the development branch for both editions. Do not copy fixes
between the historical `codex/pdm-lite` and `codex/pdm-advanced` branches.

The `edition` Gradle flavor dimension builds `lite` and `advanced` from the same
`app/src/main` Kotlin, layouts, translations, provider catalogue and dependencies.
`BuildConfig.PDM_ADVANCED` is a compile-time capability, never a user preference.
Lite rejects Unbound endpoints, ignores imported Advanced settings and does not
activate ByeDPI or the local prefilter. The optional native libraries, filter data,
root hints, licenses and Android service/activity declarations are packaged only
from `app/src/advanced`. Release shrinking can remove unreachable optional code.

Packages are preserved:

| Edition / channel | Package |
| --- | --- |
| Lite stable | `app.perfectdnsmanager` |
| Lite historical beta (`legacy-beta`) | `app.perfectdnsmanager` |
| Lite separate beta | `app.perfectdnsmanager.beta` |
| Advanced stable | `app.perfectdnsmanager.advanced` |
| Advanced beta | `app.perfectdnsmanager.advanced.beta` |

Debug adds `.design`. Stable packages remain buildable locally, but the release
workflow only accepts beta builds and never publishes a release automatically.

```sh
bash ./gradlew :http3:test :app:testLiteDebugUnitTest :app:testAdvancedDebugUnitTest :app:lintLiteDebug :app:lintAdvancedDebug
bash ./gradlew :app:assembleLiteRelease :app:assembleAdvancedRelease -PpdmChannel=beta
bash ./gradlew :app:assembleLiteRelease -PpdmChannel=legacy-beta
python3 tools/check_native_alignment.py path/to/lite.apk --edition lite
python3 tools/check_native_alignment.py path/to/advanced.apk --edition advanced
```

Artifacts are under `app/build/outputs/apk/{lite,advanced}/{debug,release}`;
optimized mappings under `app/build/outputs/mapping/{lite,advanced}Release`.
Native compilation writes ADB into `src/main/jniLibs` and optional engines into
`src/advanced/jniLibs`. Shared tests run in both flavors; native/asset-dependent
Advanced tests live in `testAdvanced` and `androidTestAdvanced`.

Every push or pull request against the common branch checks both editions.
Signing and publication stay separate: verify package, signature, upgrade,
AVD tests and asset digests before updating any beta release pointer.
