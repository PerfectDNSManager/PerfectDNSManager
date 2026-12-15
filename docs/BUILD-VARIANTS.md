# One Android app, two update channels

The shared development branch is `codex/pdm-common`. Both channels use `app.perfectdnsmanager`. Debug builds append `.design`. Switching channels updates the installed application in place. See the [migration guide](../EDITIONS.md) for historical packages.

The app includes the same engines and resources on both channels. All source sets are under `app/src/main`, `app/src/test` and `app/src/androidTest`. Native libraries must be present for armeabi-v7a, arm64-v8a, x86 and x86_64. The minimum Android API level is 21.

```bash
python3 tools/check_translations.py
bash ./gradlew :http3:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest -PpdmChannel=beta
bash ./gradlew :app:assembleRelease -PpdmChannel=beta
python3 tools/check_native_alignment.py app/build/outputs/apk/release/*.apk
```

Debug and optimized APKs are in `app/build/outputs/apk/{debug,release}`. Optimized mappings are in `app/build/outputs/mapping/release`. To test the stable channel locally, use `-PpdmChannel=stable`. The manual signed build workflow is restricted to beta and only uploads a build artifact.

| Channel | GitHub Releases endpoint | Asset | Version |
| --- | --- | --- | --- |
| Stable | `releases/latest` | `latest.apk` | Release tag `vX.Y.Z` |
| Beta | `releases/tags/latest-beta` | `PerfectDNSManager-latest-beta.apk` | Prerelease body containing `Build actuel : **vX.Y.Z-beta.N**` |

Keep the stable download alias `PerfectDNSManager-latest.apk` for existing web links. The manifest marker `app.perfectdnsmanager.EDITION=lite` remains for compatibility with the classic 2.4.20 updater. It has no feature flags attached. The channel metadata must match the selected release and the signer must match the installed app. Increment the numeric version for new builds. Stable takes precedence over a beta with the same numeric version.
