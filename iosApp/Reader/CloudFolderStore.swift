import Foundation
import ReaderShared

/// File-backed cloud-folder sync store (iOS equivalent of Android's
/// `CloudFolderSyncRepository` + Room tables).
///
/// Android is the absolute benchmark and is NOT changed. Table semantics mirror
/// `CloudFolderSyncPersistence` / `CloudFolderPrivateDatabase`: manifests
/// (roots+nodes+tombstones), bindings, content outbox (PENDING/RUNNING/
/// QUARANTINED + attempts + nextAttemptAt), conflicts, pending
/// materializations, progress, and local inventory. Manifests, bindings, and
/// conflict records always go through the shared codecs so bytes stay
/// identical across platforms; outbox/progress/inventory rows are
/// device-local only and use Swift Codables.
///
/// Crash safety mirrors `IosLibrarySnapshotFileStore`: every write is atomic
/// (temp + `replaceItemAt`), and `resetRunningOutbox` runs on every executor
/// start so a kill mid-pass never strands RUNNING rows.
final class CloudFolderStore {
    struct OutboxRow: Codable {
        var operationId: String
        var rootId: String
        var nodeId: String
        var kind: String
        var direction: String
        var relativePath: String
        var previousRelativePath: String?
        var contentHash: String?
        var sizeBytes: Int64
        var revision: Int64
        var sourceNodeId: String?
        var sourcePath: String?
        var state: String
        var attempts: Int
        var nextAttemptAt: Double
        var lastError: String?
    }

    struct ProgressRow: Codable {
        var rootId: String
        var phase: String
        var completedFiles: Int
        var totalFiles: Int
        var completedBytes: Int64
        var totalBytes: Int64
        var updatedAt: Double
        var errorStatus: String?
    }

    struct InventoryRow: Codable {
        var rootId: String
        var state: String
        var fileCount: Int
        var totalBytes: Int64
        var sizeComplete: Bool
        var scannedAt: Double
        var updatedAt: Double
        var errorStatus: String?
    }

    private let directory: URL
    private let fileManager = FileManager.default
    private let queue = DispatchQueue(label: "com.aryan.reader.cloudfolder.store")

    init?(accountId: String) {
        let digest = CloudFolderObjectNaming.segment(accountId)
        guard let appSupport = fileManager.urls(for: .applicationSupportDirectory, in: .userDomainMask).first else {
            return nil
        }
        directory = appSupport
            .appendingPathComponent("CloudFolderSync", isDirectory: true)
            .appendingPathComponent(digest, isDirectory: true)
        try? fileManager.createDirectory(at: directory, withIntermediateDirectories: true)
        try? fileManager.createDirectory(at: directory.appendingPathComponent("manifests", isDirectory: true), withIntermediateDirectories: true)
    }

    // MARK: - low level

    private func readDictionary(_ name: String) -> [String: String] {
        queue.sync { readDictionaryUnlocked(name) }
    }

    /// Caller must already hold `queue`.
    private func readDictionaryUnlocked(_ name: String) -> [String: String] {
        let url = directory.appendingPathComponent(name)
        guard let data = try? Data(contentsOf: url),
              let dict = try? JSONDecoder().decode([String: String].self, from: data) else { return [:] }
        return dict
    }

    /// Caller must already hold `queue`.
    private func writeDictionaryUnlocked(_ name: String, _ dict: [String: String]) {
        let url = directory.appendingPathComponent(name)
        guard let data = try? JSONEncoder().encode(dict) else { return }
        writeAtomically(data, to: url)
    }

    private func writeDictionary(_ name: String, _ dict: [String: String]) {
        queue.sync { writeDictionaryUnlocked(name, dict) }
    }

    /// Atomic read-modify-write of one dictionary file.
    ///
    /// Callers reach the store from two lanes: the serial executor queue and
    /// the main actor (UI handlers persisting a binding or selection while a
    /// pass is running). A read outside the lock followed by a locked write
    /// can drop the other lane's entry, so every dictionary mutation goes
    /// through here and the read/modify/write happens under one acquisition.
    private func mutateDictionary(_ name: String, _ mutate: (inout [String: String]) -> Void) {
        queue.sync {
            var dict = readDictionaryUnlocked(name)
            mutate(&dict)
            writeDictionaryUnlocked(name, dict)
        }
    }

    private func writeAtomically(_ data: Data, to url: URL) {
        let temp = url.deletingLastPathComponent()
            .appendingPathComponent(".reader-\(UUID().uuidString).tmp")
        do {
            try data.write(to: temp, options: .atomic)
            if fileManager.fileExists(atPath: url.path) {
                _ = try fileManager.replaceItemAt(url, withItemAt: temp)
            } else {
                try fileManager.moveItem(at: temp, to: url)
            }
        } catch {
            try? fileManager.removeItem(at: temp)
        }
    }

    private func manifestURL(_ rootId: String) -> URL {
        directory.appendingPathComponent("manifests", isDirectory: true)
            .appendingPathComponent("\(CloudFolderObjectNaming.segment(rootId)).json")
    }

    // MARK: - manifests (roots + nodes + tombstones)

    func getManifest(rootId: String) -> CloudFolderManifest? {
        let url = manifestURL(rootId)
        guard let data = try? Data(contentsOf: url),
              let json = String(data: data, encoding: .utf8) else { return nil }
        return CloudFolderSyncCodecKt.decodeCloudFolderManifestOrNull(rawJson: json)
    }

    func saveManifest(_ manifest: CloudFolderManifest) {
        let json = CloudFolderSyncCodecKt.encodeCloudFolderManifest(manifest: manifest)
        guard let data = json.data(using: .utf8) else { return }
        let url = manifestURL(manifest.rootId)
        queue.sync { writeAtomically(data, to: url) }
    }

    func getRoots() -> [CloudFolderRoot] {
        let dir = directory.appendingPathComponent("manifests", isDirectory: true)
        let files = (try? fileManager.contentsOfDirectory(at: dir, includingPropertiesForKeys: nil)) ?? []
        return files.compactMap { url in
            guard let data = try? Data(contentsOf: url),
                  let json = String(data: data, encoding: .utf8),
                  let manifest = CloudFolderSyncCodecKt.decodeCloudFolderManifestOrNull(rawJson: json) else { return nil }
            return manifest.root
        }.sorted { $0.name.lowercased() < $1.name.lowercased() || ($0.name.lowercased() == $1.name.lowercased() && $0.rootId < $1.rootId) }
    }

    func clearRootState(rootId: String) {
        try? fileManager.removeItem(at: manifestURL(rootId))
        removeBinding(rootId: rootId)
        clearTransferState(rootId: rootId)
    }

    // MARK: - bindings

    func getBinding(rootId: String) -> CloudFolderDeviceBinding? {
        guard let json = readDictionary("bindings.json")[rootId] else { return nil }
        return CloudFolderSyncCodecKt.decodeCloudFolderDeviceBindingOrNull(rawJson: json)
    }

    func getBindings() -> [String: CloudFolderDeviceBinding] {
        readDictionary("bindings.json").compactMapValues {
            CloudFolderSyncCodecKt.decodeCloudFolderDeviceBindingOrNull(rawJson: $0)
        }
    }

    func saveBinding(_ binding: CloudFolderDeviceBinding) {
        let encoded = CloudFolderSyncCodecKt.encodeCloudFolderDeviceBinding(binding: binding)
        mutateDictionary("bindings.json") { $0[binding.rootId] = encoded }
    }

    func removeBinding(rootId: String) {
        mutateDictionary("bindings.json") { $0.removeValue(forKey: rootId) }
    }

    func markBindingError(rootId: String, message: String) {
        guard let binding = getBinding(rootId: rootId) else { return }
        saveBinding(CloudFolderSyncSwiftBridgeKt.withCloudFolderBindingError(
            binding: binding,
            message: message
        ))
    }

    // MARK: - pending materializations

    func getPendingMaterialization(rootId: String) -> CloudFolderManifest? {
        guard let json = readDictionary("pending.json")[rootId] else { return nil }
        return CloudFolderSyncCodecKt.decodeCloudFolderManifestOrNull(rawJson: json)
    }

    func savePendingMaterialization(_ manifest: CloudFolderManifest) {
        let encoded = CloudFolderSyncCodecKt.encodeCloudFolderManifest(manifest: manifest)
        mutateDictionary("pending.json") { $0[manifest.rootId] = encoded }
    }

    func clearPendingMaterialization(rootId: String) {
        mutateDictionary("pending.json") { $0.removeValue(forKey: rootId) }
    }

    // MARK: - content outbox

    private func readOutbox() -> [String: OutboxRow] {
        let url = directory.appendingPathComponent("outbox.json")
        guard let data = try? Data(contentsOf: url),
              let rows = try? JSONDecoder().decode([String: OutboxRow].self, from: data) else { return [:] }
        return rows
    }

    /// Caller must already hold `queue`.
    private func writeOutboxUnlocked(_ rows: [String: OutboxRow]) {
        let url = directory.appendingPathComponent("outbox.json")
        guard let data = try? JSONEncoder().encode(rows) else { return }
        writeAtomically(data, to: url)
    }

    /// Atomic read-modify-write of the outbox file. Every outbox mutation goes through here so the
    /// read and the write happen under one lock acquisition. A read outside the lock followed by a
    /// locked write can drop another lane's row, and the old per-call pattern re-read and re-wrote
    /// the full file for each row a pass completed.
    private func mutateOutbox(_ mutate: (inout [String: OutboxRow]) -> Void) {
        queue.sync {
            var rows = readOutbox()
            mutate(&rows)
            writeOutboxUnlocked(rows)
        }
    }

    func enqueueOperation(
        rootId: String,
        accountId: String,
        operation: CloudFolderSyncOperation,
        sourcePath: String?,
        now: Date = Date()
    ) {
        let id = CloudFolderSyncSwiftBridgeKt.cloudFolderOutboxOperationId(
            operation: operation,
            accountId: accountId,
            rootId: rootId
        )
        mutateOutbox { rows in
            rows[id] = OutboxRow(
                operationId: id,
                rootId: rootId,
                nodeId: operation.nodeId,
                kind: CloudFolderSyncSwiftBridgeKt.cloudFolderOperationKindName(operation: operation),
                direction: CloudFolderSyncSwiftBridgeKt.cloudFolderOperationDirectionName(operation: operation),
                relativePath: operation.relativePath,
                previousRelativePath: operation.previousRelativePath,
                contentHash: operation.contentHash,
                sizeBytes: operation.sizeBytes,
                revision: operation.revision,
                sourceNodeId: operation.sourceNodeId,
                sourcePath: sourcePath,
                state: "PENDING",
                attempts: rows[id]?.attempts ?? 0,
                nextAttemptAt: now.timeIntervalSince1970,
                lastError: nil
            )
        }
    }

    /// Claim due rows (PENDING + nextAttemptAt elapsed), marking RUNNING.
    func claimDueOutbox(rootId: String, now: Date = Date(), limit: Int = 500) -> [OutboxRow] {
        var claimed: [OutboxRow] = []
        mutateOutbox { rows in
            let nowSeconds = now.timeIntervalSince1970
            for (id, row) in rows.sorted(by: { $0.key < $1.key }) {
                if claimed.count >= limit { break }
                guard row.rootId == rootId, row.state == "PENDING", row.nextAttemptAt <= nowSeconds else { continue }
                var updated = row
                updated.state = "RUNNING"
                updated.attempts += 1
                rows[id] = updated
                claimed.append(updated)
            }
        }
        return claimed
    }

    func completeOutbox(operationId: String) {
        mutateOutbox { $0.removeValue(forKey: operationId) }
    }

    func failOutbox(operationId: String, error: String, retryAt: Date) {
        mutateOutbox { rows in
            guard var row = rows[operationId] else { return }
            row.state = "PENDING"
            row.nextAttemptAt = retryAt.timeIntervalSince1970
            row.lastError = String(error.prefix(500))
            rows[operationId] = row
        }
    }

    func quarantineOutbox(operationId: String, error: String) {
        mutateOutbox { rows in
            guard var row = rows[operationId] else { return }
            row.state = "QUARANTINED"
            row.nextAttemptAt = .greatestFiniteMagnitude
            row.lastError = String(error.prefix(500))
            rows[operationId] = row
        }
    }

    /// Every executor run starts by re-queueing interrupted rows, mirroring
    /// Android's `resetRunningOutbox` per run.
    func resetRunningOutbox() {
        mutateOutbox { rows in
            for (id, row) in rows where row.state == "RUNNING" {
                var updated = row
                updated.state = "PENDING"
                rows[id] = updated
            }
        }
    }

    // MARK: - conflicts

    func getConflictRecords(rootId: String) -> [CloudFolderConflictRecord] {
        readDictionary("conflicts.json").compactMap { key, json -> CloudFolderConflictRecord? in
            guard key.hasPrefix("\(rootId)/") else { return nil }
            return CloudFolderSyncCodecKt.decodeCloudFolderConflictRecordOrNull(rawJson: json)
        }
    }

    func getAllConflictRecords() -> [CloudFolderConflictRecord] {
        readDictionary("conflicts.json").values.compactMap {
            CloudFolderSyncCodecKt.decodeCloudFolderConflictRecordOrNull(rawJson: $0)
        }
    }

    func saveConflictRecords(rootId: String, records: [CloudFolderConflictRecord]) {
        let prefix = "\(rootId)/"
        let encoded = records.map {
            ($0.conflictId, CloudFolderSyncCodecKt.encodeCloudFolderConflictRecord(record: $0))
        }
        mutateDictionary("conflicts.json") { dict in
            dict = dict.filter { !$0.key.hasPrefix(prefix) }
            for (conflictId, json) in encoded {
                dict[prefix + conflictId] = json
            }
        }
    }

    func clearConflicts(rootId: String) {
        let prefix = "\(rootId)/"
        mutateDictionary("conflicts.json") { dict in
            dict = dict.filter { !$0.key.hasPrefix(prefix) }
        }
    }

    // MARK: - progress

    func getProgress(rootId: String) -> CloudFolderSyncProgress? {
        guard let data = readDictionary("progress.json")[rootId]?.data(using: .utf8),
              let row = try? JSONDecoder().decode(ProgressRow.self, from: data) else { return nil }
        return CloudFolderSyncSwiftBridgeKt.makeCloudFolderSyncProgress(
            rootId: row.rootId,
            phaseRaw: row.phase,
            completedFiles: Int32(row.completedFiles),
            totalFiles: Int32(row.totalFiles),
            completedBytes: row.completedBytes,
            totalBytes: row.totalBytes,
            updatedAtMillis: Int64(row.updatedAt * 1000),
            errorStatus: row.errorStatus
        )
    }

    func getProgressForAccount() -> [String: CloudFolderSyncProgress] {
        var result: [String: CloudFolderSyncProgress] = [:]
        for rootId in readDictionary("progress.json").keys {
            if let progress = getProgress(rootId: rootId) { result[rootId] = progress }
        }
        return result
    }

    func saveProgress(_ progress: CloudFolderSyncProgress) {
        let row = ProgressRow(
            rootId: progress.rootId,
            phase: CloudFolderSyncSwiftBridgeKt.cloudFolderPhaseName(phase: progress.phase),
            completedFiles: Int(progress.completedFiles),
            totalFiles: Int(progress.totalFiles),
            completedBytes: progress.completedBytes,
            totalBytes: progress.totalBytes,
            updatedAt: Double(progress.updatedAt) / 1000,
            errorStatus: progress.errorStatus
        )
        guard let data = try? JSONEncoder().encode(row),
              let json = String(data: data, encoding: .utf8) else { return }
        mutateDictionary("progress.json") { $0[progress.rootId] = json }
    }

    func clearProgress(rootId: String) {
        mutateDictionary("progress.json") { $0.removeValue(forKey: rootId) }
    }

    // MARK: - inventory

    func getInventory(rootId: String) -> InventoryRow? {
        guard let data = readDictionary("inventory.json")[rootId]?.data(using: .utf8),
              let row = try? JSONDecoder().decode(InventoryRow.self, from: data) else { return nil }
        return row
    }

    func saveInventory(_ row: InventoryRow) {
        guard let data = try? JSONEncoder().encode(row),
              let json = String(data: data, encoding: .utf8) else { return }
        mutateDictionary("inventory.json") { $0[row.rootId] = json }
    }

    // MARK: - transfer state

    func clearTransferState(rootId: String) {
        mutateOutbox { $0 = $0.filter { $0.value.rootId != rootId } }
        clearConflicts(rootId: rootId)
        clearPendingMaterialization(rootId: rootId)
        clearProgress(rootId: rootId)
        mutateDictionary("inventory.json") { $0.removeValue(forKey: rootId) }
    }
}
