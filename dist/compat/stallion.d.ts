/**
 * Drop-in replacement for react-native-stallion (same exports, types and event names as 2.5.0), on top of
 * BipoPush. Swap the import, or let `withBipoPush` (metro) do it:
 *
 *   import { withStallion, useStallionUpdate, restart } from "@bipopush/react-native/migrate/stallion";
 *   export default withStallion(App);
 *
 * withStallion checks on launch and on resume, downloads in the background and applies on the next launch or on
 * restart(). A mandatory version is never forced: like Stallion, `newReleaseBundle.isMandatory` lets the app decide.
 *
 * Differences: test devices join a BipoPush channel with an invite link instead of a PIN and buckets; hashes
 * (releaseHash, sha256Checksum, ACTIVE_RELEASE_HASH) are BipoPush version ids; ACTIVE_RELEASE_HASH is null until
 * the native module answers, right after launch; restart() does nothing without a downloaded version.
 */
import { type ComponentType, type FC } from "react";
export declare enum NativeEventTypesProd {
    DOWNLOAD_STARTED_PROD = "DOWNLOAD_STARTED_PROD",
    DOWNLOAD_ERROR_PROD = "DOWNLOAD_ERROR_PROD",
    DOWNLOAD_PROGRESS_PROD = "DOWNLOAD_PROGRESS_PROD",
    DOWNLOAD_COMPLETE_PROD = "DOWNLOAD_COMPLETE_PROD",
    SYNC_ERROR_PROD = "SYNC_ERROR_PROD",
    ROLLED_BACK_PROD = "ROLLED_BACK_PROD",
    INSTALLED_PROD = "INSTALLED_PROD",
    STABILIZED_PROD = "STABILIZED_PROD",
    EXCEPTION_PROD = "EXCEPTION_PROD",
    AUTO_ROLLED_BACK_PROD = "AUTO_ROLLED_BACK_PROD"
}
export interface IStallionNativeEventData {
    type: NativeEventTypesProd;
    eventId: string;
    eventTimestamp: number;
    releaseHash?: string;
    error?: string;
    progress?: string;
    meta?: string;
}
export interface IUpdateMeta {
    version: number;
    author: string;
    bucketId: string;
    sha256Checksum: string;
    releaseNote: string;
    size: number;
    platform: string;
    isCIUploaded: boolean;
    isPromoted: boolean;
    createdAt: string;
    updatedAt: string;
    __v: number;
    id: string;
    isMandatory: boolean;
}
export interface IUseStallionUpdate {
    isRestartRequired: boolean;
    currentlyRunningBundle: IUpdateMeta | null;
    newReleaseBundle: IUpdateMeta | null;
}
export interface IUseStallionModal {
    showModal: () => void;
}
export interface IStallionDevMenuProps {
    onClosePress: () => void;
}
export interface IStallionInitParams {
    /** Ignored: the API address comes from the native build. */
    baseUrl?: string;
}
type EventListener = (data?: IStallionNativeEventData) => void;
/** The version this process started with. Null on the store build's bundle, and until the native module answers. */
export declare let ACTIVE_RELEASE_HASH: string | null;
/** Checks for a newer version and downloads it now; one runs at a time. Follow it with useStallionUpdate or the events. */
export declare function sync(): void;
/** Restarts into the downloaded version. Without one, there is nothing to restart into. */
export declare function restart(): void;
export declare function addEventListener(listener: EventListener): void;
export declare function removeEventListener(listenerToRemove: EventListener): void;
/** Wrap the root component: turns on updates and holds the dev menu opened by useStallionModal(). */
export declare function withStallion<T extends object>(BaseComponent: ComponentType<T>, _initParams?: IStallionInitParams): FC<T>;
export declare function useStallionUpdate(): IUseStallionUpdate;
export declare function useStallionModal(): IUseStallionModal;
/** Kept for compatibility: BipoPush reads its configuration from the native build. */
export declare function useStallionConfig(): {
    updateStallionConfig: () => void;
};
/** The running and downloaded versions and this device's channel, with check, restart and leave-channel actions. */
export declare const StallionDevMenu: FC<IStallionDevMenuProps>;
export {};
