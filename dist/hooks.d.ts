import type { CheckResult, ReleaseSummary } from "./client";
import { type AutoUpdateEvent, type AutoUpdateOptions, type NativeInfo, type UpdaterOptions } from "./updater";
export type UpdaterStatus = "idle" | "checking" | "downloading" | "ready" | "applying" | "error";
/**
 * State + actions for an update screen. Calls `notifyAppReady()` on mount so a healthy
 * bundle is confirmed (and a crashing one is rolled back on the next cold start).
 */
export declare function useUpdater(opts?: UpdaterOptions): {
    info: NativeInfo | null;
    check: CheckResult | null;
    status: UpdaterStatus;
    error: Error | null;
    releases: ReleaseSummary[];
    refreshInfo: () => Promise<NativeInfo>;
    refreshReleases: () => Promise<{
        channel: import("./client").Channel;
        releases: ReleaseSummary[];
    }>;
    checkUpdate: () => Promise<CheckResult | null>;
    downloadUpdate: () => Promise<{
        artifactId: string;
        bundleSize: number;
        downloadedSize: number;
        assetCount: number;
    } | null>;
    applyUpdate: () => Promise<{
        artifactId: string;
    } | null>;
    rollback: () => Promise<{
        artifactId: string | null;
    } | null>;
};
/**
 * Turns on automatic updates while the component is mounted (usually the app root).
 * Returns the last event, e.g. to show "Update ready — restart to apply".
 */
export declare function useAutoUpdate(options?: AutoUpdateOptions & {
    enabled?: boolean;
}): AutoUpdateEvent | null;
