# Moving from `@intercom/intercom-react-native`

1. Replace the package, and change the import:

   ```ts
   import Intercom from '@fellix/react-native/intercom'
   ```

2. Start it from JavaScript. Remove Intercom's native setup (`IntercomModule.initialize`, the Expo plugin).

   ```ts
   await Intercom.initialize('', 'wc_pk_…') // the second value is the Fellix channel key
   ```

3. On your server, sign the same token with the Fellix identity secret. Fellix reads the person's id from `sub`;
   `exp` is required.

4. Call `setUserJwt` before `loginUserWithUserAttributes`, as with Intercom's Messenger Security.

## Each call

| Intercom | Here |
|---|---|
| `initialize`, `present`, `presentMessageComposer`, `hideIntercom`, `logout` | The same |
| `setUserJwt`, `setUserJwtProvider`, `removeUserJwtProvider` | The same. The provider is asked at sign-in |
| `loginUserWithUserAttributes`, `updateUser` | The token names the person. The attributes are kept beside them |
| `loginUnidentifiedUser` | The person stays anonymous, which is how a Fellix chat starts |
| `isUserLoggedIn` | True after a login call since the app started |
| `logEvent(name, metadata)` | The name is recorded. **The metadata is not** |
| `presentSpace` | `helpCenter` opens the help centre. The others open the chat |
| `presentContent` | An article or a conversation, by its **Fellix** id. Collections open the help centre |
| `getUnreadConversationCount` | Unread replies, not unread conversations |
| `addEventListener(IntercomUnreadCountDidChange)` | The same |
| `setLauncherVisibility`, `setBottomPadding`, `setThemeMode` | The same |

These answer `false` and do nothing. In development each says so once in the console: `setUserHash` (use a token),
`sendTokenToIntercom` (no push in this version), `setInAppMessageVisibility`, `suppressProactiveContent`,
`setMessengerStyleId`, `setLogLevel`, `setAuthTokens`, `presentContent` with a survey or a carousel, and the window events.

These do not exist, so TypeScript finds them for you: `fetchLoggedInUserAttributes`, `fetchHelpCenterCollections`,
`fetchHelpCenterCollection`, `searchHelpCenter`, `handlePushMessage`.
