import CloudKit
import Foundation
import OSLog
import ReaderShared

struct CloudFolderObject {
    var fileId: String
    var name: String
    var modifiedTimeMillis: Int64
    var sizeBytes: Int64?
    var properties: [String: String]
}

struct CloudFolderHead {
    var revision: Int64
    var objectIdId: String
    var manifestHash: String
    var state: String
}

struct CloudFolderLease {
    var rootId: String
    var revision: Int64
    var expectedRevision: Int64?
    var leaseToken: String
    var deviceId: String
    var previousRevision: Int64?
    var previousObjectIdId: String?
    var previousHash: String?
}

/// CloudKit data plane for cloud-folder sync.
///
/// Folders are iOS-only (there is no Drive link on this platform), so the
/// protocol's storage moves into the same private database the library sync
/// already uses. The shared half — manifest codec, planner, conflict policy,
/// GC plan — is untouched; only the object store changes:
///
/// - a content object is a `FolderContent` record whose `contentAsset` holds
///   the bytes, named by the shared `contentName`, so an upload of identical
///   bytes is idempotent and a retry cannot fork the tree;
/// - a manifest revision is a `FolderManifest` record with a `payload` asset,
///   also named by the protocol, so manifests stay immutable like the Drive
///   objects the protocol was written for;
/// - the manifest head is a `FolderHead` record, and CloudKit's change tag
///   supplies the compare-and-swap that Firestore transactions supplied on
///   Android: fetch, validate, then save with `.ifServerRecordUnchanged`.
///
/// Every write therefore either lands against the exact record version it was
/// planned from or fails with `.serverRecordChanged`, which callers surface as
/// a conflict and retry.
final class CloudFolderCloudKitStore {

    /// Zone reserved for folder traffic. Asset GC walks this zone, so folder
    /// objects must never share a zone with book records.
    static let zoneName = "CloudFolderZone"

    static let recordManifest = "FolderManifest"
    static let recordContent = "FolderContent"
    static let recordHead = "FolderHead"

    /// Matches Android's 10 minute writer lease.
    private static let leaseDuration: TimeInterval = 10 * 60

    private let container: CKContainer
    private let database: CKDatabase
    private let logger = Logger(subsystem: "com.aryan.reader", category: "CloudFolderSync")
    private var zoneReady = false

    init(container: CKContainer = .default()) {
        self.container = container
        self.database = container.privateCloudDatabase
    }

    var zoneID: CKRecordZone.ID {
        CKRecordZone.ID(zoneName: Self.zoneName, ownerName: CKCurrentUserDefaultName)
    }

    // MARK: - session

    /// The executor re-checks this before every pass, like the Android worker's
    /// `ensureAccountStillActive`: a signed-out iCloud account is durable, not
    /// a retryable network blip.
    func requireAccount() async throws {
        let status: CKAccountStatus
        do {
            status = try await container.accountStatus()
        } catch {
            throw mapError(error, context: "account")
        }
        guard status == .available else {
            logger.error("cloud_folder_sync.account_unavailable status=\(String(describing: status), privacy: .public)")
            throw CloudFolderTransportError.iCloudUnavailable
        }
    }

    func ensureZone() async throws {
        guard !zoneReady else { return }
        let existing: [CKRecordZone]
        do {
            existing = try await database.allRecordZones()
        } catch {
            throw mapError(error, context: "zones")
        }
        if !existing.contains(where: { $0.zoneID.zoneName == Self.zoneName }) {
            do {
                _ = try await database.save(CKRecordZone(zoneName: Self.zoneName))
            } catch let error as CKError where error.code == .serverRecordChanged {
                // Another device created the zone between the listing and this
                // save: the zone exists, which is all this call promises.
            } catch {
                throw mapError(error, context: "zone")
            }
        }
        zoneReady = true
        // Best-effort like the library zone subscription: a device that cannot
        // register (no push capability, simulator) still syncs on foreground
        // resume and BG refresh, so a failure here must not fail the pass.
        await ensureSubscription()
    }

    /// Silence-push wake for folder records. CloudKit replaces the Firestore
    /// snapshot listener Android attaches while foregrounded: a record change
    /// in this zone wakes the app, which then runs the same coalesced pass.
    private func ensureSubscription() async {
        let subscriptionID = "folder-zone-changes"
        do {
            if try await database.allSubscriptions().contains(where: { $0.subscriptionID == subscriptionID }) {
                return
            }
            let subscription = CKRecordZoneSubscription(zoneID: zoneID, subscriptionID: subscriptionID)
            let info = CKSubscription.NotificationInfo()
            info.shouldSendContentAvailable = true
            subscription.notificationInfo = info
            _ = try await database.save(subscription)
            logger.info("cloud_folder.subscription_created id=\(subscriptionID, privacy: .public)")
        } catch {
            logger.error("cloud_folder.subscription_failed error=\(error.localizedDescription, privacy: .public)")
        }
    }

    func resetSession() {
        zoneReady = false
    }

    // MARK: - objects

    /// Manifest object for every known root, newest revision per root.
    func listManifestRefs() async throws -> [String: CloudFolderObject] {
        var best: [String: CloudFolderObject] = [:]
        for record in try await allRecords(ofType: Self.recordManifest) {
            guard let object = object(from: record) else { continue }
            let rootId = object.properties[CloudFolderObjectNaming.keyRootID] ?? ""
            guard !rootId.isEmpty else { continue }
            let revision = Int64(object.properties[CloudFolderObjectNaming.keyRevision] ?? "") ?? 0
            if let existing = best[rootId],
               (Int64(existing.properties[CloudFolderObjectNaming.keyRevision] ?? "") ?? 0) >= revision {
                continue
            }
            best[rootId] = object
        }
        return best
    }

    /// Every manifest object for one root (the reader picks the candidate that
    /// the head points at and verifies its hash).
    func findManifestObjects(rootId: String) async throws -> [CloudFolderObject] {
        // Full scan + property filter: revision counts per root are small, and
        // this needs no queryable field in the CloudKit schema.
        try await allRecords(ofType: Self.recordManifest).compactMap { object(from: $0) }
            .filter { $0.properties[CloudFolderObjectNaming.keyRootID] == rootId }
    }

    /// Content objects with exactly this protocol name. The name carries the
    /// content hash, so a hit means these bytes are already stored.
    func findContentObjects(name: String) async throws -> [CloudFolderObject] {
        guard let record = try await fetchRecord(named: name) else { return [] }
        return object(from: record).map { [$0] } ?? []
    }

    /// Every folder object, for the shared GC planner. CloudKit has no trash,
    /// so there is no query to honour: the planner filters by the protocol
    /// properties it needs.
    func listFolderObjects() async throws -> [CloudFolderObject] {
        var objects = try await allRecords(ofType: Self.recordManifest).compactMap { object(from: $0) }
        objects += try await allRecords(ofType: Self.recordContent).compactMap { object(from: $0) }
        return objects
    }

    /// Copies the asset to `destination`; the caller verifies hash and size.
    /// `CKAsset.fileURL` is temporary, so the copy happens inside the fetch.
    func downloadToFile(fileId: String, destination: URL) async throws {
        guard let record = try await fetchRecord(named: fileId) else {
            throw CloudFolderTransportError.missing("no record \(fileId)")
        }
        guard let asset = record[Self.assetKey(for: record.recordType)] as? CKAsset,
              let source = asset.fileURL, FileManager.default.fileExists(atPath: source.path) else {
            throw CloudFolderTransportError.missing("no asset \(fileId)")
        }
        let fileManager = FileManager.default
        try? fileManager.removeItem(at: destination)
        do {
            try fileManager.copyItem(at: source, to: destination)
        } catch {
            throw CloudFolderTransportError.transient("download stage: \(error.localizedDescription)")
        }
    }

    /// Stores a manifest revision. Returns the record name as the object id.
    func uploadManifest(name: String, data: Data, metadata: [String: String]) async throws -> String {
        let temp = FileManager.default.temporaryDirectory
            .appendingPathComponent("cf-manifest-\(UUID().uuidString).json")
        defer { try? FileManager.default.removeItem(at: temp) }
        do {
            try data.write(to: temp, options: .atomic)
        } catch {
            throw CloudFolderTransportError.transient("manifest stage: \(error.localizedDescription)")
        }
        let record = makeRecord(type: Self.recordManifest, name: name, metadata: metadata)
        record["payload"] = CKAsset(fileURL: temp)
        try await saveNewRecord(record)
        return name
    }

    /// Stores file bytes. Returns the record name as the object id.
    func uploadContentFromFile(
        name: String, fileURL: URL, mimeType: String?, metadata: [String: String]
    ) async throws -> String {
        let record = makeRecord(type: Self.recordContent, name: name, metadata: metadata)
        record["contentAsset"] = CKAsset(fileURL: fileURL)
        if let mimeType, !mimeType.isEmpty { record["mimeType"] = mimeType as CKRecordValue }
        record["sizeBytes"] = (metadata[CloudFolderObjectNaming.keyContentSize]).flatMap(Int64.init) ?? 0
        try await saveNewRecord(record)
        return name
    }

    /// Delete after re-checking name + properties, mirroring Android's
    /// `deleteCloudFolderObject` gateway guard. Missing counts as success.
    func deleteObjectVerified(expected: CloudFolderObject) async throws {
        guard let record = try await fetchRecord(named: expected.fileId) else { return }
        guard let current = object(from: record),
              current.name == expected.name,
              current.properties == expected.properties else { return }
        do {
            _ = try await database.deleteRecord(withID: record.recordID)
        } catch let error as CKError where error.code == .unknownItem {
            return
        } catch {
            throw mapError(error, context: "delete")
        }
    }

    // MARK: - heads (CAS)



    /// Committed head, or nil when the root has never been published.
    func getHead(uid: String, rootId: String) async throws -> CloudFolderHead? {
        guard let record = try await fetchRecord(named: headRecordName(rootId)) else { return nil }
        if record["state"] as? String == "COMMITTING", record["revision"] == nil {
            throw CloudFolderHeadError.malformed
        }
        guard let revision = record["revision"] as? Int64, revision >= 0,
              let objectId = record["manifestObjectId"] as? String, !objectId.isEmpty,
              let hash = record["manifestHash"] as? String,
              CloudFolderObjectNaming.isSHA256(hash) else {
            throw CloudFolderHeadError.malformed
        }
        return CloudFolderHead(
            revision: revision, objectIdId: objectId, manifestHash: hash,
            state: record["state"] as? String ?? "COMMITTED"
        )
    }

    /// Create-if-absent so two racers cannot fork the head. Returns false when
    /// a head already exists.
    func bootstrapHead(
        uid: String, rootId: String, objectIdId: String, revision: Int64, hash: String
    ) async throws -> Bool {
        if try await fetchRecord(named: headRecordName(rootId)) != nil { return false }
        let record = makeHeadRecord(rootId: rootId)
        record["state"] = "COMMITTED" as CKRecordValue
        record["revision"] = revision as CKRecordValue
        record["manifestObjectId"] = objectIdId as CKRecordValue
        record["manifestHash"] = hash as CKRecordValue
        record["writerDeviceId"] = "" as CKRecordValue
        record["updatedAt"] = Date() as CKRecordValue
        do {
            try await createIfAbsent(record)
            return true
        } catch CloudFolderHeadError.conflict {
            return false
        }
    }

    /// Reserve the next revision. Throws `.conflict` when another device holds
    /// a live lease or the expected revision no longer matches; `.unsupported`
    /// when the head shape cannot be reserved.
    func reserve(
        uid: String, rootId: String, expectedRevision: Int64?, revision: Int64, deviceId: String
    ) async throws -> CloudFolderLease {
        guard revision > (expectedRevision ?? -1) else { throw CloudFolderHeadError.unsupported }
        let name = headRecordName(rootId)
        guard var record = try await fetchRecord(named: name) else {
            // No head yet: the first publisher creates it with the reservation
            // already applied, so a concurrent first writer loses cleanly.
            let fresh = makeHeadRecord(rootId: rootId)
            fresh["state"] = "COMMITTING" as CKRecordValue
            fresh["leaseToken"] = UUID().uuidString as CKRecordValue
            fresh["leaseRevision"] = revision as CKRecordValue
            fresh["writerDeviceId"] = deviceId as CKRecordValue
            fresh["leaseExpiresAt"] = Date().addingTimeInterval(Self.leaseDuration) as CKRecordValue
            fresh["updatedAt"] = Date() as CKRecordValue
            do {
                try await createIfAbsent(fresh)
            } catch CloudFolderHeadError.conflict {
                throw CloudFolderHeadError.conflict
            }
            return CloudFolderLease(
                rootId: rootId, revision: revision, expectedRevision: expectedRevision,
                leaseToken: fresh["leaseToken"] as? String ?? "", deviceId: deviceId,
                previousRevision: nil, previousObjectIdId: nil, previousHash: nil
            )
        }
        let currentRevision = record["revision"] as? Int64
        if let expected = expectedRevision {
            guard currentRevision == expected else { throw CloudFolderHeadError.conflict }
        } else if currentRevision != nil {
            throw CloudFolderHeadError.conflict
        }
        // A live COMMITTING lease owned by another device blocks us; our own
        // abandoned lease is taken over.
        if record["state"] as? String == "COMMITTING",
           let expires = record["leaseExpiresAt"] as? Date, expires > Date(),
           (record["writerDeviceId"] as? String ?? "") != deviceId {
            throw CloudFolderHeadError.conflict
        }
        let token = UUID().uuidString
        record["state"] = "COMMITTING" as CKRecordValue
        record["leaseToken"] = token as CKRecordValue
        record["leaseRevision"] = revision as CKRecordValue
        record["writerDeviceId"] = deviceId as CKRecordValue
        record["leaseExpiresAt"] = Date().addingTimeInterval(Self.leaseDuration) as CKRecordValue
        record["updatedAt"] = Date() as CKRecordValue
        try await saveConditionally(record, context: "reserve")
        return CloudFolderLease(
            rootId: rootId, revision: revision, expectedRevision: expectedRevision,
            leaseToken: token, deviceId: deviceId,
            previousRevision: currentRevision,
            previousObjectIdId: record["manifestObjectId"] as? String,
            previousHash: record["manifestHash"] as? String
        )
    }

    func commit(uid: String, lease: CloudFolderLease, objectIdId: String, hash: String) async throws {
        let name = headRecordName(lease.rootId)
        guard let record = try await fetchRecord(named: name) else { throw CloudFolderHeadError.conflict }
        guard record["state"] as? String == "COMMITTING",
              record["leaseToken"] as? String == lease.leaseToken,
              record["leaseRevision"] as? Int64 == lease.revision else {
            throw CloudFolderHeadError.conflict
        }
        record["state"] = "COMMITTED" as CKRecordValue
        record["revision"] = lease.revision as CKRecordValue
        record["manifestObjectId"] = objectIdId as CKRecordValue
        record["manifestHash"] = hash as CKRecordValue
        record["writerDeviceId"] = lease.deviceId as CKRecordValue
        record["updatedAt"] = Date() as CKRecordValue
        record["leaseExpiresAt"] = nil
        try await saveConditionally(record, context: "commit")
    }

    /// Restore the previous head (or delete when there was none) after a failed
    /// publish, mirroring Android's `releaseCloudFolderManifest`.
    func release(uid: String, lease: CloudFolderLease) async {
        let name = headRecordName(lease.rootId)
        guard let record = (try? await fetchRecord(named: name)) ?? nil else { return }
        guard record["leaseToken"] as? String == lease.leaseToken else { return }
        if let prevRev = lease.previousRevision,
           let prevId = lease.previousObjectIdId,
           let prevHash = lease.previousHash {
            record["state"] = "COMMITTED" as CKRecordValue
            record["revision"] = prevRev as CKRecordValue
            record["manifestObjectId"] = prevId as CKRecordValue
            record["manifestHash"] = prevHash as CKRecordValue
            record["updatedAt"] = Date() as CKRecordValue
            record["leaseExpiresAt"] = nil
            _ = try? await saveConditionally(record, context: "release")
        } else {
            _ = try? await database.deleteRecord(withID: record.recordID)
        }
    }

    func deleteHead(uid: String, rootId: String) async {
        _ = try? await database.deleteRecord(withID: headRecordID(rootId))
    }

    // MARK: - record plumbing

    private func makeRecord(type: String, name: String, metadata: [String: String]) -> CKRecord {
        let record = CKRecord(recordType: type, recordID: CKRecord.ID(recordName: name, zoneID: zoneID))
        let properties = (try? JSONSerialization.data(withJSONObject: metadata)) ?? Data()
        record["properties"] = String(data: properties, encoding: .utf8) as CKRecordValue?
        return record
    }

    private func makeHeadRecord(rootId: String) -> CKRecord {
        CKRecord(recordType: Self.recordHead, recordID: headRecordID(rootId))
    }

    private func headRecordID(_ rootId: String) -> CKRecord.ID {
        CKRecord.ID(recordName: headRecordName(rootId), zoneID: zoneID)
    }

    private func headRecordName(_ rootId: String) -> String {
        "cloud-folder-v1-head-\(CloudFolderObjectNaming.segment(rootId))"
    }

    private static func assetKey(for recordType: String) -> String {
        recordType == recordManifest ? "payload" : "contentAsset"
    }

    private func object(from record: CKRecord) -> CloudFolderObject? {
        var properties: [String: String] = [:]
        if let json = record["properties"] as? String,
           let data = json.data(using: .utf8),
           let decoded = (try? JSONSerialization.jsonObject(with: data)) as? [String: String] {
            properties = decoded
        }
        let modified = (record.modificationDate ?? record.creationDate ?? Date()).timeIntervalSince1970
        return CloudFolderObject(
            fileId: record.recordID.recordName,
            name: record.recordID.recordName,
            modifiedTimeMillis: Int64(modified * 1000),
            sizeBytes: record["sizeBytes"] as? Int64,
            properties: properties
        )
    }

    private func fetchRecord(named name: String) async throws -> CKRecord? {
        do {
            return try await database.record(for: CKRecord.ID(recordName: name, zoneID: zoneID))
        } catch let error as CKError where error.code == .unknownItem {
            return nil
        } catch {
            throw mapError(error, context: "fetch")
        }
    }

    /// Saves a brand-new record. An existing record is not an error: object
    /// names encode their own content identity, so the stored bytes are these
    /// bytes by construction, which is what makes an upload retry idempotent.
    private func saveNewRecord(_ record: CKRecord) async throws {
        do {
            _ = try await database.save(record)
        } catch let error as CKError where error.code == .serverRecordChanged {
            return
        } catch {
            throw mapError(error, context: "save")
        }
    }

    /// Creates a record only if it does not exist, using the server's change
    /// tag as the compare-and-swap: two writers cannot both bootstrap a head.
    private func createIfAbsent(_ record: CKRecord) async throws {
        do {
            let result = try await database.modifyRecords(
                saving: [record], deleting: [], savePolicy: .ifServerRecordUnchanged, atomically: false
            )
            if case .failure(let error) = result.saveResults[record.recordID] {
                throw mapError(error, context: "create")
            }
        } catch {
            throw mapError(error, context: "create")
        }
    }

    /// Compare-and-swap save: succeeds only against the record version that was
    /// read. A concurrent writer surfaces as `.conflict`.
    @discardableResult
    private func saveConditionally(_ record: CKRecord, context: String) async throws -> CKRecord {
        do {
            let result = try await database.modifyRecords(
                saving: [record], deleting: [], savePolicy: .ifServerRecordUnchanged, atomically: false
            )
            switch result.saveResults[record.recordID] {
            case .success(let saved):
                return saved
            case .failure(let error):
                throw mapError(error, context: context)
            case nil:
                throw CloudFolderTransportError.transient("\(context): missing save result")
            }
        } catch {
            throw mapError(error, context: context)
        }
    }

    /// Every record of one type in the folder zone, paged until the cursor runs
    /// out. Types are queried by name prefix or full scan rather than by custom
    /// fields, so the CloudKit schema needs no queryable indexes.
    private func allRecords(ofType type: String) async throws -> [CKRecord] {
        try await queryRecords(
            CKQuery(recordType: type, predicate: NSPredicate(value: true)),
            context: "list \(type)"
        )
    }


    private func queryRecords(_ query: CKQuery, context: String) async throws -> [CKRecord] {
        var records: [CKRecord] = []
        var cursor: CKQueryOperation.Cursor?
        do {
            repeat {
                let page: (matchResults: [(CKRecord.ID, Result<CKRecord, Error>)], queryCursor: CKQueryOperation.Cursor?)
                if let cursor {
                    page = try await database.records(continuingMatchFrom: cursor, resultsLimit: 400)
                } else {
                    page = try await database.records(
                        matching: query, inZoneWith: zoneID, desiredKeys: nil, resultsLimit: 400
                    )
                }
                for (_, result) in page.matchResults {
                    if case .success(let record) = result { records.append(record) }
                }
                cursor = page.queryCursor
            } while cursor != nil
        } catch let error as CKError where error.code == .unknownItem {
            // A record type that no writer has created yet is an empty list,
            // not a failure: the first publish creates the schema.
            return records
        } catch {
            throw mapError(error, context: context)
        }
        return records
    }

    // MARK: - errors

    /// CloudKit failure classes the executor cares about: retryable, permanent,
    /// gone, and signed-out.
    private func mapError(_ error: Error, context: String) -> CloudFolderTransportError {
        guard let ck = error as? CKError else {
            if let transport = error as? CloudFolderTransportError { return transport }
            if let head = error as? CloudFolderHeadError {
                // Same disposition as the executor: a head race retries, only
                // an unsupported head is terminal.
                return head.isRetryable
                    ? .transient("\(context): head race")
                    : .deterministic("\(context): unsupported head")
            }
            return .transient("\(context): \(error.localizedDescription)")
        }
        let reason = "\(context) code=\(ck.code.rawValue) \(ck.localizedDescription)"
        logger.error("cloud_folder_sync.error \(reason, privacy: .public)")
        switch ck.code {
        case .notAuthenticated, .accountTemporarilyUnavailable:
            return .iCloudUnavailable
        case .serverRecordChanged:
            // Another writer won the compare-and-set; the outbox replays on the
            // next pass. (Create-if-absent call sites treat this as success
            // before reaching here.)
            return .transient("\(context): version conflict")
        case .unknownItem:
            return .missing("\(context): unknown record")
        case .networkUnavailable, .networkFailure, .serviceUnavailable, .requestRateLimited,
             .zoneBusy, .internalError, .operationCancelled, .partialFailure:
            return .transient(reason)
        case .quotaExceeded:
            return .deterministic("\(context): iCloud storage is full")
        case .limitExceeded, .assetFileNotFound, .assetFileModified, .assetNotAvailable:
            return .deterministic(reason)
        default:
            return .transient(reason)
        }
    }
}
