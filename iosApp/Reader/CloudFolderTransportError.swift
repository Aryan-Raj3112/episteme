import Foundation

/// Failures the folder executor distinguishes, independent of the SDK that
/// raised them: the CloudKit store maps every CKError onto one of these.
enum CloudFolderTransportError: Error {
    /// Retry later (network, 429, 5xx, auth expiry). Outbox retry covers it.
    case transient(String)
    /// Do not retry this operation (bad request, forbidden, corrupt remote).
    case deterministic(String)
    /// The object is gone; callers re-read the remote state.
    case missing(String)
    /// The signed-in iCloud account went away (CloudKit only).
    case iCloudUnavailable
}

/// Manifest-head failures. `.conflict` means another writer holds the lease or
/// the expected revision moved; the executor retries on the next pass, exactly
/// as Android does when a Firestore transaction aborts.
enum CloudFolderHeadError: Error {
    case unavailable
    case malformed
    case conflict
    case unsupported
}

extension CloudFolderHeadError {
    /// Whether the pass is worth retrying, matching Android's disposition:
    /// `cloudFolderFailureIsDeterministic` only terminates on permission and
    /// shape errors, so a lost transaction ("conflict"), a head caught mid
    /// publish ("malformed"), or a temporarily unreadable head ("unavailable")
    /// all get a WorkManager retry there. Only "unsupported" (a head that says
    /// this client cannot participate) is terminal.
    var isRetryable: Bool {
        switch self {
        case .conflict, .malformed, .unavailable:
            return true
        case .unsupported:
            return false
        }
    }
}
