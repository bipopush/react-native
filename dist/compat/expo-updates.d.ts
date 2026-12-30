export declare enum UpdateCheckResultNotAvailableReason {
    NO_UPDATE_AVAILABLE_ON_SERVER = "noUpdateAvailableOnServer",
    UPDATE_REJECTED_BY_SELECTION_POLICY = "updateRejectedBySelectionPolicy",
    UPDATE_PREVIOUSLY_FAILED = "updatePreviouslyFailed",
    ROLLBACK_REJECTED_BY_SELECTION_POLICY = "rollbackRejectedBySelectionPolicy",
    ROLLBACK_NO_EMBEDDED = "rollbackNoEmbeddedConfiguration"
}
export declare enum UpdatesLogEntryCode {
    NONE = "None",
    NO_UPDATES_AVAILABLE = "NoUpdatesAvailable",
    UPDATE_ASSETS_NOT_AVAILABLE = "UpdateAssetsNotAvailable",
    UPDATE_SERVER_UNREACHABLE = "UpdateServerUnreachable",
    UPDATE_HAS_INVALID_SIGNATURE = "UpdateHasInvalidSignature",
    UPDATE_CODE_SIGNING_ERROR = "UpdateCodeSigningError",
    UPDATE_FAILED_TO_LOAD = "UpdateFailedToLoad",
    ASSETS_FAILED_TO_LOAD = "AssetsFailedToLoad",
    JS_RUNTIME_ERROR = "JSRuntimeError",
    INITIALIZATION_ERROR = "InitializationError",
    UNKNOWN = "Unknown"
}
export declare enum UpdatesLogEntryLevel {
    TRACE = "trace",
    DEBUG = "debug",
    INFO = "info",
    WARN = "warn",
    ERROR = "error",
    FATAL = "fatal"
}
export declare enum UpdatesCheckAutomaticallyValue {
    ON_LOAD = "ON_LOAD",
    ON_ERROR_RECOVERY = "ON_ERROR_RECOVERY",
    WIFI_ONLY = "WIFI_ONLY",
    NEVER = "NEVER"
}
export declare enum UpdateInfoType {
    NEW = "new",
    ROLLBACK = "rollback"
}
/** What expo-updates calls a manifest: the fields apps read, plus BipoPush's release details in metadata. */
export type Manifest = {
    id: string;
    createdAt: string;
    runtimeVersion: string;
    metadata: {
        message: string | null;
        version: number;
        mandatory: boolean;
    };
    extra?: Record<string, unknown>;
};
export type UpdateCheckResultRollBack = {
    isAvailable: false;
    manifest: undefined;
    isRollBackToEmbedded: true;
    reason: undefined;
};
export type UpdateCheckResultAvailable = {
    isAvailable: true;
    manifest: Manifest;
    isRollBackToEmbedded: false;
    reason: undefined;
};
export type UpdateCheckResultNotAvailable = {
    isAvailable: false;
    manifest: undefined;
    isRollBackToEmbedded: false;
    reason: UpdateCheckResultNotAvailableReason;
};
export type UpdateCheckResult = UpdateCheckResultRollBack | UpdateCheckResultAvailable | UpdateCheckResultNotAvailable;
export type UpdateFetchResultSuccess = {
    isNew: true;
    manifest: Manifest;
    isRollBackToEmbedded: false;
};
export type UpdateFetchResultFailure = {
    isNew: false;
    manifest: undefined;
    isRollBackToEmbedded: false;
};
export type UpdateFetchResultRollBackToEmbedded = {
    isNew: false;
    manifest: undefined;
    isRollBackToEmbedded: true;
};
export type UpdateFetchResult = UpdateFetchResultSuccess | UpdateFetchResultFailure | UpdateFetchResultRollBackToEmbedded;
export type UpdatesLogEntry = {
    timestamp: number;
    message: string;
    code: UpdatesLogEntryCode;
    level: UpdatesLogEntryLevel;
    updateId?: string;
    assetId?: string;
    stacktrace?: string[];
};
export type LocalAssets = Record<string, string>;
export type ReloadScreenOptions = Record<string, unknown>;
export type CurrentlyRunningInfo = {
    updateId?: string;
    channel?: string;
    createdAt?: Date;
    isEmbeddedLaunch: boolean;
    isEmergencyLaunch: boolean;
    emergencyLaunchReason: string | null;
    launchDuration?: number;
    manifest?: Partial<Manifest>;
    runtimeVersion?: string;
};
export type UpdateInfoNew = {
    type: UpdateInfoType.NEW;
    updateId: string;
    createdAt: Date;
    manifest: Manifest;
};
export type UpdateInfoRollback = {
    type: UpdateInfoType.ROLLBACK;
    updateId: undefined;
    createdAt: Date;
    manifest: undefined;
};
export type UpdateInfo = UpdateInfoNew | UpdateInfoRollback;
export type UseUpdatesReturnType = {
    currentlyRunning: CurrentlyRunningInfo;
    isStartupProcedureRunning: boolean;
    availableUpdate?: UpdateInfo;
    downloadedUpdate?: UpdateInfo;
    isUpdateAvailable: boolean;
    isUpdatePending: boolean;
    isChecking: boolean;
    isDownloading: boolean;
    isRestarting: boolean;
    restartCount: number;
    checkError?: Error;
    downloadError?: Error;
    lastCheckForUpdateTimeSinceRestart?: Date;
    downloadProgress?: number;
};
export type UpdatesNativeStateRollback = {
    commitTime: string;
};
export type UpdatesNativeStateMachineContext = {
    isStartupProcedureRunning: boolean;
    isUpdateAvailable: boolean;
    isUpdatePending: boolean;
    isChecking: boolean;
    isDownloading: boolean;
    isRestarting: boolean;
    restartCount: number;
    latestManifest?: Manifest;
    downloadedManifest?: Manifest;
    rollback?: UpdatesNativeStateRollback;
    checkError?: Error;
    downloadError?: Error;
    lastCheckForUpdateTime?: Date;
    sequenceNumber: number;
    downloadProgress: number;
};
export type UpdatesNativeStateChangeEvent = {
    context: UpdatesNativeStateMachineContext;
};
/** The native module is there (false in Expo Go and on the web). */
export declare const isEnabled: boolean;
export declare let updateId: string | null;
export declare let channel: string | null;
export declare let runtimeVersion: string | null;
export declare let isEmbeddedLaunch: boolean;
export declare const isEmergencyLaunch = false;
export declare const emergencyLaunchReason: string | null;
export declare const launchDuration: number | null;
export declare const isUsingEmbeddedAssets = false;
export declare const localAssets: LocalAssets;
export declare let manifest: Partial<Manifest>;
export declare let createdAt: Date | null;
/** BipoPush checks when the app asks (useAutoUpdate / checkForUpdateAsync); expo-updates' default was ON_LOAD. */
export declare const checkAutomatically: UpdatesCheckAutomaticallyValue | null;
export declare let latestContext: UpdatesNativeStateMachineContext;
export declare function addUpdatesStateChangeListener(listener: (event: UpdatesNativeStateChangeEvent) => void): {
    remove(): void;
};
/** For tests, as in expo-updates. */
export declare function emitTestStateChangeEvent(event: UpdatesNativeStateChangeEvent): void;
export declare function resetLatestContext(): void;
/**
 * How long the app must run without a fatal JavaScript error, after its first frame, before the launch counts as good.
 * Short on purpose: two launches that end before it (the user closes the app right away) roll a healthy bundle back.
 */
export declare const HEALTHY_AFTER_MS = 1000;
export declare function checkForUpdateAsync(): Promise<UpdateCheckResult>;
/** Downloads (and verifies) the newest version; reloadAsync then starts it. */
export declare function fetchUpdateAsync(): Promise<UpdateFetchResult>;
/** Starts the downloaded version (reloads the app). Without one, there is nothing to reload into. */
export declare function reloadAsync(_options?: {
    reloadScreenOptions?: ReloadScreenOptions;
}): Promise<void>;
export declare function getExtraParamsAsync(): Promise<Record<string, string>>;
export declare function setExtraParamAsync(_key: string, _value: string | null | undefined): Promise<void>;
export declare function readLogEntriesAsync(_maxAge?: number): Promise<UpdatesLogEntry[]>;
export declare function clearLogEntriesAsync(): Promise<void>;
export declare function setUpdateURLAndRequestHeadersOverride(_configOverride: {
    updateUrl: string;
    requestHeaders: Record<string, string>;
} | null): void;
export declare function setUpdateRequestHeadersOverride(_requestHeaders: Record<string, string> | null): void;
export declare function showReloadScreen(_options?: {
    reloadScreenOptions?: ReloadScreenOptions;
}): Promise<void>;
export declare function hideReloadScreen(): Promise<void>;
export declare function useUpdates(): UseUpdatesReturnType;
