[![BipoPush: OTA updates for React Native and Expo](https://bipopush.com/readme-banner.png)](https://bipopush.com)

# @bipopush/react-native

[![npm version](https://img.shields.io/npm/v/@bipopush/react-native.svg?label=npm)](https://www.npmjs.com/package/@bipopush/react-native) [![cli version](https://img.shields.io/npm/v/@bipopush/cli.svg?label=cli)](https://www.npmjs.com/package/@bipopush/cli) ![Platforms: iOS and Android](https://img.shields.io/badge/platforms-iOS%20%7C%20Android-lightgrey.svg) [![Docs](https://img.shields.io/badge/docs-bipopush.com-lightgrey.svg)](https://bipopush.com/docs) [![License: BipoPush](https://img.shields.io/badge/license-BipoPush-lightgrey.svg)](LICENSE)

Over-the-air (OTA) updates for React Native and Expo apps, with [BipoPush](https://bipopush.com). An alternative to CodePush and EAS Update.

Ship JavaScript, image and font changes to iOS and Android in minutes, without waiting for App Store and Google Play approval. Updates are signed, only what changed is downloaded, and an update that can't start rolls back by itself.

Free up to 1,000 monthly active devices, with no card. 50,000 devices cost $20 a month, about 90% less than EAS Update (public prices, December 2026). [See the plans](https://bipopush.com/#pricing).

## Install

```bash
npx @bipopush/cli wizard
```

Run it in your app's folder. It signs you in, registers the app, installs the SDK, sets it up and lets you try an update on a simulator. It works for Expo and bare React Native.

<details>
<summary>Prefer separate commands?</summary>

```bash
npx @bipopush/cli login     # sign in with your browser
npx @bipopush/cli init      # register the app (once per project)
npx @bipopush/cli setup     # install the SDK and the native lines
npx @bipopush/cli release   # publish a JavaScript update
```

Use these in scripts and AI agents too: the wizard needs a person at the terminal.

</details>

To do it by hand, see [Manual installation](#manual-installation).

## Usage

The wizard adds this to your app root:

```tsx
import { useAutoUpdate } from "@bipopush/react-native";

export default function App() {
  useAutoUpdate(); // checks on launch and when the app returns to the foreground
  return <Root />;
}
```

Want to ask people first? Use `<BipoUpdate />` instead of the hook. It shows a bottom sheet with **Install** and **Later**, and installs mandatory updates right away:

```tsx
import { BipoUpdate } from "@bipopush/react-native";

export default function App() {
  return (
    <>
      <Root />
      <BipoUpdate />
    </>
  );
}
```

Every app has its own look: `styles` takes React Native styles, typed as `BipoUpdateStyles`, and yours win over the default ones. `texts` changes the words.

```tsx
<BipoUpdate
  texts={{ ready: "New version", install: "Get it", later: "Not now" }}
  styles={{
    container: { backgroundColor: "rgba(0, 0, 0, 0.6)" },
    card: { backgroundColor: "#fffbeb", borderRadius: 16, padding: 24 },
    title: { color: "#78350f", fontFamily: "Georgia", fontSize: 24, fontWeight: "600" },
    subtitle: { color: "#92400e", fontSize: 15 },
    primaryButton: { backgroundColor: "#d97706", borderRadius: 12, borderWidth: 1, borderColor: "#92400e" },
    primaryButtonText: { color: "#ffffff", fontWeight: "700" },
    secondaryButton: { marginTop: 8 },
    secondaryButtonText: { color: "#92400e" },
  }}
/>
```

| Part | Style of | What it is |
|---|---|---|
| `container` | `View` | The dimmed area behind the sheet |
| `card` | `View` | The sheet itself: background, padding, radius, border |
| `title` | `Text` | Color, font family, size, weight |
| `subtitle` | `Text` | The line under the title |
| `primaryButton` | `View` | Install, Updating and OK |
| `primaryButtonText` | `Text` | Its text; the spinner takes the same color |
| `secondaryButton` | `View` | Later |
| `secondaryButtonText` | `Text` | Its text |

Ship one store build with it. From then on, publish an update whenever your JavaScript changes:

```bash
npx @bipopush/cli release
```

## Requirements

- React Native 0.74 or newer, or Expo SDK 51 or newer
- iOS 13.4 or newer, Android 7.1.1 or newer
- On React Native 0.74 and 0.75 without Expo, keep the New Architecture off on Android (the default)
- For Android's 16 KB memory pages, which Google Play asks for: React Native 0.77 or newer, or Expo SDK 53 or newer (the SDK itself supports them on any version)

## Manual installation

What the wizard does for you, step by step. Sign in first with `npx @bipopush/cli login`. Then add `useAutoUpdate()` as in [Usage](#usage).

### Expo

Expo Go can't load native modules: use a development or release build.

```bash
npx expo install @bipopush/react-native
npx @bipopush/cli init      # adds the plugin to app.json
npx expo prebuild
```

If you keep your own `ios/` and `android/` folders (bare workflow), don't run prebuild: `npx @bipopush/cli setup` edits them in place.

### React Native (bare)

```bash
npm i @bipopush/react-native
cd ios && pod install && cd ..
npx @bipopush/cli init      # writes your keys to Info.plist and AndroidManifest.xml
```

Add the small native hook to `AppDelegate.swift` and `MainApplication.kt`. `npx @bipopush/cli doctor` prints the exact lines for your files.

## More

- `sync()`, `useUpdater()`, `rollback()`, `getInfo()`, `<VersionLabel />` for manual control
- Coming from CodePush or EAS Update? Keep your code and change the import to `@bipopush/react-native/migrate/codepush` or `@bipopush/react-native/migrate/expo-updates`
- Docs: https://bipopush.com/docs
- For AI coding agents: https://bipopush.com/llms-full.txt
- Website: https://bipopush.com · contact@bipopush.com

## License

Use with a BipoPush account under the [BipoPush Software License](LICENSE) and the [Terms of Service](https://bipopush.com/terms).
