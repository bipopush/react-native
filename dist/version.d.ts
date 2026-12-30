import { Text, type TextProps } from "react-native";
import { type NativeInfo } from "./updater";
/**
 * The running version as one string, `v<native version>-<build number>-v<update>`, e.g. `v1.4.0-27-v3`.
 * The last part is the over-the-air version; `v0` is the bundle that came with the store build.
 */
export declare function formatVersion(info: Pick<NativeInfo, "appVersion" | "buildNumber" | "currentVersion">): string;
/** `formatVersion()` of the running app; null until it is known, and without the native module (Expo Go). */
export declare function useVersion(): string | null;
/** A `<Text>` showing the running version (see `formatVersion`). Takes every Text prop, such as `style` or `onPress`. */
export declare function VersionLabel(props: TextProps): import("react").CElement<TextProps, Text> | null;
