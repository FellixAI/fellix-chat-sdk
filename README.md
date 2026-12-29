# Fellix chat for mobile apps

The Fellix chat inside your own iOS and Android app: conversation, help centre, booking, forms and files, as on your
website. The same person sees the same history in both places.

| Package | For | Needs |
|---|---|---|
| `@fellixai/react-native` | React Native and Expo (development builds) | React Native 0.80, iOS 15.1, Android 7 |
| `FellixChat` (Swift package) | iOS | iOS 15, Xcode 16 |
| `ai.fellix:chat` | Android | Android 7 (API 24), Kotlin 2.1 |

You need the key of a web chat channel (`wc_pk_…`): Settings, Channels, Web chat. The key is public.

In Fellix, open the web chat and add your app under **Security**, **Allowed apps**: its bundle ID or its package name. A chat
that has a list of allowed websites and no allowed app does not open in your app.

## React Native

```sh
npm install @fellixai/react-native
cd ios && pod install
```

```ts
import { FellixChat } from '@fellixai/react-native'

await FellixChat.configure('wc_pk_…')      // once, when the app starts
await FellixChat.login(tokenFromYourServer) // on each start while the person is signed in
await FellixChat.present()                  // your help button
```

Expo: add the plugin and make a new development build. Expo Go cannot load native packages.

```json
{ "plugins": [["@fellixai/react-native", { "cameraPermission": "Take a photo to send in the chat." }]] }
```

Without Expo, add the camera words to `Info.plist` yourself (see iOS below).

An app that uses `@intercom/intercom-react-native` can keep its calls: [docs/moving-from-intercom.md](https://github.com/FellixAI/fellix-chat-sdk/blob/main/docs/moving-from-intercom.md).

## iOS

Add this repository as a Swift package and link `FellixChat`.

```swift
import FellixChat

try FellixChat.configure(key: "wc_pk_…")
try FellixChat.login(userJwt: tokenFromYourServer)
try FellixChat.present()
```

**Add `NSCameraUsageDescription` to `Info.plist`.** The person can attach a photo, and iOS ends an app that opens the
camera without these words.

## Android

```kotlin
dependencies { implementation("ai.fellix:chat:1.0.0") }
```

```kotlin
FellixChat.configure(application, "wc_pk_…") // in Application.onCreate
FellixChat.login(tokenFromYourServer)
FellixChat.present(activity)
```

Call it on the main thread, except `setPushToken`, `isFellixPush` and `showPush`. The package adds the internet permission and no other.

## What it does

| React Native | iOS | Android |
|---|---|---|
| `configure(key, options)` | `configure(key:options:)` | `configure(application, key, options)` |
| `login(userJwt)` / `logout()` | `login(userJwt:)` / `logout()` | `login(userJwt)` / `logout()` |
| `setUserJwtProvider(async () => token)` | `setUserJwtProvider { await token }` | `setUserJwtProvider { it.onUserJwt(token) }` |
| `setAttributes({ plan: 'pro' })` | `setAttributes(["plan": "pro"])` | `setAttributes(mapOf("plan" to "pro"))` |
| `track('order_placed')` | `track("order_placed")` | `track("order_placed")` |
| `present()` | `present()` | `present(context)` |
| `presentHelpCenter()` | `present(.help)` | `present(context, FellixDestination.Help)` |
| `presentBooking()` | `present(.booking)` | `present(context, FellixDestination.Booking)` |
| `presentComposer(text)` | `present(.composer(text:))` | `present(context, FellixDestination.Composer(text))` |
| `presentConversation(id)` | `present(.conversation(id:))` | `present(context, FellixDestination.Conversation(id))` |
| `presentArticle(id)` | `present(.article(id:))` | `present(context, FellixDestination.Article(id))` |
| `presentChatButton(key, text?)` | `present(.button(key:text:))` | `present(context, FellixDestination.Button(key, text))` |
| `dismiss()` | `dismiss()` | `dismiss()` |
| `getUnreadCount()`, `onUnreadCountChange` | `unreadCount`, `unreadCountDidChange` | `unreadCount`, `addUnreadListener` |
| `onLink` | `onLink` | `linkHandler` |
| `setPushToken(token)` | `setPushToken(deviceToken)`, `setPushToken(firebase:)` | `setPushToken(firebaseToken)` |
| `isFellixPush(data)`, `handlePush(data)`, `showPush(data, title, body)` (Android) | `isFellixPush(userInfo)`, `handlePush(userInfo)` | `isFellixPush(data)`, `showPush(data, title, body)`, `handlePush(context, intent)` |
| `setLauncherVisible`, `setLauncherBottomPadding` | the same | the same |
| `setLanguage`, `setAppearance` | the same | the same |

- `presentComposer` puts text in the message box. The person sends it; the package never does.
- `presentChatButton` presses a chat button from the chat's settings in Fellix, by its key. Its message is sent at the press,
  and its question and hand-over follow as on a website. `text` is sent in the message's place.
- The unread count is live while the app runs. While it is closed, a reply comes as a push (see below).
- Error codes: `not_configured`, `invalid_key`, `no_presenter` (iOS), `wrong_thread` (Android), `invalid_argument` (React
  Native).

## Push notifications

A reply that nobody reads within 10 seconds goes to the person's phones as a push. Fellix sends it with **your** key, so it
comes from your app.

1. In Fellix, open the web chat for your app. Under **Security**, **Allowed apps**, add your app's bundle ID or package
   name. Under **Setup**, upload your Apple key (`.p8`) or your Firebase service account (`.json`).
2. In your app, ask the person for the permission, as for any push.
3. Give the phone's token to the package on each start, after `configure`.
4. Give a pressed push to `handlePush`. It opens the conversation. It answers `false` for a push that is not the chat's.

The phone is registered when the chat loads. With `preloads` off, that is the first time the person opens it. After `logout`
the phone takes no more pushes of that person, and those it already shows are gone. When the phone is offline at that
moment, the package ends them on a later start.

**React Native**, here with `@react-native-firebase/messaging`:

```ts
await FellixChat.setPushToken(await messaging().getToken())
messaging().onTokenRefresh((token) => FellixChat.setPushToken(token))
messaging().onNotificationOpenedApp((message) => FellixChat.handlePush(message.data))
messaging().getInitialNotification().then((message) => FellixChat.handlePush(message?.data))
```

On Android, Firebase shows nothing while your app is open. `showPush` does, unless the person has the chat open. A press on
it opens the conversation by itself, once your app has called `configure`:

```ts
messaging().onMessage((message) => FellixChat.showPush(message.data, message.notification?.title, message.notification?.body))
```

On iOS, `setPushToken` takes Apple's own token too, as `getDevicePushTokenAsync` of `expo-notifications` gives it.

**iOS**, in your app delegate:

```swift
func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
    try? FellixChat.setPushToken(deviceToken)
}

// UNUserNotificationCenterDelegate
nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                        withCompletionHandler done: @escaping () -> Void) {
    MainActor.assumeIsolated { _ = try? FellixChat.handlePush(response.notification.request.content.userInfo) }
    done()
}

nonisolated func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification,
                                        withCompletionHandler done: @escaping (UNNotificationPresentationOptions) -> Void) {
    let reading = MainActor.assumeIsolated {
        FellixChat.isPresented && FellixChat.isFellixPush(notification.request.content.userInfo)
    }
    done(reading ? [] : [.banner, .sound])
}
```

**Android**, in your `Application`, your `FirebaseMessagingService` and your first activity:

```kotlin
// Application, after `configure`
FirebaseMessaging.getInstance().token.addOnSuccessListener { token -> FellixChat.setPushToken(token) }

// FirebaseMessagingService
override fun onNewToken(token: String) {
    FellixChat.setPushToken(token)
}

// Firebase shows a push while the app is closed. While it is open, the package does.
override fun onMessageReceived(message: RemoteMessage) {
    if (FellixChat.showPush(message.data, message.notification?.title, message.notification?.body)) return
}

// Your first activity
override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (savedInstanceState == null) FellixChat.handlePush(this, intent)
}

override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    FellixChat.handlePush(this, intent)
}
```

## Verified apps only

The key in your app is public. The list of allowed apps stops an honest app, not a tool that lies about its name. Turn on
**Only my verified apps** (in Fellix, under **Security**, **Allowed apps**) and Apple or Google confirms each app before the
chat opens. The package gets the proof by itself; you write no code.

| | iOS | Android |
|---|---|---|
| Who confirms | Apple, with App Attest | Google, with Play Integrity |
| What Fellix needs | Your Team ID | Your Google project number, and the Firebase service account of that project |
| What you turn on | Nothing | The Play Integrity API in that Google project, and the project's link to the app in Play Console (Play Integrity API settings) |
| Where it does not work | The iOS simulator | An app that Google Play did not install, and a phone without Google Play |

Before you turn it on:

- The chat then opens in these apps only. It stops on your websites and on its booking page.
- An app that a person has not updated since you added this version of the package does not open the chat.
- Google checks 10,000 proofs a day for one project. An app of an anonymous visitor sends one when it starts a new chat,
  not when it opens the chat again. A signed-in person's app sends one a week. If you need more, ask Google for a higher
  limit in Play Console first.
- After 20 refused proofs in an hour from one address, Fellix asks Google no more for the anonymous visitors of that Android
  app there. A signed-in person is counted alone. So one stranger cannot use up your limit, but anonymous visitors on the same
  network wait.
- After 500 refused proofs of anonymous visitors in a day from one IPv6 /48 network, all your Android apps together, Fellix
  asks Google no more for the anonymous visitors there until the day has passed.
- After 5,000 refused proofs of anonymous visitors in a day, all your Android apps together, the chat opens on Android only for
  signed-in people and for chats that are open already, until the day has passed.

A person whose app cannot be confirmed reads that in the chat, with a button to try again.

## Who the person is

Your server signs a token with the channel's identity secret (HS256). Never put the secret in the app.

```js
jwt.sign({ sub: user.id, email: user.email, name: user.name }, process.env.FELLIX_IDENTITY_SECRET, { expiresIn: '12h' })
```

- `sub` and `exp` are required. Use the same `sub` as on your website, so the person keeps one history.
- The package keeps no token. Call `login` on each start.
- An app can stay open longer than the token holds. Give a `setUserJwtProvider`, and the package asks your app for a new
  one when Fellix refuses the old one.
- Call `logout` when the person signs out. Their conversation leaves the device.
- `setAttributes` is what the app claims. What you must be able to trust goes in the token.

## In this repository

- `ios/`, `android/`, `react-native/`: the packages. The npm package carries a copy of the first two
  (`npm run vendor`).
- `examples/`: one app for each, with UI tests. The Android one takes real pushes with `-Pfellix.firebase=<file>`, a file
  that holds your Firebase app's `apiKey`, `applicationId`, `projectId` and `gcmSenderId`.
- `docs/app-bridge.md`: what the packages and the chat page say to each other.
- `scripts/sync-strings`: takes the few native words from the widget's 17 languages.

## Licence

MIT. See [LICENSE](https://github.com/FellixAI/fellix-chat-sdk/blob/main/LICENSE).
