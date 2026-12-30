# BipoPush example: bare React Native

A React Native 0.86 app that updates itself over the air with `@bipopush/react-native`. Everything is in `App.tsx`: one screen with a color, and `<BipoUpdate />`, which looks for updates and shows the "Update available" sheet.

## Run it

```bash
npm install
npx bipopush login
npx bipopush init        # creates the app in your account and its signing key
(cd ios && pod install)
npm run ios:release
npm run android -- --mode release
```

Use a release build: a debug build loads its code from Metro, not from updates.

`init` creates `keys/private-key.pem`. Keep it out of git (it already is) and make a copy: only this key signs updates for your app.

## Ship an update

1. Change the color in `App.tsx`.
2. Run `npx bipopush release`.
3. In the app: **Check for update → Install**. The screen changes color.

Also try:

- **Later** instead of **Install**, then **Restart app**: the new version is running.
- `npx bipopush release --mandatory`: it installs right away, with no question.
- Rollback: disable the version in the dashboard, then **Restart app**. The previous version is back.
- Replace `assets/bear.png` (and `@2x`, `@3x`) and release: only the changed images are downloaded.

## What the native side has

- `ios/BipoDemo/AppDelegate.swift`: `recoverIfNeeded()` when the app opens and `activeBundleURL()` in `bundleURL()`.
- `android/app/src/main/java/com/bipodemo/MainApplication.kt`: `recoverIfNeeded()` and `bundleFilePath()`.

In your own app, `npx bipopush setup` makes these changes for you.
