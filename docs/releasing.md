# Releasing

The three packages share one version and one commit. A published version cannot be changed or taken back.

1. Set the version in `react-native/package.json`, `android/gradle.properties` and `ios/Sources/FellixChat/ChatPage.swift`,
   and the date in `CHANGELOG.md`. Commit.
2. `scripts/release build` writes the npm package and the signed Maven Central bundle to `build/release/`.
3. Install both from these files in an app, and open the chat.
4. Android: `scripts/release upload`, then press Publish on the
   [deployments page](https://central.sonatype.com/publishing/deployments).
5. React Native: `npm login`, then `npm publish build/release/fellix-react-native-<version>.tgz`.
6. iOS: `git tag <version>` and push the tag. The Swift package installs from this repository, so it must be public.

What the machine needs, once:

- The signing key of `support@fellix.ai` in GnuPG. Its password is the Keychain item `fellix-maven-signing`.
- Its public half on a key server, before the first upload: `gpg --keyserver keyserver.ubuntu.com --send-keys <key id>`.
- For the upload, a user token from <https://central.sonatype.com/account>, stored as `username:password` in the Keychain item
  `fellix-maven-central`: `security add-generic-password -a support@fellix.ai -s fellix-maven-central -w`.
