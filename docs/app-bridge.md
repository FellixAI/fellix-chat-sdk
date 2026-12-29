# The bridge between the packages and the chat page

The packages show `https://widget.fellix.ai/app` in a web view. The page frames the same panel as the website and speaks
to the native side in JSON. The page's half is `apps/widget/src/app-bridge.ts` and `app-host.ts` in the Fellix frontend.

**Shipped apps live for years.** This contract only grows. A message or a field is never removed or renamed. Each side
passes over what it does not know.

## The address

`/app?k=<channel key>&platform=ios|android&sdk=<version>&app=<bundle id or package name>`

The person's token never stands in the address. It goes over the bridge.

## From the app to the page

`window.FellixApp.receive(message)`, after the page said `loaded`.

| `type` | Fields | |
|---|---|---|
| `boot` | `jwt`, `attributes`, `language`, `scheme`, `open`, `target`, `insets`, `push`, `reset`, `sign_out` | First, once for each load. `reset`: the person signed out while no page was open |
| `identify` | `jwt` | |
| `attributes` | `attributes` | Text, numbers and yes/no only |
| `context` | `language`, `scheme` | |
| `track` | `id`, `name` | The page answers `tracked` with the `id` |
| `visibility` | `open` | Whether the person sees the chat |
| `insets` | `top`, `right`, `bottom`, `left` | Android's safe area, in CSS pixels |
| `go` | `target` | |
| `push` | `push` | The phone's push token, when the app gives it or it changes |
| `logout` | `sign_out` | |
| `proof` | `challenge`, `proof` | Answers `proof_needed`. `proof` is null when the phone can give none |

`target`: `view` (`chat`, `help`, `schedule`), `conversation_id`, `article_id`, `text`, `button`. The text is put in the message box
and never sent. With `button`, the key of a chat button, the page presses that button: its message is sent, or `text` in its
place. A page from before `button` passes over it.

`push`: `provider` (`apns` or `fcm`), `token`, and `sandbox` for an Apple token of a development build. The page registers
the phone for each session, so whoever is signed in takes its pushes. A page from before `push` passes over it.

`sign_out`: the app's own name for its last sign-out. The page gives it back in `signed_out` once the server knows. Until then
the app keeps the name, loads the page on each start and sends the name in `boot`.
A name the page has not met before is a sign-out it never heard, so it forgets the thread then, as with `reset`.

## A proof

The server gives a challenge, and one challenge opens one session. The proof is made for the SHA-256 of the challenge's text:

- iOS: an App Attest statement for a new key, in base64. The hash is the `clientDataHash`.
- Android: a Play Integrity standard token. The hash, in base64url without padding, is the `requestHash`, and
  `play_project_number` is the Google Cloud project.

## A push

Fellix sends it with the business's own key. Its data holds `fellix: "chat"`, `conversation_id` and `unread_count`, all text.
On Android it names the notification channel `fellix_chat` and the tag `fellix-<conversation id>`.

## From the page to the app

JSON text through `webkit.messageHandlers.fellix` on iOS and `FellixNative` on Android. Both take messages from our own
origin only.

| `type` | Fields | |
|---|---|---|
| `loaded` | `bridge` (1) | The page listens. The app sends `boot` |
| `ready` | | The panel is drawn. The app takes its spinner away |
| `unread` | `count` | |
| `close` | | The person pressed the close button. One press can say it twice |
| `token_needed` | | The server refused the person's token, as it does once it ran out. The app answers with `identify`, with the same token when it has no other |
| `tracked` | `id` | |
| `signed_out` | `id` | The server knows of the sign-out with this name, and of all before it |
| `file` | `name`, `mime`, `text` | A calendar file for the app to open or share |
| `proof_needed` | `challenge`, `play_project_number` | The chat opens in the business's verified apps only. The app answers with `proof` |

A link leaves the web view: the app may take it (`onLink`), and otherwise the system opens `http`, `https`, `mailto`, `tel`
and app links. Code, local files and data never open.
