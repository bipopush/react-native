import { Animated, View, type StyleProp, type TextStyle, type ViewStyle } from "react-native";
import { type UpdaterOptions } from "./updater";
export type BipoUpdateTexts = {
    /** Title of a regular update. */
    ready: string;
    /** Text of a regular update; gets the version number. */
    readyHint: (version: number) => string;
    install: string;
    later: string;
    /** Title of a mandatory update. */
    required: string;
    updatingHint: string;
    updating: string;
    /** What `BipoUpdate.check()` shows when there is nothing new. */
    latest: string;
    latestHint: string;
    close: string;
};
declare const LANGS: {
    en: BipoUpdateTexts;
    pt: BipoUpdateTexts;
};
/** The languages the sheet speaks. */
export type BipoUpdateLang = keyof typeof LANGS;
/** Each part of the sheet; what you pass goes over the default look. */
export type BipoUpdateStyles = {
    /** The dimmed area behind the card. */
    container?: StyleProp<ViewStyle>;
    /** The white (or dark) sheet: background, padding, radius, border. */
    card?: StyleProp<ViewStyle>;
    /** Color, font family, size, weight… */
    title?: StyleProp<TextStyle>;
    subtitle?: StyleProp<TextStyle>;
    /** Install and OK. */
    primaryButton?: StyleProp<ViewStyle>;
    primaryButtonText?: StyleProp<TextStyle>;
    /** Later. */
    secondaryButton?: StyleProp<ViewStyle>;
    secondaryButtonText?: StyleProp<TextStyle>;
};
export type BipoUpdateProps = UpdaterOptions & {
    /** Language of the texts (default: the device's, or English). */
    lang?: BipoUpdateLang;
    /** Replaces the texts, all or some of them. */
    texts?: Partial<BipoUpdateTexts>;
    /** Your look for the sheet, part by part. */
    styles?: BipoUpdateStyles;
};
/**
 * Automatic updates with a bottom sheet, once at the app root. A regular update is downloaded in the background and the
 * sheet offers Install (restarts now) or Later (starts on the next launch); a mandatory one installs right away.
 * It replaces `useAutoUpdate()`: use one or the other. Renders nothing without the native module (Expo Go).
 */
declare function UpdateSheet({ lang, texts, styles, ...options }: BipoUpdateProps): import("react").FunctionComponentElement<Animated.AnimatedProps<import("react-native").ViewProps & import("react").RefAttributes<View>>> | null;
export declare const BipoUpdate: typeof UpdateSheet & {
    displayName: string;
    /**
     * For a "Check for update" button: checks now and opens the sheet with the new version, or with "You're up to
     * date". Resolves to false when there is nothing new (or without the native module, in Expo Go).
     */
    check(): Promise<boolean>;
};
export {};
