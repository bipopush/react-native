import { type Channel, type CheckResult, type UpdateInfo } from "./client";
export type NativeInfo = {
    platform: "ios" | "android";
    appVersion: string;
    buildNumber: string;
    bundleId: string;
    deviceId: string;
    osVersion?: string | null;
    brand?: string | null;
    model?: string | null;
    appKey: string | null;
    apiUrl: string | null;
    hasPublicKey: boolean;
    /** The embedded public key (sent with checks so the server skips versions this build would reject); absent before 0.3.4. */
    signingKey?: string | null;
    currentArtifactId: string | null;
    currentVersion: number | null;
    stagedArtifactId: string | null;
    stagedVersion: number | null;
    previousArtifactId: string | null;
    pendingVerification: boolean;
    /** A downloaded update will start on the next cold launch. */
    applyOnNextLaunch: boolean;
    /** Last automatic check (ms since epoch), or null. */
    lastCheckAt: number | null;
    /** Minimum seconds between automatic checks the server last asked for (absent on native builds before 0.3). */
    checkIntervalSeconds?: number | null;
    isEmbedded: boolean;
    /** Versions this device rolled back from, newest last (native builds before 0.3.4 don't keep them). */
    rolledBackArtifactIds?: string[] | null;
};
type NativeModule = {
    getInfo(): Promise<NativeInfo>;
    downloadUpdate(update: Record<string, unknown>): Promise<{
        artifactId: string;
        bundleSize: number;
        downloadedSize: number;
        assetCount: number;
    }>;
    missingAssets(assets: {
        path: string;
        sha256: string;
        size: number;
    }[]): Promise<string[]>;
    recordCheck(): Promise<void>;
    /** Missing on native builds before 0.3 (this JavaScript can reach them in an update). */
    setCheckInterval?(seconds: number): Promise<void>;
    applyOnNextLaunch(): Promise<void>;
    applyUpdate(): Promise<{
        artifactId: string;
    }>;
    rollback(): Promise<{
        artifactId: string | null;
    }>;
    reset(): Promise<void>;
    notifyAppReady(): Promise<{
        applied: string | null;
        crashRolledBack: string | null;
    }>;
    simulateCrashOnNextLaunch(): Promise<void>;
};
export type UpdaterOptions = {
    /** Defaults to BipoPushAppKey from Info.plist. */
    appKey?: string;
    /** Defaults to BipoPushApiUrl from Info.plist, then https://api.bipopush.com. */
    apiUrl?: string;
};
export declare function isNativeAvailable(): boolean;
export declare function getInfo(): Promise<NativeInfo>;
/**
 * Is there a newer bundle for this device? (Also registers the device for MAU.) Calls made while the same check
 * is in flight share its answer; once it returns, the next call asks the server again.
 */
export declare function checkUpdate(opts?: UpdaterOptions): Promise<CheckResult>;
type DownloadResult = Awaited<ReturnType<NativeModule["downloadUpdate"]>>;
/**
 * Downloads, verifies (SHA-256 of bundle and assets + signature) and stages the update.
 * Only assets this device does not have are downloaded. Runs only after `applyUpdate`.
 * Asking again while the same version downloads waits for that download instead of starting another.
 */
export declare function downloadUpdate(update: UpdateInfo, opts?: UpdaterOptions): Promise<DownloadResult>;
/** Versions this device can see (its channel and native version), newest first. */
export declare function listReleases(opts?: UpdaterOptions): Promise<{
    channel: Channel;
    releases: import("./client").ReleaseSummary[];
}>;
/** Starts the downloaded update on the next cold launch (no reload now). */
export declare function applyOnNextLaunch(): Promise<void>;
/** Activates the staged bundle and reloads the app. */
export declare function applyUpdate(): Promise<{
    artifactId: string;
}>;
/** Goes back to the previous OTA bundle (or the embedded one) and reloads. */
export declare function rollback(opts?: UpdaterOptions): Promise<{
    artifactId: string | null;
}>;
/** Drops every OTA bundle and reloads with the embedded bundle. */
export declare function reset(): Promise<void>;
/**
 * Call once the app has rendered. Confirms the running bundle is healthy (otherwise the next cold
 * start rolls back) and reports installs and automatic rollbacks. Resolves once the reports were sent (or failed),
 * so a check made afterwards can't reach the server first; checks also carry the rolled-back versions.
 */
export declare function notifyAppReady(opts?: UpdaterOptions): Promise<{
    applied: string | null;
    crashRolledBack: string | null;
}>;
export type SyncResult = {
    status: "rolled_back" | "up_to_date" | "downloaded";
    check: CheckResult;
};
/**
 * Full cycle: check → download → (optionally) apply. Returns what happened. Meant for a "check for updates"
 * button: one runs at a time (pressing again meanwhile gets the same result, with one download and one restart),
 * and for 10 seconds after "up to date" it answers that again without reaching the server.
 */
export declare function sync(opts?: UpdaterOptions & {
    applyImmediately?: boolean;
}): Promise<SyncResult>;
/**
 * Handles `<scheme>://bipopush/join?token=…` deeplinks. Returns the new channel,
 * or null when the URL is not a BipoPush link.
 */
export declare function handleDeepLink(url: string, opts?: UpdaterOptions): Promise<Channel | null>;
export declare function leaveStaging(opts?: UpdaterOptions): Promise<{
    channel: Channel;
}>;
/** Test helper for the crash guard demo. */
export declare function simulateCrashOnNextLaunch(): Promise<void>;
export type InstallMode = "immediate" | "nextLaunch" | "onResume";
export type AutoUpdateEvent = {
    type: "skipped";
    reason: "interval" | "busy";
} | {
    type: "checked";
    result: CheckResult;
} | {
    type: "downloaded";
    version: number;
    installMode: InstallMode;
} | {
    type: "applying";
    version: number;
} | {
    type: "rolledBack";
} | {
    type: "joinedChannel";
    channel: Channel;
} | {
    type: "error";
    error: Error;
};
export type AutoUpdateOptions = UpdaterOptions & {
    /** Check when the app starts (default true). */
    checkOnLaunch?: boolean;
    /** Check when the app comes back to the foreground (default true). */
    checkOnResume?: boolean;
    /** Minimum seconds between checks; defaults to the server's suggestion (30 min). */
    minIntervalSeconds?: number;
    /** When a regular update is applied (default "nextLaunch", never interrupts the user). */
    installMode?: InstallMode;
    /** When a mandatory update is applied (default "immediate"). */
    mandatoryInstallMode?: InstallMode;
    /** For "onResume": minimum seconds in the background before applying (default 0). */
    minimumBackgroundSeconds?: number;
    /** Follow channel invite links (`<scheme>://bipopush/join?token=…`) and check right away (default true). */
    channelLinks?: boolean;
    onEvent?: (event: AutoUpdateEvent) => void;
};
/**
 * Automatic updates: confirms the running bundle, then checks on launch and on resume, downloads in the background
 * and applies according to the install mode. Resumes respect a minimum interval that survives restarts; a cold start
 * always checks (so a disabled version or a fix reaches the device on its next launch), unless the server asked for a
 * longer interval or `minIntervalSeconds` is set. Returns a function that stops listening.
 */
export declare function startAutoUpdate(options?: AutoUpdateOptions): () => void;
export {};
