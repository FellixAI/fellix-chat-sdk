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
| `boot` | `jwt`, `attributes`, `language`, `scheme`, `open`, `target`, `insets`, `reset` | First, once for each load. `reset`: the person signed out while no page was open |
| `identify` | `jwt` | |
| `attributes` | `attributes` | Text, numbers and yes/no only |
| `context` | `language`, `scheme` | |
| `track` | `id`, `name` | The page answers `tracked` with the `id` |
| `visibility` | `open` | Whether the person sees the chat |
| `insets` | `top`, `right`, `bottom`, `left` | Android's safe area, in CSS pixels |
| `go` | `target` | |
| `logout` | | |

`target`: `view` (`chat`, `help`, `schedule`), `conversation_id`, `article_id`, `text`, `button`. The text is put in the message box
and never sent. With `button`, the key of a chat button, the page presses that button: its message is sent, or `text` in its
place. A page from before `button` passes over it.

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
| `file` | `name`, `mime`, `text` | A calendar file for the app to open or share |

A link leaves the web view: the app may take it (`onLink`), and otherwise the system opens `http`, `https`, `mailto`, `tel`
and app links. Code, local files and data never open.
