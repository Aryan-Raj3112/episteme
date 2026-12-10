package com.aryan.reader.shared

/**
 * iOS launch scope. Google sign-in and the destructive cloud-data clear stay
 * hidden; wallet top-ups, Cloud TTS, CloudKit library sync, and CloudKit
 * folder sync are visible. Android remains the benchmark and is unaffected:
 * these flags are only read by iOS surfaces. Do not reuse them to gate
 * Android behavior.
 */
object IosFeatureGating {
    /**
     * Both Google buttons in the account screen. Apple remains the only way
     * to create or enter an iOS account; folder sync moved off Drive, so
     * nothing on this platform consumes a Google identity any more.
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
     * Folder backup/mirror. The shared folder protocol is unchanged; only
     * the objects it reads and writes differ per platform (Drive on
     * Android, a dedicated CloudKit zone on iOS). Because iOS folders ride
     * the Apple identity that is already signed in, the setup gate is the
     * Pro entitlement plus the sync toggle, with no second identity to
     * link. The iCloud account itself is checked by the executor before its
     * first CloudKit call.
     */
    const val SHOW_FOLDER_SYNC = true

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
