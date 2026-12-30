/**
 * Migrating without touching imports: Metro resolves the packages you used before to BipoPush's drop-in
 * versions. In metro.config.js:
 *
 *   const { withBipoPush } = require("@bipopush/react-native/metro");
 *   module.exports = withBipoPush(config, { codePush: true });       // react-native-code-push, RevoPush
 *   module.exports = withBipoPush(config, { expoUpdates: true });    // expo-updates
 *   module.exports = withBipoPush(config, { stallion: true });       // react-native-stallion
 *
 * Remove the old SDK's native setup (CodePush's or Stallion's AppDelegate / MainApplication code, expo-updates' plugin) and
 * run `npx @bipopush/cli init`: only one OTA library can own the app's bundle.
 */
type Resolver = (context: unknown, moduleName: string, platform: string | null) => unknown;
type MetroConfig = {
    resolver?: {
        resolveRequest?: Resolver | null;
        [key: string]: unknown;
    };
    [key: string]: unknown;
};
export declare function withBipoPush<T extends MetroConfig>(config: T, options?: {
    codePush?: boolean;
    expoUpdates?: boolean;
    stallion?: boolean;
}): T;
export {};
