package com.aryan.reader.shared

enum class ProEntitlementSource {
    LEGACY,
    GOOGLE_PLAY_LIFETIME,
    APP_STORE_LIFETIME,
}

data class StoreEntitlementSnapshot(
    val activeProSources: Set<ProEntitlementSource> = emptySet(),
    val legacyIsPro: Boolean = false,
    val credits: Int = 0,
) {
    val isPro: Boolean
        get() = legacyIsPro || activeProSources.isNotEmpty()

    val safeCredits: Int
        get() = credits.coerceAtLeast(0)
}

/** Value a store source carries in `users/{uid}.proEntitlements` while active. */
const val PRO_ENTITLEMENT_ACTIVE = "active"

/**
 * Resolves the independent Pro sources stored on the user document.
 *
 * Android's `StoreEntitlementSnapshot` and the verifier write each source
 * separately so revoking one store can never erase another. Every client and
 * the worker must read the same union; reading only the legacy `isPro` flag
 * reports a Pro account as non-Pro and gates its free summaries/dictionary.
 */
fun proEntitlementSources(
    legacy: String? = null,
    googlePlayLifetime: String? = null,
    appStoreLifetime: String? = null,
): Set<ProEntitlementSource> = buildSet {
    if (legacy == PRO_ENTITLEMENT_ACTIVE) add(ProEntitlementSource.LEGACY)
    if (googlePlayLifetime == PRO_ENTITLEMENT_ACTIVE) add(ProEntitlementSource.GOOGLE_PLAY_LIFETIME)
    if (appStoreLifetime == PRO_ENTITLEMENT_ACTIVE) add(ProEntitlementSource.APP_STORE_LIFETIME)
}

/**
 * Effective Pro entitlement: the legacy `isPro` flag or any active store
 * source. Shared by Android, iOS, desktop and mirrored by the AI worker so all
 * four agree on who is a Pro user.
 */
fun isProEntitlementActive(
    isProFlag: Boolean,
    legacy: String? = null,
    googlePlayLifetime: String? = null,
    appStoreLifetime: String? = null,
): Boolean = StoreEntitlementSnapshot(
    activeProSources = proEntitlementSources(legacy, googlePlayLifetime, appStoreLifetime),
    legacyIsPro = isProFlag,
).isPro

enum class IosPurchaseAvailability {
    SIGN_IN_REQUIRED,
    PRO_ALREADY_ACTIVE,
    AVAILABLE,
}

/** Purchases belong to the canonical Episteme account, not its login provider. */
fun iosPurchaseAvailability(
    isSignedIn: Boolean,
    isPro: Boolean,
    purchasingPro: Boolean,
): IosPurchaseAvailability = when {
    !isSignedIn -> IosPurchaseAvailability.SIGN_IN_REQUIRED
    purchasingPro && isPro -> IosPurchaseAvailability.PRO_ALREADY_ACTIVE
    else -> IosPurchaseAvailability.AVAILABLE
}

