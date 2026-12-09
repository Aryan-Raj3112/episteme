package com.aryan.reader.shared

/**
 * iOS launch scope. Google sign-in and the destructive cloud-data clear stay
 * hidden; wallet top-ups, Cloud TTS, CloudKit library sync, and Drive folder
 * sync are visible. Android remains the benchmark and is unaffected: these
 * flags are only read by iOS surfaces. Do not reuse them to gate Android
 * behavior.
 */
object IosFeatureGating {
    /**
     * Both Google buttons in the account screen. Apple remains the only way
     * to *create* an iOS account. [SHOW_DRIVE_FOLDER_SYNC] additionally keeps
     * the Drive-linking action visible on an existing account: the folder
     * protocol authenticates with that grant, so hiding it would leave the
     * feature unreachable.
     */
    const val SHOW_GOOGLE_SIGN_IN = false

    /**
     * Library cloud sync. iOS ships this on the pure-CloudKit backend (Pro,
     * iCloud identity, no Google login), so the row is visible. The Drive/
     * Firestore library path stays dormant behind the native `useCloudKit
     * LibrarySync` flag; both backends share the same UI + shared merge.
     */
    const val SHOW_CLOUD_SYNC = true

    /**
     * When true, enabling library sync additionally requires a linked Google
     * account with Drive permission (Android's benchmark). iOS is false: the
     * CloudKit backend authenticates with iCloud, so only Pro gates it.
     */
    const val REQUIRES_GOOGLE_DRIVE_FOR_SYNC = false

    /**
     * Folder backup/mirror (the Drive cloud-folder protocol).
     *
     * Folder sync has no CloudKit equivalent: the protocol is Drive content
     * objects plus a Firestore manifest head, so it stays on its own gateway.
     * The row and the executor are visible, but every folder action calls
     * [CloudSyncSetupIntent] first, so an Apple-only account is asked to link
     * Google (Android: "Link Google to enable cloud sync") instead of landing
     * in an executor that cannot authenticate. Keep
     * [REQUIRES_GOOGLE_DRIVE_FOR_SYNC] false: that flag gates *library* sync,
     * which is CloudKit-only here and must not start demanding Google.
     */
    const val SHOW_DRIVE_FOLDER_SYNC = true

    /**
     * Destructive "clear cloud + local data" row. Its current implementation
     * deletes Drive + Firestore content, which is not the CloudKit silo, so it
     * stays hidden until a CloudKit zone reset exists.
     */
    const val SHOW_CLOUD_DATA_CLEAR = false

    /** USD wallet top-up cards and wallet-balance upsell. Pro purchase remains. */
    const val SHOW_WALLET_TOPUP = true

    /** Cloud TTS (Fish via worker + BYOK). Local/device TTS remains. */
    const val SHOW_CLOUD_TTS = true
}
