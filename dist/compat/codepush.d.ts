/**
 * Drop-in replacement for react-native-code-push (also what RevoPush ships): the same default export, HOC,
 * methods and enums, on top of BipoPush. Swap the import, or let `withBipoPush` (metro) do it:
 *
 *   import codePush from "@bipopush/react-native/migrate/codepush";
 *   export default codePush({ checkFrequency: codePush.CheckFrequency.ON_APP_RESUME })(App);
 *
 * Differences: deployment keys don't pick the channel (each device follows its BipoPush channel; test
 * devices join one with an invite link) and the version label is BipoPush's ("v3").
 */
import { type ComponentType } from "react";
export declare const InstallMode: {
    readonly IMMEDIATE: 0;
    readonly ON_NEXT_RESTART: 1;
    readonly ON_NEXT_RESUME: 2;
    readonly ON_NEXT_SUSPEND: 3;
};
export declare const SyncStatus: {
    readonly UP_TO_DATE: 0;
    readonly UPDATE_INSTALLED: 1;
    readonly UPDATE_IGNORED: 2;
    readonly UNKNOWN_ERROR: 3;
    readonly SYNC_IN_PROGRESS: 4;
    readonly CHECKING_FOR_UPDATE: 5;
    readonly AWAITING_USER_ACTION: 6;
    readonly DOWNLOADING_PACKAGE: 7;
    readonly INSTALLING_UPDATE: 8;
};
export declare const CheckFrequency: {
    readonly ON_APP_START: 0;
    readonly ON_APP_RESUME: 1;
    readonly MANUAL: 2;
};
export declare const UpdateState: {
    readonly RUNNING: 0;
    readonly PENDING: 1;
    readonly LATEST: 2;
};
export declare const DeploymentStatus: {
    readonly FAILED: "DeploymentFailed";
    readonly SUCCEEDED: "DeploymentSucceeded";
};
type Mode = (typeof InstallMode)[keyof typeof InstallMode];
type Status = (typeof SyncStatus)[keyof typeof SyncStatus];
export type UpdateDialog = {
    appendReleaseDescription?: boolean;
    descriptionPrefix?: string;
    mandatoryContinueButtonLabel?: string;
    mandatoryUpdateMessage?: string;
    optionalIgnoreButtonLabel?: string;
    optionalInstallButtonLabel?: string;
    optionalUpdateMessage?: string;
    title?: string;
};
export type SyncOptions = {
    /** Ignored: devices follow their BipoPush channel. */
    deploymentKey?: string;
    installMode?: Mode;
    mandatoryInstallMode?: Mode;
    minimumBackgroundDuration?: number;
    updateDialog?: boolean | UpdateDialog;
    checkFrequency?: (typeof CheckFrequency)[keyof typeof CheckFrequency];
    /** Ignored (a disabled version always rolls devices back). */
    rollbackRetryOptions?: unknown;
    ignoreFailedUpdates?: boolean;
};
export type DownloadProgress = {
    totalBytes: number;
    receivedBytes: number;
};
export type LocalPackage = {
    appVersion: string;
    deploymentKey: string;
    description: string;
    failedInstall: boolean;
    isFirstRun: boolean;
    isMandatory: boolean;
    isPending: boolean;
    label: string;
    packageHash: string;
    packageSize: number;
    install(installMode?: Mode, minimumBackgroundDuration?: number): Promise<void>;
};
export type RemotePackage = Omit<LocalPackage, "isFirstRun" | "install"> & {
    downloadUrl: string;
    download(progress?: (p: DownloadProgress) => void): Promise<LocalPackage>;
};
/** The newer version for this device, or null. (deploymentKey is ignored.) */
export declare function checkForUpdate(_deploymentKey?: string): Promise<RemotePackage | null>;
/** The running (or pending) version, or null while the app runs the bundle shipped in the store build. */
export declare function getUpdateMetadata(updateState?: (typeof UpdateState)[keyof typeof UpdateState]): Promise<LocalPackage | null>;
/** Confirms the running version works (otherwise the next cold start rolls it back). */
export declare function notifyAppReady(): Promise<void>;
export declare const notifyApplicationReady: typeof notifyAppReady;
/** Restarts into the pending version (or only when one is pending, like CodePush). */
export declare function restartApp(onlyIfUpdateIsPending?: boolean): Promise<void>;
/** Holds immediate installs until allowRestart (e.g. during onboarding or a payment). */
export declare function disallowRestart(): void;
export declare function allowRestart(): void;
/** Drops every downloaded version; the next launch runs the store build's bundle. */
export declare function clearUpdates(): Promise<void>;
/**
 * Check, download and install in one call, reporting each step like CodePush. Mandatory versions use
 * mandatoryInstallMode (default IMMEDIATE), the others installMode (default ON_NEXT_RESTART).
 */
export declare function sync(options?: SyncOptions, syncStatusChangedCallback?: (status: Status) => void, downloadProgressCallback?: (progress: DownloadProgress) => void): Promise<Status>;
type CodePush = {
    <P extends object>(options: SyncOptions): (Root: ComponentType<P>) => ComponentType<P>;
    <P extends object>(Root: ComponentType<P>): ComponentType<P>;
};
declare const codePush: CodePush & {
    InstallMode: {
        readonly IMMEDIATE: 0;
        readonly ON_NEXT_RESTART: 1;
        readonly ON_NEXT_RESUME: 2;
        readonly ON_NEXT_SUSPEND: 3;
    };
    SyncStatus: {
        readonly UP_TO_DATE: 0;
        readonly UPDATE_INSTALLED: 1;
        readonly UPDATE_IGNORED: 2;
        readonly UNKNOWN_ERROR: 3;
        readonly SYNC_IN_PROGRESS: 4;
        readonly CHECKING_FOR_UPDATE: 5;
        readonly AWAITING_USER_ACTION: 6;
        readonly DOWNLOADING_PACKAGE: 7;
        readonly INSTALLING_UPDATE: 8;
    };
    CheckFrequency: {
        readonly ON_APP_START: 0;
        readonly ON_APP_RESUME: 1;
        readonly MANUAL: 2;
    };
    UpdateState: {
        readonly RUNNING: 0;
        readonly PENDING: 1;
        readonly LATEST: 2;
    };
    DeploymentStatus: {
        readonly FAILED: "DeploymentFailed";
        readonly SUCCEEDED: "DeploymentSucceeded";
    };
    DEFAULT_UPDATE_DIALOG: Required<UpdateDialog>;
    sync: typeof sync;
    checkForUpdate: typeof checkForUpdate;
    getUpdateMetadata: typeof getUpdateMetadata;
    notifyAppReady: typeof notifyAppReady;
    notifyApplicationReady: typeof notifyAppReady;
    restartApp: typeof restartApp;
    disallowRestart: typeof disallowRestart;
    allowRestart: typeof allowRestart;
    clearUpdates: typeof clearUpdates;
};
/** Like react-native-code-push's typings: the enums (codePush.SyncStatus…) are types too. */
declare namespace codePush {
    type InstallMode = (typeof InstallMode)[keyof typeof InstallMode];
    type SyncStatus = (typeof SyncStatus)[keyof typeof SyncStatus];
    type CheckFrequency = (typeof CheckFrequency)[keyof typeof CheckFrequency];
    type UpdateState = (typeof UpdateState)[keyof typeof UpdateState];
    type DeploymentStatus = (typeof DeploymentStatus)[keyof typeof DeploymentStatus];
}
export default codePush;
