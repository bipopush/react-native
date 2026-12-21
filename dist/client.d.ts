export declare const DEFAULT_API_URL = "https://api.bipopush.com";
/** "production" or any channel created for the app (staging, beta…). */
export type Channel = string;
export type AssetEntry = {
    path: string;
    sha256: string;
    size: number;
};
export type UpdateInfo = {
    artifactId: string;
    /** v1, v2… per channel, platform and native app version. */
    version: number;
    message: string | null;
    /** Install right away (the latest or a skipped version was published with --mandatory). */
    mandatory: boolean;
    /** Every asset the bundle needs (images, fonts…). Only missing ones are downloaded. */
    assets: AssetEntry[];
    sha256: string;
    /** Null when the app doesn't sign its releases (the device then checks only the SHA-256). */
    signature: string | null;
    bundleSize: number;
    createdAt: string;
    download: {
        kind: "full" | "patch";
        url: string;
        size: number;
        baseArtifactId?: string;
        format?: string;
    };
};
/** Patch formats the native module applies; the API offers a full bundle otherwise. */
export declare const PATCH_FORMATS: string[];
export type CheckResult = {
    updateAvailable: boolean;
    /** The running bundle was disabled and nothing else is served: go back to the embedded bundle. */
    rollback: boolean;
    channel: Channel;
    update?: UpdateInfo;
    /** Server-suggested minimum seconds between automatic checks. */
    checkIntervalSeconds?: number;
    /** The app is over its plan's MAU limit and this (new) device gets no updates for now. */
    limited?: boolean;
    /** Why the device gets no update: the plan's MAU or its monthly download quota. */
    /** inactive: the app is over its organization's app limit; devices keep the version they run. */
    limitReason?: "mau" | "downloads" | "inactive";
};
export type DeviceContext = {
    appKey: string;
    apiUrl?: string;
    deviceId: string;
    platform: "ios" | "android";
    appVersion: string;
    buildNumber?: string | null;
    osVersion?: string | null;
    brand?: string | null;
    model?: string | null;
    currentArtifactId?: string | null;
    /** Public key embedded in the build, or null when it has none; left out by native builds before 0.3.4. */
    signingKey?: string | null;
    /** Versions this device rolled back from, so the server never offers them again even if a report was lost. */
    rolledBackArtifactIds?: string[];
};
export declare class BipoError extends Error {
    readonly status: number;
    readonly code: string;
    constructor(status: number, code: string, message: string);
}
/** Asks the API whether a newer bundle exists for this device, native version and channel. */
export declare function checkForUpdate(ctx: DeviceContext): Promise<CheckResult>;
/** Download links for assets this device does not have (only hashes in that version's manifest). */
export declare function fetchAssetUrls(ctx: Pick<DeviceContext, "appKey" | "apiUrl" | "deviceId">, artifactId: string, hashes: string[]): Promise<{
    urls: Record<string, string>;
}>;
export type ReleaseSummary = {
    artifactId: string;
    version: number;
    message: string | null;
    publishedAt: string;
    status: "live" | "disabled" | "expired";
    size: number;
};
/** Versions visible to this device (its channel and native version), newest first. */
export declare function fetchReleases(ctx: Omit<DeviceContext, "currentArtifactId">): Promise<{
    channel: Channel;
    releases: ReleaseSummary[];
}>;
export declare function report(ctx: Pick<DeviceContext, "appKey" | "apiUrl" | "deviceId">, artifactId: string | null, event: "downloaded" | "applied" | "rolled_back" | "failed", message?: string, 
/** For rolled_back: the version the device left (counted against it in the release analytics). */
fromArtifactId?: string | null): Promise<unknown>;
export declare function joinChannel(ctx: Omit<DeviceContext, "currentArtifactId">, token: string): Promise<{
    channel: Channel;
}>;
export declare function leaveChannel(ctx: Pick<DeviceContext, "appKey" | "apiUrl" | "deviceId">): Promise<{
    channel: Channel;
}>;
