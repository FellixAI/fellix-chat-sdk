# Changelog

The three packages share one version.

## 1.0.0 (not released)

- First version: iOS, Android and React Native, with an entry that answers Intercom's names.
- Replies reach the person as a push while the app is closed: `setPushToken`, `handlePush`, `isFellixPush`, and `showPush` on
  Android.
- `setUserJwtProvider`: an app that stays open longer than its token gives the chat a new one when it is asked.
- A chat can open in your own verified apps only: the package proves the app with App Attest on iOS and Play Integrity on
  Android.
- A screen of your app can press a chat button of your Fellix chat, by its key.
- iOS: a host written with capital letters opens the chat.
- Android: the chat and its launcher follow a look or language that changes while the app runs.
- What one person wrote or read is gone from the chat when another one signs in.
- The Android library asks for Kotlin 2.1 or later in the app.
