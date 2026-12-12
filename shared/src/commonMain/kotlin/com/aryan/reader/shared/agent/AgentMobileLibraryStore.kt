package com.aryan.reader.shared.agent

import com.aryan.reader.shared.LibraryMutationStore
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.SharedLibrarySnapshotJson
import com.aryan.reader.shared.currentTimestamp

/**
 * Binds the agent's [AgentSnapshotStore] to a phone's stores.
 *
 * The snapshot itself is a JSON string the host keeps (prefs on Android, a file on iOS), so
 * reads, dry runs, settings, and patches need nothing else. Shelves and tags live in their
 * own tables, so [save] mirrors the difference through [libraryMutations] — the same
 * controller the phone's own shelf and tag actions use — rather than rewriting the snapshot
 * and hoping the UI reloads.
 *
 * A host that has not written a snapshot yet is seeded from [initialSnapshot], which keeps
 * the first agent read from reporting an empty library.
 *
 * Reading defaults are the exception: the phone's reader keeps them in preferences, and a
 * snapshot field no reader reads is a setting that silently does nothing. When a save changes
 * them they are handed to [applyReaderDefaults] — the same function the settings screen calls
 * — so `settings.set reader.epub.fontSize` moves the same preference a person's tap moves.
 */
class AgentMobileLibraryStore(
    private val read: suspend () -> String?,
    private val write: suspend (String) -> Unit,
    private val libraryMutations: LibraryMutationStore,
    private val initialSnapshot: suspend () -> SharedLibrarySnapshot = { SharedLibrarySnapshot() },
    private val applyReaderDefaults: suspend (SharedLibrarySnapshot) -> Unit = {},
    /**
     * Whether [initialSnapshot] is the library rather than a starting point.
     *
     * A phone builds its snapshot from live tables that the app also writes — an import, a
     * delete, a sync — so the library is re-read on every load while the agent's own edits
     * stay on top of it. A host that seeds once from a fixed value leaves this off.
     */
    private val liveLibraries: Boolean = false,
    private val nowMillis: () -> Long = { currentTimestamp() },
) : AgentSnapshotStore {

    private var cached: SharedLibrarySnapshot? = null
    private val backups = ArrayDeque<Pair<AgentBackup, SharedLibrarySnapshot>>()
    private var nextBackupId = 0L

    override suspend fun load(): SharedLibrarySnapshot {
        if (!liveLibraries) cached?.let { return it }
        if (liveLibraries) return loadLive()
        // The host keeps the same JSON the desktop keeps in library.json, decoded by the
        // one codec both platforms migrate through.
        val stored = read()?.takeIf { it.isNotBlank() }?.let(SharedLibrarySnapshotJson::decodeOrEmpty)
        val snapshot = stored ?: initialSnapshot().also { seed ->
            cached = seed
            write(SharedLibrarySnapshotJson.encode(seed))
        }
        cached = snapshot
        return snapshot
    }

    override suspend fun save(snapshot: SharedLibrarySnapshot, reason: String) {
        val previous = load()
        nextBackupId += 1
        backups.addFirst(
            AgentBackup(id = "android-backup-$nextBackupId", reason = reason, savedAtMillis = nowMillis()) to previous,
        )
        while (backups.size > MaxBackups) backups.removeLast()
        mirrorShelvesAndTags(previous, snapshot)
        if (previous.readerDefaultSettings != snapshot.readerDefaultSettings) {
            applyReaderDefaults(snapshot)
        }
        write(SharedLibrarySnapshotJson.encode(snapshot))
        cached = snapshot
    }

    override suspend fun backups(limit: Int): List<AgentBackup> =
        backups.take(limit.coerceAtLeast(0)).map { it.first }

    override suspend fun restoreBackup(backupId: String?): SharedLibrarySnapshot {
        val chosen = backupId?.let { id -> backups.firstOrNull { it.first.id == id } }
            ?: backups.firstOrNull()
            ?: throw AgentFailure.notFound("backup", backupId ?: "any")
        return chosen.second
    }

    /** Drops the cache after the app changed the library itself, so the next read is fresh. */
    fun invalidate() {
        cached = null
    }

    /**
     * Shelves and tags are rows, not snapshot fields: an agent's shelf has to appear in the
     * phone's shelf list. Only differences are written, so an ordinary settings patch never
     * touches the database.
     */
    private suspend fun mirrorShelvesAndTags(previous: SharedLibrarySnapshot, next: SharedLibrarySnapshot) {
        val beforeShelves = previous.shelfRecords.filter { !it.isDeleted }.associateBy { it.id }
        val afterShelves = next.shelfRecords.filter { !it.isDeleted }.associateBy { it.id }

        afterShelves.forEach { (id, shelf) ->
            val old = beforeShelves[id]
            if (old == null) {
                libraryMutations.createShelf(shelf, nowMillis())
            } else if (old.name != shelf.name) {
                libraryMutations.renameShelf(id, shelf.name)
            }
        }
        beforeShelves.keys.filterNot { it in afterShelves }.forEach { id ->
            libraryMutations.deleteShelf(id)
        }

        val beforeRefs = previous.shelfRefs.groupBy({ it.shelfId }, { it.bookId })
        val afterRefs = next.shelfRefs.groupBy({ it.shelfId }, { it.bookId })
        afterRefs.forEach { (shelfId, bookIds) ->
            if (shelfId !in afterShelves) return@forEach
            val added = bookIds.toSet() - beforeRefs[shelfId].orEmpty().toSet()
            if (added.isNotEmpty()) libraryMutations.addBooksToShelf(shelfId, added)
        }
        beforeRefs.forEach { (shelfId, bookIds) ->
            if (shelfId !in afterShelves) return@forEach
            val removed = bookIds.toSet() - afterRefs[shelfId].orEmpty().toSet()
            if (removed.isNotEmpty()) libraryMutations.removeBooksFromShelf(shelfId, removed)
        }

        val beforeTags = previous.tags.associateBy { it.id }
        val afterTags = next.tags.associateBy { it.id }
        afterTags.forEach { (id, tag) ->
            if (id !in beforeTags) libraryMutations.createTag(tag, nowMillis())
        }
        beforeTags.keys.filterNot { it in afterTags }.forEach { id ->
            libraryMutations.deleteTag(id)
        }
    }

    /**
     * The library as it is now, with the agent's own additions applied.
     *
     * Rows are the truth: books, shelves, and tags come from the app's tables. What a stored
     * snapshot adds is the part the tables cannot hold — a book an agent added by id, a
     * tombstone for one it deleted — so those are folded back in rather than letting an old
     * copy of the library stand in for a current one.
     */
    private suspend fun loadLive(): SharedLibrarySnapshot {
        val current = initialSnapshot()
        val ledger = read()?.takeIf { it.isNotBlank() }?.let(SharedLibrarySnapshotJson::decodeOrEmpty)
            ?: return current.also { seed ->
                cached = seed
                write(SharedLibrarySnapshotJson.encode(seed))
            }
        val knownBooks = current.books.mapTo(HashSet()) { it.id }
        val knownShelves = current.shelfRecords.mapTo(HashSet()) { it.id }
        val merged = current.copy(
            books = current.books + ledger.books.filterNot { it.id in knownBooks },
            shelfRecords = current.shelfRecords + ledger.shelfRecords.filterNot { it.id in knownShelves },
        )
        cached = merged
        return merged
    }

    private companion object {
        const val MaxBackups = 40
    }
}
