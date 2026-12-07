# Publish Chinlearn

Before pushing release changes, run `bash tools/check_quiz_on_emulator.sh <emulator-serial>` on a disposable local emulator.
Run the Android checks workflow on the source for every release, including RuStore.
Publish only after the quiz feedback timing and progress persistence checks pass on the emulator.

## RuStore offline edition

Build the `rustore` variant with `./gradlew :app:assembleRustore :app:lintRustore`. It uses the same application ID, `com.example.chinlern`, with version `2.9.3-rustore` and version code 18. The normal debug and release variants retain Firebase. Use a higher version code for a subsequent update.

Sign the unsigned APK from `app/build/outputs/apk/rustore/` with the existing Chinlearn release key and verify the certificate SHA-256 fingerprint below. Test an in-place update on a disposable emulator before submission. The offline edition opens the guest library or the active account's library already stored on that device. Users should finish any pending sync in the existing edition before updating if they need data from another device. Manual vocabulary and progress backups still work. Save a separate copy of any reader text needed on another device.

## GitHub release 2.9.4

The release uses application ID `com.example.chinlern`, version **2.9.4**, version code **19**, and Git tag **v2.9.4**.

### Build and verify

1. Use the production Firebase configuration and sync access verifier from the ignored local files. Keep credentials and private device exports out of Git.
2. Run `./gradlew :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug` and `python3 tools/check_public_files.py`. The Gradle release output is unsigned.
3. In Android Studio, use **Build → Generate Signed App Bundle or APK → APK**. Select the `app` module, the `release` variant, and the existing `~/chinlearn.jks` key and alias. Keep signing passwords out of repository files.
4. Use `aapt dump badging` to confirm the application ID and version **2.9.4 / 19**. Use `apksigner verify --print-certs` to check the release certificate SHA-256 fingerprint.

   `0536a6f4c5f618e5ef11404d894bd74186a38733523f5d87a2c5dc04db42c5e5`

5. On a disposable emulator, install the signed 2.9.4 APK over the published 2.9.3 APK. Check vocabulary, learning progress, practice selections, settings, and quiz feedback. Check that identical cards share progress while their individual checkboxes and notes are retained. If the update fails, keep the installation and its data for diagnosis.

### Publish on GitHub

1. Confirm that tag **v2.9.4** points to the source used to build the signed APK and that GitHub checks pass.
2. Use the text in [RELEASE_NOTES.md](RELEASE_NOTES.md) for the **Chinlearn 2.9.4** draft. Attach the verified signed APK as **app-release.apk**.
3. Check the tag, release notes, and attached APK before publishing.
