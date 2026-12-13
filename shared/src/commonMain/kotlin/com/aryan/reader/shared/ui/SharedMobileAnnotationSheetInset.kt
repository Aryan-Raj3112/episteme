package com.aryan.reader.shared.ui

/**
 * The inset the annotation editors' note field has to clear: the keyboard.
 *
 * A *contract*, not a layout value — the editors' sheets are the only surfaces that can hide their
 * own input behind the IME, so the fact that the keyboard is included is worth pinning somewhere a
 * plain test can reach. The Compose-side mapping of this to real insets lives in
 * `sharedMobileAnnotationSheetInsets` (mobileMain), because `WindowInsets` is a Compose type.
 *
 * Reported as #626: the note field stayed behind the keyboard, because the sheet was handed only
 * `navigationBars`. `ModalBottomSheet` runs in its own dialog window that Material3 creates with
 * `decorFitsSystemWindows = false`, so that window never resizes for the keyboard and the manifest's
 * `adjustResize` never reaches it — the IME has to be in the sheet's own content insets.
 */
enum class SharedMobileAnnotationSheetInset {
    /** Keeps the sheet's resting gap above the navigation bar, keyboard or not. */
    NAVIGATION_BARS,

    /**
     * The keyboard. Anything that omits this is what makes the note field render underneath it.
     */
    IME,
    ;

    companion object {
        /**
         * Every inset an annotation editor's sheet consumes. The IME is the one #626 is about, and
         * `NAVIGATION_BARS` is what the resting sheet has always padded with.
         */
        val all: Set<SharedMobileAnnotationSheetInset> =
            entries.toSet()
    }
}
