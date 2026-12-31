# Building SMS Master

The app is plain Android Views + SQLite, no AndroidX, built without the Android Gradle Plugin (Google's Maven server isn't reachable from the build machine). `build.sh` does resources → compile + unit tests → dex → package → sign.

Needs: JDK 17+, Gradle 8.x, Ubuntu `aapt`, `dalvik-exchange`, `zipalign`, `apksigner`; Robolectric `android-all` 16 (API 36 classes, `META-INF/*.kotlin_module` removed) and 14 (resource table) jars at the paths in `gradle.properties`. Gradle downloads go through Google's mirror of Maven Central (`~/.gradle/init.d/mirror.gradle`).

- **Package name:** `in.acmpro.labs.smsmaster` (Play Console). The source and R package is `in.acmpro.smsmaster`; `build.sh` renames the app id at packaging (`APP_ID=... ./build.sh` to override).
- `KEYSTORE=/path/to/key ./build.sh` → `build/apk/SMS-Master-<version>.apk`. The sideload test key is kept **outside this public repo**.
- `bash tools/ktest/t.sh` runs the pure-Kotlin unit tests (no Android tools needed).
- `smoke-test/`: `gradle test` runs the 1.0 end-to-end check in a simulated Android 16 (Robolectric) and draws every main screen to PNG (`-Drender.dir=…`).
- No lambdas that compile to invokedynamic in app classes, and no stdlib `sortedBy`/`compareBy` (dx doesn't desugar them); `tools/check_indy.py` fails the build if any slip in.

## 1.0.0 checks (31 Dec 2026)
1. `apksigner verify` passes; package `in.acmpro.labs.smsmaster` (from build 3; builds 1 and 2 were `in.acmpro.smsmaster`), versionCode 3, versionName 1.0.0, minSdk 26, targetSdk 36, label "SMS Master". No INTERNET, no SYSTEM_ALERT_WINDOW.
2. 83 unit tests pass (7 new in `SemanticTest`: debit/credit, card purchase as debit, bill due, OTP, refund/failed/reversal, balance and limit not income, promotional offer).
3. Simulated Android 16 run (`smoke-test/src/test/kotlin/V1Test.kt`) passes: OTP deadlines from receipt with the 5-minute estimated fallback; inbox header, 11 category chips, 4 tabs; OTP card masked → eye reveals → switch codes → dismiss keeps the SMS; Transactions/Offers categories; thread tags with signed amounts; Reminders list and Complete; About copy; filters by type, amount, keyword, sender and date. Screens drawn in light, dark and AMOLED, plus Compact and Spacious (`previews/v1.0.0/`).
4. Not yet tested on a real phone.
