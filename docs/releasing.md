# Releasing

The three packages share one version and one commit. A published version cannot be changed or taken back.

1. Set the version in `react-native/package.json` (then `npm install --package-lock-only` there), `android/gradle.properties`,
   `ios/Sources/FellixChat/ChatPage.swift` and the Android line of `README.md`, and the date in `CHANGELOG.md`. Commit.
2. `scripts/release build` writes the npm package and the signed Maven Central bundle to `build/release/`, and the commit they
   are from.
3. Install both from these files in an app, and open the chat.
4. Push the commit to `main` as a fast-forward: the upload takes the packages of this very commit only. The repository must be public now: the packages link to it, and the Swift package installs from it.
5. Android: `scripts/release upload`, then press Publish on the
   [deployments page](https://central.sonatype.com/publishing/deployments).
6. React Native: `npm login`, or an access token that may write to `@fellixai`, then `npm publish build/release/fellixai-react-native-<version>.tgz`.
7. iOS: `git tag <version> "$(cat build/release/commit)"`, then `git push origin <version>`.

What the accounts and the machine need, once:

- JDK 21, Node, and the Android SDK, named by `ANDROID_HOME`.
- The namespace `ai.fellix` on Maven Central, verified by a DNS TXT record on `fellix.ai`. The record stays.
- An npm account that may publish in the organization `fellixai`, with two-factor authentication.
- The signing key of `support@fellix.ai` in GnuPG. Its password is the Keychain item `fellix-maven-signing`.
- Its public half on a key server, before the first upload: `gpg --keyserver keyserver.ubuntu.com --send-keys <key id>`.
- For the upload, a user token from <https://central.sonatype.com/account>, stored as `username:password` in the Keychain item
  `fellix-maven-central`: `security add-generic-password -a support@fellix.ai -s fellix-maven-central -w`.
