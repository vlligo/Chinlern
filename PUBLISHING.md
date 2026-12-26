# Publish Chinlearn

Before pushing release changes, run `bash tools/check_quiz_on_emulator.sh <emulator-serial>` on a disposable local emulator.
Run the Android checks workflow on the source for every release, including RuStore.
Publish only after the quiz feedback timing and progress persistence checks pass on the emulator.

## Google Play edition

Current builds use application ID `org.example.chinlearn`. Keep the old installation while transferring your library. Vocabulary and review progress can be imported from a full library backup. Reader texts and revision history can be transferred through account sync when it is available in the original installation. Save separate copies of the reader texts if the original installation has no sync.

Register `org.example.chinlearn` as an Android app in the existing Firebase project and save its `google-services.json` to `app/google-services.json`. The checked-in example configuration is for build checks. Run `./gradlew :app:bundleRelease :app:lintRelease`, sign `app/build/outputs/bundle/release/app-release.aab` with the Play upload key, and upload the signed bundle to Play Console.

## RuStore offline edition

Build the `rustore` variant with `./gradlew :app:assembleRustore :app:lintRustore`. Current source builds it as `org.example.chinlearn` with version `2.9.3-rustore` and version code 18. The previous RuStore listing uses `com.example.chinlern` and can receive in-place updates only from builds that keep that ID. A RuStore release under `org.example.chinlearn` needs its own listing. The normal debug and release variants retain Firebase.

Sign the unsigned APK from `app/build/outputs/apk/rustore/` with the Chinlearn release key and verify its certificate. Test installation and library transfer on a disposable emulator before submitting the new listing.

## GitHub release 2.9.6

Build the `release` variant with the production Firebase configuration for `org.example.chinlearn` and the ignored local sync verifier. Run `./gradlew :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug :app:lintRelease` and `python3 tools/check_public_files.py`.

Sign `app/build/outputs/apk/release/app-release-unsigned.apk` with the existing `~/chinlearn.jks` key. Verify the certificate fingerprint below and use `aapt dump badging` to confirm `org.example.chinlearn`, version **2.9.6**, and version code **21**.

Install the signed APK alongside 2.9.4 on a disposable emulator. Verify that both apps can launch and that the new app can import the older vocabulary and progress backup. Use the migration instructions in [RELEASE_NOTES.md](RELEASE_NOTES.md) for the **Chinlearn 2.9.6** release at **v2.9.6** and attach the verified APK as **app-release.apk**.

## GitHub release 2.9.4

The original GitHub release at tag **v2.9.4** uses application ID `com.example.chinlern`, version **2.9.4**, and version code **19**. The steps below describe that tagged source.

### Build and verify

1. Use the production Firebase configuration and sync access verifier from the ignored local files. Keep credentials and private device exports out of Git.
2. Run `./gradlew :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug` and `python3 tools/check_public_files.py`. The Gradle release output is unsigned.
3. In Android Studio, use **Build → Generate Signed App Bundle or APK → APK**. Select the `app` module, the `release` variant, and the existing `~/chinlearn.jks` key and alias. Keep signing passwords out of repository files.
4. Use `aapt dump badging` to confirm the application ID and version **2.9.4 / 19**. Use `apksigner verify --print-certs` to check the release certificate SHA-256 fingerprint.

   `0536a6f4c5f618e5ef11404d894bd74186a38733523f5d87a2c5dc04db42c5e5`

5. On a disposable emulator, install the signed 2.9.4 APK over the published 2.9.3 APK. Check vocabulary, learning progress, practice selections, settings, and quiz feedback. Check that identical cards share progress while their individual checkboxes and notes are retained. If the update fails, keep the installation and its data for diagnosis.

### Publish on GitHub

1. Confirm that tag **v2.9.4** points to the source used to build the signed APK and that GitHub checks pass.
2. Use the release notes from the **v2.9.4** tag for the **Chinlearn 2.9.4** draft. Attach the verified signed APK as **app-release.apk**.
3. Check the tag, release notes, and attached APK before publishing.
