# UR Player

Android video player built with Kotlin and Media3.

## Build variants

- `assembleDebug` creates a debug APK for testing. Android labels its build variant as debug; the installed app label remains **UR Player**.
- `assembleRelease` creates a release APK. Set `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD` before building. Keep the same keystore for every future update. Do not commit the keystore or passwords.

## Updating an existing installation

The package ID remains `com.example.vplayer` and the version is now `1.1.0` (`versionCode` 2). Android permits an in-place update only when the new APK is signed with the same signing certificate as the installed APK and its version code is not lower. If the previous APK was built on a different ephemeral CI runner using its own debug key, the old signing key is unavailable and Android will require uninstalling that old build once. After installing a release build signed with your permanent keystore, keep that keystore safe and use it for all later releases.

Google Play Protect may still show a warning for sideloaded apps. Signing with a stable release key and distributing through a trusted channel improves app identity, but does not guarantee that Play Protect will never warn or block an APK.
