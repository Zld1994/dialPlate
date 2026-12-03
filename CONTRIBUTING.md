# Contributing to dialPlate

Thank you for helping improve **dialPlate**! Contributions of all kinds are welcome — from CGM notification format samples and OEM keep-alive improvements to code and documentation updates.

## Ways to Contribute

1. **Add Support for Another CGM App**:
   - Open a **CGM Adapter Request** issue with the package name and exact notification title/body copied from the in-app **Captured Notification Log** (remember to redact any personal info).
   - Or submit a PR updating [`GlucoseParser.kt`](./app/src/main/java/com/dialplate/cgmbridge/core/GlucoseParser.kt) and [`GlucoseParserTest.kt`](./app/src/test/java/com/dialplate/cgmbridge/GlucoseParserTest.kt).
2. **Improve Phone Brand Keep-Alive Guides & Shortcuts**:
   - Update [`DeviceBrand.kt`](./app/src/main/java/com/dialplate/cgmbridge/device/DeviceBrand.kt), [`DeviceSettingsLauncher.kt`](./app/src/main/java/com/dialplate/cgmbridge/device/DeviceSettingsLauncher.kt), and both `strings.xml` files.
3. **Localization**:
   - Keep [`values/strings.xml`](./app/src/main/res/values/strings.xml) (English) and [`values-zh/strings.xml`](./app/src/main/res/values-zh/strings.xml) (Simplified Chinese) in sync — never hardcode user-facing strings in Kotlin or XML layouts.

## Development & Verification

- **Requirements**: JDK 17, Android SDK (`compileSdk = 35`, `minSdk = 26`), Gradle `8.10.2`.
- **Run unit tests and assemble Debug APK**:
  ```bash
  gradle testDebugUnitTest assembleDebug --stacktrace
  ```
- **Pure-JVM unit tests**: Keep core parsing, formatting, and device-brand matching free of `android.*` dependencies so unit tests run fast without Robolectric or an emulator.
- Every pull request is automatically checked by GitHub Actions ([`build-apk.yml`](./.github/workflows/build-apk.yml)).
