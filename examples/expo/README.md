# BipoPush example: Expo

An Expo SDK 57 app that updates itself over the air with `@bipopush/react-native`. Everything is in `App.tsx`: one screen with a color, and `<BipoUpdate />`, which looks for updates and shows the "Update available" sheet.

## Run it

```bash
npm install
npx bipopush login
npx bipopush init        # creates the app in your account and its signing key
npx expo run:ios --configuration Release
npx expo run:android --variant release
```

Use a release build: a debug build loads its code from Metro, and Expo Go can't install updates.

`init` creates `keys/private-key.pem`. Keep it out of git (it already is) and make a copy: only this key signs updates for your app.

## Ship an update

1. Change the color in `App.tsx`.
2. Run `npx bipopush release`.
3. In the app: **Check for update → Install**. The screen changes color.

Also try:

- **Later** instead of **Install**, then **Restart app**: the new version is running.
- `npx bipopush release --mandatory`: it installs right away, with no question.
- Rollback: disable the version in the dashboard, then **Restart app**. The previous version is back.
