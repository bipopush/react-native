# @bipopush/react-native

Over-the-air updates for React Native and Expo apps, with [BipoPush](https://bipopush.com).

Ship JavaScript, image and font changes to iOS and Android without a store review. Updates are signed, only what changed is downloaded, and a bad update rolls back by itself.

## Install

```bash
npx @bipopush/cli login     # sign in
npx @bipopush/cli init      # register the app (once per project)
npx @bipopush/cli setup     # install the SDK and the native lines
```

`setup` does everything below for you. This is what it sets up, if you prefer to do it by hand.

## Expo

Expo Go can't load native modules: use a development or release build.

```bash
npx expo install @bipopush/react-native
npx @bipopush/cli init      # adds the plugin to app.json
npx expo prebuild
```

## React Native (bare)

```bash
npm i @bipopush/react-native
cd ios && pod install
npx @bipopush/cli init      # writes your keys to Info.plist and AndroidManifest.xml
```

Add the small native hook to `AppDelegate.swift` and `MainApplication.kt`. `npx @bipopush/cli doctor` prints the exact lines for your files.

## Use it

```tsx
import { useAutoUpdate } from "@bipopush/react-native";

export default function App() {
  useAutoUpdate(); // checks on launch and when the app returns to the foreground
  return <Root />;
}
```

Publish an update:

```bash
npx @bipopush/cli release
```

## More

- `sync()`, `useUpdater()`, `rollback()`, `getInfo()`, `<VersionLabel />` for manual control
- Drop-in replacements: `@bipopush/react-native/codepush` and `@bipopush/react-native/expo-updates`
- Docs: https://app.bipopush.com/docs
- For AI coding agents: https://bipopush.com/llms-full.txt
- Website: https://bipopush.com · contact@bipopush.com

## License

Use with a BipoPush account under the [BipoPush Software License](LICENSE) and the [Terms of Service](https://bipopush.com/terms).
