# Linkledge for Android

A small Android client for a Linkwarden server. Sign in, browse bookmarks, and save a web address. Tap a bookmark to open its original URL in your browser or delete it from the server.

## Install

[Add Linkledge to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22app.linkledge.mobile%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FCallMeBakugo%2Flinkledge-android%22%2C%22author%22%3A%22CallMeBakugo%22%2C%22name%22%3A%22Linkledge%22%7D) or [download the signed APK from GitHub Releases](https://github.com/CallMeBakugo/linkledge-android/releases/latest).

## Use

1. Enter the address you use to reach Linkwarden, including a deployment subpath if applicable. Sign in with your Linkwarden username and password. If your server uses single sign-on, create an access token in **Settings → Access Tokens** in Linkwarden and choose **Use an access token** on the phone.
2. Open **Bookmarks** to browse, or tap **Load more** for older links. Tap a bookmark and choose **Open** or **Delete**. Confirm deletion to remove it from Linkwarden.
3. Tap **Save a link** to paste an address, or share a link from another Android app to **Linkledge**. Tap **Save link** to confirm. Linkwarden files it in **Unorganized**. A share opened while signed out waits for sign-in.

The menu next to the app name contains **Refresh** and **Sign out**. Bookmarks are loaded from the server. Device storage holds an encrypted session protected by Android Keystore. Linkwarden connections require HTTPS and support certificate authorities installed by the device owner. Existing HTTP accounts require an HTTPS server address at sign-in.

## Build

Requires Android SDK Platform 37, JDK 17 or a later JDK supported by Gradle 9.9, and Android 11 or later on the phone. Run `./gradlew :app:assembleDebug` to build a debug APK or `./gradlew :app:assembleRelease` to build an unsigned release APK. Use the Android SDK's `apksigner` to sign a release with your own key.

## Verify the distributed APK

The package identifier and release signing certificate SHA-256 are provided below in AppVerifier format.

```
app.linkledge.mobile
8B:BF:D9:B7:7A:84:78:BF:65:22:97:BF:1F:20:92:74:BB:38:59:CF:94:18:C8:DF:D1:FA:EC:65:7B:5F:EA:9F
```
