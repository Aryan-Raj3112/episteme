# Performance Wins — Measured Audit

Investigation and implementation record. This complements
[`android-performance-plan.md`](./android-performance-plan.md), which tracks startup Main-thread
work and UI recomposition. This document covers the reader pipeline, persistence, and release-build
work that is **not** in that plan.

Numbers are desktop-JVM measurements unless stated otherwise. The benchmark host had no physical
Android device; the Android results below come from the arm64 emulator and are labelled as such. See
[Measurement setup](#measurement-setup).

## Implemented in this branch

1. **Baseline profile shipped.** Captured an ART profile from the installed app, converted it to
   `app/src/main/baseline-prof.txt` (29,638 rules), and added `androidx.profileinstaller`.
   On the emulator, cold start went from **2,644 ms** (debug, no profile) to **1,416 / 1,514 /
   1,545 ms** across three cold starts (median **1,514 ms**, ~43% lower). This is a debug/emulator
   number, not a release phone result.
2. **Page cache now saves.** `SharedEpubPaginationCache` uses `encodeDefaults = false`; a
   regression test covers nullable `elementId`/`cfi`. Whole-book saves no longer write a duplicate
   copy of every chapter, halving cache bytes (847 KB → 423 KB for the 30-chapter fixture).
3. **Float-wrap measurement is O(lines), not O(lines²).** Both the shared paginator and Android
   `Paginator` now lay each width region out once and sum line metrics. The audit measured
   **502 ms → 11.6 ms** for a 45-line paragraph; the Android path was ported to the same shape.
4. **Reading progress has its own table (schema 43).** EPUB page turns update
   `reading_progress`, not `recent_files`, so Room no longer invalidates the library query on
   every turn. The library row is mirrored on reader close, cloud flush, and process start (one
   bulk `UPDATE ... WHERE progress is newer`, normally zero rows). This removes the measured
   **20.29 ms / 5.12 MB** full-library projection from page turns for a 10k-book library.
5. **Decoded images are byte-budgeted and downsampled.** The old 160-entry, count-only cache could
   retain roughly **440 MB** of bitmaps for a 160-page image-heavy book; the new cache caps at
   **64 MB / 64 entries** and stores the target decode size. Android uses `inSampleSize`, iOS
   decodes through Skia `Codec` directly at the target size, and cache hits no longer resolve or
   Base64-decode the image first. A 4000×3000 ARGB cover drops from **48 MB to ~12.6 MB** when
   decoded at the 2048 px cap.
6. **Global-search backfill is batched 25 books per work request.** A 10k-book library used to
   enqueue 10k unique WorkManager requests; it now enqueues **400** (25× fewer scheduler and
   database transitions), and each request carries only book ids (well under the 10 KB WorkManager
   Data limit) instead of a full row per book.
7. **Chapter cache keys are hashed once per parsed book.** `SharedEpubBook.contentVersions` is a
   lazy list; load/save/clear no longer re-hash every chapter's HTML, plain text, and semantic
   blocks on every cache interaction.
8. **Lazy Android chapters no longer estimate as one page.** The paginator's extraction cache
   clears chapter HTML, so the old estimator read `htmlContent.length == 0` for every unloaded
   chapter. It now estimates from the stored plain-text length instead. On *Pride and Prejudice*
   the first estimate rose from a **221-page** lazy total that corrected to **252** into a
   **642-page** estimate against **571** measured pages, with no one-page chapters. See 12.4.
9. **Permanent paginated top reserve removed.** The old **91dp** reserve stopped the toolbar from
   clipping the first line but left a blank band above every page, including with chrome hidden.
   The pager now keeps the full-height page and chrome draws on top without moving it. On a
   1080×2340 phone the first line moved from **y≈380 px to y≈150 px**, and toggling chrome produced
   **zero changed pixels** in the page body. See 12.2.

Still open from the priority list: windowed first-page loading, chapter-scoped cache reads, and
release-device Macrobenchmark coverage.

The release build is minified, but ART still interprets/JITs the startup and reader code paths on
first run and after every update.

**External evidence** (not measured in this app):
- Baseline Profiles overview: ~30% faster code execution from first launch.
  <https://developer.android.com/topic/performance/baselineprofiles/overview>
- Android Calendar case study: ~20% app-startup improvement and ~50% reduction in slow/frozen frames.
  <https://developer.android.com/topic/performance/baselineprofiles/case-study-android-calendar>

**What is still missing:**
1. A `baselineprofile` module using `BaselineProfileRule` covering cold start → Home → open EPUB →
   page turn → open PDF → page turn, generated against a **release** build.
2. The current `baseline-prof.txt` came from a debug startup trace, so it covers startup classes but
   not the reader/page-turn journey. Regenerating it is the next step; do not claim reader gains
   from it.
3. Macrobenchmark startup + jank tests in CI so the claim is app-specific, not borrowed.

**Why first:** it improves every launch for every user, it is orthogonal to the in-progress Track 1
work in `android-performance-plan.md`, and it has the lowest regression risk of anything here.
Until a Macrobenchmark run exists, expect a 20–30% range and verify it on our device; do not treat
Google's number as a guarantee.

## 2. The shared page cache never saves (iOS / shared mobile, P0 — fixed)

**Fixed.** This was a bug, not just a missing optimization. `SharedEpubPaginationCache` configured
`ProtoBuf { encodeDefaults = true }`. ProtoBuf cannot encode
explicit nulls for optional fields, and semantic blocks contain nullable fields such as
`SemanticParagraph.elementId` and `cfi`. Saving a measured page therefore throws:

```
cache_save result=failed ... error="'null' is not supported for optional properties in ProtoBuf"
```

The exception is swallowed by `runCatching`, so nothing is written to disk or to the memory cache.
`SharedBookLoadCache` already solved exactly this with `encodeDefaults = false` and a comment
explaining why (`SharedBookLoadCache.kt:56–60`). The pagination cache did not get the same treatment.

**Consequence:** on iOS every open, every font-size/line-height change, and every viewport change
re-paginates the whole book with no cache hit. The reader also cannot benefit from the existing
per-chapter cache path.

**Measured with `encodeDefaults = false` (now shipped):**

| Case | Before | After |
|---|---|---|
| Save 180 pages, 30 chapters | fails, 0 files | 52 ms, 31 files, 847 KB |
| Load those pages from disk | n/a | **2 ms** |
| Re-paginate those pages | **119 ms** | 119 ms |
| Repeat-open speedup | — | **~60x** (2 ms vs 119 ms) |

For a 300-chapter book the untaken path is roughly 1.2 s of pagination on this host versus tens of
milliseconds of cache load. Phones are slower, so the absolute saving is larger.

**Fix shipped:** `encodeDefaults = false`, plus a regression test that saves and loads a
`ReaderPage` carrying a `SemanticParagraph` with `elementId = null`/`cfi = null` and asserts a real
file was written. The old cache tests used pages with **no** semantic blocks, which is why this
slipped through. Keep the schema and bump the page-cache version only if a future change needs to
invalidate partial files (there should be none from semantic pages, because saving never succeeded).

**Risk:** low; the sibling book cache already round-trips semantic blocks with this setting. This
path is used by the shared iOS reader; Android has its own `BookPaginator` cache and is not affected.

## 3. Whole-book preparation and pagination before the first page (iOS, P1)

Two separate whole-book costs stack up in the shared reader:

1. **Load:** `SharedEpubPackageLoader.load` parses every spine chapter, converts HTML to text,
   builds semantic blocks, and rewrites resources before returning the book.
2. **Paginate:** `SharedMobileEpubReader` calls `measuredPaginator.paginate(...)` for the whole book
   (`SharedMobileEpubReader.kt:1022–1047`; the 400 ms debounce applies only when measured pages
   were already applied), and `SharedMeasuredEpubPaginator.paginate` iterates every chapter
   (`:133`). No page is shown until the loop finishes.

**Measured on desktop JVM:**

| Measurement | Result |
|---|---|
| Real `the_hobbit.epub`: 52 spine chapters, 5.3 MB, 60 images, 733k HTML chars | **366 ms** total load |
| Same, per chapter | ~7.0 ms |
| Semantic parse, synthetic 10.4k-char / 40-paragraph chapter | 2.79 ms median |
| Plain-text extraction, same chapter | 0.99 ms median |
| Full measured pagination, 30 chapters / 25 paragraphs each (180 pages) | **119 ms** |
| Chapter-0 window only | **34 ms** |
| First-page speedup on a 300-chapter book (extrapolated from the 30-chapter run) | **~34x** (runs: 30–35x) |
| 300-chapter full prep, extrapolated (load ~2.1 s + paginate ~1.2 s) | **~3.2 s of desktop CPU before first page** |

A 300-chapter book is not unusual for omnibus/litRPG imports; on a phone the same work is several
seconds, which matches the "open feels stuck" symptom.

**Design I would implement (shared first):**
- Load the package/spine/manifest and the first chapter; defer text extraction and semantic blocks
  for the rest.
- Paginate a window of current chapter ± 1, persist completed chapter page ranges, and stream new
  pages into the reader as they arrive. Use chapter-local page numbers internally; assign stable
  global indices only when earlier chapters have known page counts (or compute offsets from cached
  chapter page counts).
- Prefetch the next chapter on idle/IO, cancel it when the book closes, and keep all of it off the
  Main dispatcher.
- Keep bookmarks, TTS, and search working by resolving a chapter on demand; do not make them depend
  on a fully materialized page list.

Android already implements the benchmark version of this: `BookPaginator` paginates the current
chapter lazily and caches per chapter. Treat that as the reference and port the shape to shared, not
the other way around.

**Risk:** medium-high around global page numbering, progress restore, and search. Phase it: first
cache-hit reuse (finding 2), then first-chapter-only render, then background prefetch.
`paginateChapterWindow` already exists in the shared paginator, so the lowest-risk first cut is
wiring the reader to it and making the window consult the chapter cache.

## 4. O(L²) float-wrap measurement (Android + iOS, P1)

**Fixed.** When a paragraph wrapped around a floated image, both paginators re-measured the
**entire remaining text** once per line just to learn that line's height:

- Android: `Paginator.kt` `measureFloatedImageBlock`.
- Shared: `SharedMeasuredEpubPaginator.measureWrappedParagraphLines`.

Text layout is cached by Compose, but the remaining-text string was a new input each iteration, so
every line duplicated a layout of a progressively shorter paragraph. Cost was quadratic in line
count. Both paths now lay out each width region once, iterate the resulting line metrics, and only
re-lay out once when the image's exclusive band ends.

**Measured (desktop, 1800-char paragraph, 720 px wide, 45 lines):**

| Approach | Median |
|---|---|
| Re-measure remaining text per line (current shape) | **502 ms** |
| One measure + `TextLayoutResult` line metrics | **11.6 ms** |
| Speedup | **43x** |

Most paragraphs have no float, so this is not the common-case cost; it is the worst-case hitch on
image-heavy pages and large font sizes, where a single paragraph can block pagination for hundreds
of milliseconds (plausibly seconds on a low-end phone, estimated).

**Fix shape:** measure the paragraph once at the wrap width, read line ends/bottoms from
`TextLayoutResult`, and change width only at the one boundary where the float ends. If the paragraph
must be clipped to a page height, binary-search the last fitting line using line metrics instead of
re-laying out prefixes. Preserve exact line breaks and heights — do not replace this with an
approximate text-flow algorithm.

**Risk:** medium. Add golden tests for line count, page breaks, and total height on a wrapped
paragraph, and keep the Android pagination `justify → Left` downgrade behaviour unchanged.

## 5. Every page turn rewrites and reloads the library (Android, P1 for large libraries)

**Fixed.** `saveEpubReadingPosition` used to run on every page change with this chain:

1. An **unindexed** `getFileByUri` full-row lookup (`RecentFileDao.kt`).
2. `UPDATE recent_files` setting position, `timestamp`, `lastModifiedTimestamp`, and
   `readingPositionModifiedTimestamp`.
3. Room invalidated `recent_files`; `getRecentFiles()` re-ran a `@Transaction` full-library query
   with 33 columns and no `LIMIT`, then mapped every row to a full `RecentFileItem`.

The update also bumped recency and `lastModifiedTimestamp` on every turn, so merely reading a book
reordered the library and marked the row as modified for sync.

**Measured (desktop SQLite simulation, 33-column rows with 512-char descriptions):**

| Library size | Full query, no index | With `(isDeleted, timestamp DESC)` index |
|---|---|---|
| 5,000 | 9.2 ms | 7.9 ms |
| 20,000 | 54.7 ms | 33.5 ms |
| 50,000 | 141.7 ms | 87.7 ms |

That query and mapping run per page turn, on IO. It will not directly drop a frame, but it creates
steady GC pressure and IO contention while the reader is trying to render, and the Flow emission
propagates through the app's unified state.

**What changed:**
- Schema 43 adds `reading_progress` keyed by `bookId` with a cascade foreign key. Progress writes
  never touch `recent_files`, so no library Flow invalidates on a page turn.
- The save path accepts the reader's `bookId` directly; it no longer does a full-row lookup to
  discover the id.
- `recent_files` is mirrored only on close, cloud flush, and process start. The startup pass is a
  single correlated `UPDATE` filtered to rows whose progress timestamp is newer, so a clean launch
  writes zero rows.
- The existing `(isDeleted, timestamp DESC)` and URI/folder indices from schema 42 remain.

**Effect:** at 10k books the old projection measured **20.29 ms** and **5.12 MB** of description
text per emission; a 300-page book paid that 300 times (~**6.1 s** of query/mapping CPU and
~**1.5 GB** allocated) just from page turns. That work is now **0 per turn**; the only progress
write is one small row. Library observers see at most one mirror per session instead of one per
page.

**Still worth doing:** "recently read" semantics should use an explicit `lastOpenedAt` if product
wants progress-independent sorting; today timestamps still serve that role.

## 6. Whole-book cache duplicates every chapter file (iOS, P2)

**Partially fixed; still open.** `SharedEpubPaginationCache.save` now writes only the
whole-book `<config>.pages.pb`; the old duplicate per-chapter writes are gone (423 KB total, not
847 KB). But the reader still loads and decodes the **entire** page list from that one file before
showing page one. `saveChapter` exists but is only referenced by tests, so there is no chapter-range
read path yet.

**Next fix:** wire the reader to the existing per-chapter cache files, load the current chapter ±1,
and keep the whole-book file only as a migration fallback. This removes whole-book decode from the
first-page critical path and is a prerequisite for the windowed pagination in finding 3. Do not
delete the whole-book records until every install has had one release to populate chapter files.

## 7. Decoded image memory and decode size (iOS / Android, fixed)

The old reader cache held up to **160** decoded `ImageBitmap`s and evicted by count only. A typical
732×941 page image is 2.75 MB as ARGB; 160 of them is **440 MB** before any full-page scan. It also
resolved the image source inside `peek()` and used `runBlocking` for the cache mutex, so a
composition-time cache hit could still read/decode a data URI first.

**What changed:**
- One shared byte-budgeted LRU (64 MB / 64 entries) in `commonMain`; the target decode size is
  stored with each entry so a small thumbnail is not reused for a full-page viewport.
- Target size is quantized to 256 px steps and capped at 2048 px. Android uses
  `BitmapFactory.Options.inSampleSize`; iOS uses Skia `Codec.readPixels` into an
  `allocN32Pixels` bitmap at the scaled size.
- Cache hits are lock-only (no ZIP read, no Base64 decode); source bytes are read lazily once.
- A 4000×3000 ARGB image at the 2048 px cap is **~12.6 MB** instead of **48 MB** (~3.8× less);
  a 160-image book is capped at 64 MB instead of ~440 MB (~6.9× less).

Still open: no on-device decode-time benchmark; only the memory bound and correctness are covered.

## 8. Search backfill created one WorkManager request per book (Android, fixed)

`reconcileGlobalSearchIndex` enqueued a unique `OneTimeWorkRequest` per missing book. At 10k books
that is **10k** scheduler/database transitions, each carrying the full URI/type/name/hash in
WorkManager `Data`.

**What changed:** requests are grouped **25 per worker**. A 10k backfill now creates **400**
requests (25× fewer), and each request carries only `book_ids`; the worker loads a six-column
projection (`getSearchIndexBooks`) and recomputes the freshness hash at execution time. Extraction
cost per book is unchanged, so the win is scheduler/DB overhead, not parsing.

## 9. Second audit pass (desktop + shared)

Re-ran the parse and image paths after the wins above landed. The five low-risk items (9.2–9.6) and the prepared-OPF half of 9.1 landed after this audit;
chapter-scoped parsing and the image-header/streaming reads are still open. See [section 11](#11-second-pass-implementation-status).

### 9.1 The EPUB parse still prepares all 52 chapters, and the split is measurable

`SharedEpubPackageLoader` parses every spine chapter before it returns. Warm run on the 52-chapter
Hobbit fixture (`the_hobbit.epub`, 733k HTML chars): **214 ms** median over the last three loads
(249 / 214 / 200 ms); the first cold load took **440 ms**. The nested trace stages:

| Stage (nested) | Warm median | Share of 214 ms |
|---|---:|---:|
| `chapterLoop` (all chapters) | 201.9 ms | 94% |
| ↳ `withReaderImageDimensions` + resource rewrite | 56.0 ms | 26% |
| ↳ `sanitizeEpubReaderHtml` | 37.4 ms | 17% |
| ↳ `epubHtmlToText` | 26.9 ms | 13% |
| ↳ `sharedEpubHtmlToSemanticBlocks` | 67.0 ms | **31%** |
| ↳ embedded `<style>` collection | 7.2 ms | 3% |
| `embeddedCssPass` (all chapters) | 6.2 ms | 3% |
| `containerParsedAndOpfParsed` | 1.1 ms | <1% |
| Book construction / media overlays (remainder) | ~5 ms | 2% |

The stages are nested inside `chapterLoop`, so shares add to more than 100%.

Two things stand out:

- **Semantic blocks are the largest single stage (67 ms, 31%).** They are built for all 52
  chapters during open, but the paginated reader only shows one chapter at a time. The same is true
  of sanitize (37 ms) and plain-text extraction (27 ms). For a first page, the other 51 chapters'
  work is speculative and could be deferred behind the chapter-scoped page cache.
- **Image handling is 56 ms of the parse.** `rewriteEpubHtmlResources` converts every image to a
  Base64 data URI, then `withReaderImageDimensions` reads **62 image blobs (5.46 MB)** back from the
  ZIP just to parse PNG/JPEG/GIF/WebP headers for `width=`/`height=`. The ZIP reads themselves were
  **17–18 ms warm / 23–31 ms cold**; the rest of the 56 ms is Base64 encoding and HTML rewriting. The
  Base64 string is what stays in the parsed chapter HTML; the raw bytes are a transient allocation,
  and the dimension probe is an extra full read of each image.

**If it lands:** chapter-scoping the parse removes ~94% of the chapter-loop work from the
first-page critical path (total work for a full linear read is unchanged, just deferred). A bounded
prefix read for image headers (PNG IHDR is at byte 16, JPEG SOF is in the first few KB) avoids
pulling 5.46 MB through the loader at all and removes the extra full read. This is the same
root cause as finding 3 (whole-book preparation), now with a stage-level breakdown.

### 9.2 Android: a fresh Coil `ImageLoader` is built and shut down for every SVG

`SharedMobileEpubNativeImage.android.kt` constructs `ImageLoader.Builder(context).components {
add(SvgDecoder.Factory()) }.build()` inside the decoder and calls `loader.shutdown()` in `finally`
for each SVG. The loader owns dispatchers and its own caches; rebuilding it throws all of that away.

Instrumented `connectedOssDebugAndroidTest` on the arm64 emulator, 40 decodes after 5 warmups of a
120 px SVG rendered at a 256 px target:

| Decode path | median | p95 |
|---|---:|---:|
| Fresh `ImageLoader` per decode (current) | **9,118 µs** | 14,483 µs |
| One resident loader | 2,492 µs | 3,980 µs |

**3.7× faster** with a resident loader, or **~6.6 ms saved per SVG**. A page with 20 inline SVG
icons pays about **132 ms** of avoidable work; 60 icons pay about **397 ms**.

**Fix shape:** build the loader once (or use the app's singleton `coil.ImageLoader`, which already
has the SVG decoder) and never shut it down per request. Disable its memory/disk caches because the
shared bitmap cache owns decoded images. This is the smallest diff in this audit.

### 9.3 Library list: descriptions are dead weight and the row mapping runs on Main

The list query still selects `substr(description,1,512)` and `substr(originalDescription,1,512)` for
every row: at 10k books that is **5.12 MB** of text per emission. Neither the projector nor search
reads those columns — search looks at `displayName`, `title`, `author`, and tags; sort never touches
them. The description is only needed on a detail screen.

`RecentFilesRepository.getRecentFilesFlow()` is `dao.getRecentFiles().map { rows.map {
it.toRecentFileItem() } }`. Room runs the query on its own executor, but the `.map` runs in the
collector (`MainViewModel`'s `viewModelScope`, i.e. Main). Measured mapping of 10k rows: **824 µs**
median, **1,244 µs** p95. It is not the headline cost, but it is avoidable jank: a `.flowOn(
Dispatchers.Default)` after the map moves it off Main and is a one-line change.

The same full-row call is reused for unrelated maintenance: `getAllFilesForSync()` is `SELECT *`
(bookmarks, highlights, descriptions) and is called from catalog delete, shelf export, the
manual-only shelf filter, and twice during a cloud sync. `getAllBookIds()` already exists for the
id-only cases; the remaining callers should take a six-to-eight-column projection.

**If it lands:** drop both description columns from the list projection (detail loads its own row)
and map on `Dispatchers.Default`. The list stops carrying 5.12 MB of unused text and Main stops
doing 0.8 ms of mapping per emission.

### 9.4 Startup: a synchronous `filesDir` walk on the application thread

`MyApplication.onCreate` calls `AndroidBackupRestoreCoordinator.start`, which runs
`migrateLegacyRootArtifacts(filesDir)` synchronously before its `scope.launch`. That method does
`filesDir.listFiles()` and then filters the same entry list twice on every process start, for a
one-time upgrade migration. The directories are only created when a matching legacy file exists, and
the walk is small on this app's `files/` tree, so this is not a headline millisecond figure; it is
disk I/O inside `Application.onCreate`, which is exactly where cold start is measured. The comment
defends the synchronous call because reconciliation needs the new paths, so moving it must keep that
ordering.

**Fix shape:** run migration and reconciliation in the same IO coroutine, migration first; or keep
it synchronous but filter once and skip the second pass when there is nothing to move. Low risk.

### 9.5 Reader images have no bound on concurrent decodes and no in-flight de-duplication

Each `SharedMobileEpubNativeImage` launches its own `LaunchedEffect`. The 64 MB / 64-entry bitmap
cache caps **retained** memory only; nothing caps decodes in flight, and two composables with the
same `src` decode it twice because `load` only checks the cache before starting work.

Worst case at the 2048 px cap: 8 images × 2048×1536×4 bytes = **~100.7 MB** of transient bitmaps
(plus 8 source byte arrays) before the cache starts evicting; 2 concurrent images is ~25 MB.
Rapid page turns can queue decodes for pages that are no longer visible because the decode is not
cancellable. This is computed from the decode cap, not measured as a peak on device.

**Fix shape:** an in-flight `Deferred` map keyed by `(path, targetDimension)` plus a
`Semaphore(2)` around the decoder. Peak transient decode memory becomes bounded by two bitmaps
(**~4× lower** in the 8-image case), and duplicate `src` becomes a join instead of a second decode.

### 9.6 iOS: first open encodes and writes a 2.55 MB book cache on the load path

`IosEpubArchive` calls `iosBookLoadCacheSave` inline after parsing; `SharedBookLoadCache.save`
ProtoBuf-encodes the full book (all chapter HTML, plain text, semantic blocks, CSS) and the iOS
storage copies it into `NSData` and writes it atomically. Measured on desktop with the same cache
implementation and the Hobbit book: **12–18 ms** encode/save (median 15 ms), cache record
**2,551,908 bytes (2.55 MB)**. Desktop has no `NSData` copy; on iOS the 2.55 MB is copied once more
and `cleanupOldEntries()` then lists the cache directory and stats up to 80 files.

That is ~7% of the 214 ms warm parse, before the first page, and the count cap means **80 books at
this size can retain ~204 MB of cache** (larger books scale linearly: the 300-chapter estimate is
~15 MB per book / ~90 ms of encoding).

**Fix shape:** populate the in-memory cache synchronously, write the disk record on a background
single writer, and cap the cache by bytes rather than 80 entries. Run cleanup once per N writes or
at startup instead of after every save. If the process dies before the write, the next open just
re-parses; that is already the fallback.

### 9.7 Smaller items

| Item | Evidence | Shape of fix |
|---|---|---|
| Import copies the EPUB to a temp file, then extracts it again | `createEpubBook` copies the input stream into `cacheDir`, then `extractEpubContents` writes the entries | Add a file-backed entry point that opens `ZipFile` directly when the source is a local file; only stream → temp for SAF inputs |
| Metadata-only import extracts every image | `addFileToRecent` calls `createEpubBook(parseContent = false)` for the cover; the temporary lifecycle sets `extractImagesForMetadata = true`, so every image in the book (60 / 5.46 MB in the fixture) is extracted just to pick one, then deleted | Read the OPF and the chosen cover entry only, or reuse the `EpubBook` from the import path |
| Import decodes the cover at 1024 px, then rescales and re-encodes it | `mobileEpubCoverBitmapSampleSize` caps the decode at 1024 px (~4.2 MB ARGB); the cache path re-scales to 1200 px and re-encodes JPEG q90 | Decode directly at the cache size and encode once; the 1024 px intermediate is never used |

## 10. What I would work on next (second pass)

1. **Chapter-scoped parse and semantic blocks (9.1).** The largest measured item left: 94% of the
   chapter loop is spent preparing all 52 chapters, and semantic blocks alone are 31% of the parse.
   This is the parse half of the windowed first-page work in finding 3.
2. **One Android `ImageLoader` for SVGs (9.2).** 3.7× faster SVG decode, ~6.6 ms per image, and the
   smallest diff here.
3. **Trim the library list projection and move the map off Main (9.3).** Removes 5.12 MB of unused
   description text per 10k-book emission and 0.82 ms of Main-thread mapping.
4. **Bound concurrent image decodes (9.5).** Cuts the 8-image worst case from ~100 MB to ~25 MB and
   removes duplicate decodes; this is the remaining OOM-shaped risk in the reader.
5. **Move the iOS book-cache write off the load path and cap it by bytes (9.6).** ~15 ms and 2.55 MB
   per first open, and a count cap that can retain ~204 MB.
6. **Move the startup directory walk into the existing IO scope (9.4).** Low impact, but it is disk
   I/O on `Application.onCreate` for a one-time migration.

Items 2–6 landed; see section 11 for the implementation status. Everything from the first list still
applies. The bigger open items, unchanged by this pass:

- **Windowed first-page loading (iOS/shared).** Still the largest "open feels stuck" cost: **34×**
  faster first page for a 300-chapter book and **~3.2 s** of desktop CPU for full preparation in the
  audit. Android's lazy `BookPaginator` is the reference shape.
- **Chapter-scoped page-cache reads.** Page one still decodes the whole `pages.pb`; this is the
  prerequisite for windowed loading and should land with 9.1.
- **Library projection size.** The 10k query is off the page-turn path and no longer carries the
  description columns (**5.12 MB** removed per emission), but the broader projection is still
  **20.29 ms** per library load. A narrower summary row remains worthwhile.
- **Cloud periodic reconcile cadence.** Still every **15 minutes** (96/day). A 6-hour safety net
  would be 4/day (24× fewer wakeups) because FCM already provides the fast path; it is a product
  freshness trade-off, not a code risk.
- **Release-device Macrobenchmark and baseline profile.** None of the Android numbers are a release
  phone, and the current `baseline-prof.txt` came from a debug startup trace. Both remain required
  before claiming phone milliseconds or reader gains from profiles.

## 11. Second-pass implementation status

| Audit item | Status | Effect |
|---|---|---|
| 9.2 Android SVG loader | **Landed** | One process-wide `ImageLoader` with SVG decoder; no per-SVG build/shutdown. The measured **3.7×** gap between a fresh and a resident loader (9,118 → 2,492 µs median) now applies to every SVG. |
| 9.3 Library list projection | **Landed** | List queries select `NULL AS description` / `NULL AS originalDescription`; the **5.12 MB** per 10k-book emission is no longer read or allocated. Row mapping moved to `Dispatchers.Default`, removing the measured **824 µs** median from Main. Detail lookups still return the full descriptions. |
| 9.5 Image decode concurrency | **Landed** | `Semaphore(2)` around read+decode and a per-path `Mutex` with a cache re-check. The computed 8-image transient peak drops from **~100.7 MB to ~25.2 MB** (4× lower), and same-source composables join one decode instead of racing. Hash collisions on the lock key only serialize unrelated work; the bitmap cache is still keyed by the full path. |
| 9.6 iOS book-cache write | **Landed** | The 2.55 MB ProtoBuf encode + disk write now runs on a serialized background scope; the memory hit is populated before returning. A generation check under the same lock prevents a clear/delete from being repopulated by a queued write. Cleanup now enforces the shared **128 MiB** byte budget as well as 80 entries. At 2.55 MB/book the old 80-entry worst case was **~204 MB**; the byte cap is **1.6× lower**. |
| 9.4 Startup legacy migration | **Landed** | The `filesDir` walk moved from `Application.onCreate` into the existing IO scope, ahead of database reconciliation. No new latency number was measured; this removes disk I/O from the startup thread rather than changing its total work. |
| 9.1 prepared OPF | **Partial** | iOS parses container/OPF once via `prepare()` and calls `loadPrepared()`; the duplicate 1.1 ms `containerParsedAndOpfParsed` pass is gone. The **201.9 ms / 94%** chapter loop and its 67 ms semantic-block stage still prepare every chapter on open. |

Verification for this pass:

- Android debug APK installed on the arm64 emulator; the app cold-started, imported
  `reader_test_book.epub`, and opened it to Chapter One.
- iOS debug app built with `xcodebuild`, installed on the iPhone 18 Pro simulator, and rendered the
  52-chapter Hobbit fixture.
- `SharedEpubPackageLoaderTest`, the cache-cleanup tests, and the changed Room projection tests pass.
  Shared desktop completed **3,139 tests with the same 3 pre-existing failures**; the full Android
  rerun hit the repository's known MockK self-attach environment failure, so the changed Android
  tests were run directly and pass.
- No release-device timing was taken for these changes. Treat the byte and memory bounds as
  deterministic arithmetic; treat the latency reductions (especially iOS async save and Android SVG)
  as the previously measured stage costs removed from the critical path, not as new phone numbers.

Still open from this pass: chapter-scoped parsing and lazy semantic blocks (9.1), bounded
image-header reads, the iOS streaming ZIP prefix path, and the import-time duplicate
extraction/cover-resize items (9.7).

## 12. Pagination stability and Standard Ebooks downloads (fixed)

### 12.1 The first-paint estimate and the measured layout used different units

The estimate used a `ReaderEngine()` whose paginator received the viewport in pixels but computed text with dp/sp metrics. `SimplePaginator` treated the font size in sp and the margins in dp as pixels, and the estimate also started from the paginator's fallback viewport instead of the pager's measured size. On a 3x phone that is a density-squared error. For *Pride and Prejudice* it produced **1,846 estimated pages** against **600 measured pages**. The reader painted the estimate and then replaced it with the measured session, so the page and chapter moved under the reader's finger after the first frame.

The fix converts dp/sp to pixels once in `SimplePaginator(density, fontScale)`, passes a real `ReaderViewportSpec` through `ReaderEngine.createSession`, and runs the mobile estimate only after the pager reports a specified viewport. The pagination cache key now includes the viewport. The same fixture estimates **649 pages** (was 1,846) and measures **600**; the remaining difference is the estimate doing its intended job, not a layout change.

### 12.2 The top bar and tab strip painted over the first line, then reserved a permanent gap

Both readers paint the toolbar and tab strip as overlays. The first fix reserved `topBar + strip - pageMargin + 4dp` in the page box, **91dp** at the default 16dp margin and visible tabs (55 + 48 - 16 + 4). That cleared the strip but paid for it on every page: the blank band existed even with chrome hidden, because chrome visibility was deliberately excluded from the reserve to avoid repagination on each toggle. On the physical 1080×2340 Android phone the pager reported `contentTopPx=380` and the first text line started around **y=380 px**, leaving roughly **230 px (~88 dp)** of dead space below the status bar.

The reserve is gone and the page does not move when chrome appears. The pager is measured at full page height for both chrome states; the toolbar and tab strip are overlays that draw on top of the page. While chrome is visible it covers the first line or two, and hiding it reveals exactly the same pixels in the same place — this is the normal overlay-chrome behavior (the same trade-off as vertical-scroll mode and the iOS WebView reader), not a layout shift. The PageInfo bar still has its own measured reserve, because that bar is part of the page layout rather than transient chrome.

Verification on the Android emulator, *Pride and Prejudice* chapter III page 1/6: a pixel diff of the page body between chrome-hidden and chrome-visible screenshots reported **0 changed pixels** (1,512,000 pixels compared) and the page number stayed `1/6` at `1.4%`. On the physical 1080×2340 phone, the first line now starts at **y≈150 px** with chrome hidden, versus **y≈380 px** before the reserve was removed; page breaks and page count did not change. On the iPhone 18 Pro simulator, *Pride and Prejudice* chapter IV stays `1/5` at `2.8%` in both states; a pixel diff below the chrome again reported **0 changed pixels** (1,447,200 pixels compared), so the page is fixed while chrome covers its top. The fixture measured **600 pages** in **3,044.5 ms** in the debug simulator; these are not release phone numbers.

### 12.3 Standard Ebooks returned an HTML page instead of the EPUB

Standard Ebooks answers the feed acquisition URL with `application/xhtml+xml` and a `<meta http-equiv="refresh" content="0; url=...epub?download-token=...">` page, plus a session cookie. The old download path saved that interstitial as the book: Android wrote a **10,109-byte** file and opening it failed with `ZipException: zip END header not found`.

The shared `SharedOpdsAcquisition` helper now parses the refresh target (attribute order, quote style, and casing vary), resolves it against the page URL, and both platforms follow up to **3** hops. Android adds an in-memory `CookieJar` to the catalog HTTP client and sends `Referer` on the token request; HTML bodies are capped at **256 KB** and ambiguous bodies are sniffed with the first **8 KB**. iOS inspects the first **32 KB** of the temporary download and restarts the temp file when a refresh is found. A declared EPUB/PDF/ZIP is returned untouched, and non-HTTP refresh targets are rejected.

iOS had one additional failure mode: CFNetwork transparently decoded the gzip response while `Content-Length` still described the compressed bytes (**10,181 decoded / 3,287 declared**), so the completeness check rejected the valid interstitial as "Incomplete download". Download requests now send `Accept-Encoding: identity`, keeping the declared length and any Range offsets on the same byte representation.

Verification: `SharedOpdsAcquisitionTest` and the Android meta-refresh/cookie HTTP test pass. On the Android emulator the same Standard Ebooks acquisition now saved a valid **831,931-byte** EPUB and `unzip -t` reported no errors; the file imported and opened successfully.

On iOS the same flow now saves a valid **831,931-byte** *Pride and Prejudice* EPUB. That exposed a second, independent failure: saving failed with "Could not save downloaded file" when a lowercase `pride_and_prejudice.epub` already existed. APFS treats names case-insensitively, but `fileExistsAtPath` missed the differently-cased file, so the unique-name check chose `Pride_and_Prejudice.epub` and `moveItemAtPath` then failed. `uniqueFileName` now compares directory entries without case; the seeded collision correctly produced `Pride_and_Prejudice_1.epub` and the download completed. A fresh **535,522-byte** *The Time Machine* acquisition also opened in the reader at its title page, confirming the full Standard Ebooks HTML→token→EPUB→open path. `IosOpdsDownloadResumeTest` covers the meta-refresh follow, Referer, identity encoding, range restarts, and the case-only collision.

### 12.4 Lazy chapters were one-page estimates, so measured totals moved the reader

Android's lazy `BookPaginator` estimates unmeasured chapters first and replaces those estimates with measured counts in the background. The extraction cache that feeds the lazy list deliberately clears `htmlContent` (`toMobileEpubExtractionCacheChapter`), but `PageCountEstimator` still derived length from `chapter.htmlContent.length`. Every unloaded chapter therefore looked empty and estimated as **1 page**.

Opening *Pride and Prejudice* at chapter XXXVII exposed the cascade in logcat: background measurements corrected chapters 36–39 from **1 → 11, 1 → 4, 1 → 14 and 1 → 6 pages**, while the estimated book total grew **221 → 226 → 239 → 242 → 252**. The shift logic tried to preserve the reader's locator but moved the current page **118 → 123 → 136** across successive corrections, which is the chapter jump users saw.

The shared estimator now takes `plainTextLength` and prefers it whenever it is positive, falling back to the old HTML-derived length only for cold/freshly imported chapters that have not been indexed. Android passes `chapter.plainTextCharacterCount()`. On *Pride and Prejudice* the first estimate is now **642 pages** against **571** measured (the old lazy total started at 221 and only reached 252); no chapter estimates as one page. On *The Hobbit*, the first estimate is **532** against **473** measured. Individual chapters can still be wrong in either direction (chapter 9 estimated 39, measured 26; chapters 2 and 3 estimated 1, measured 2), but the corrections are local rather than a whole-book cascade.

Android verification: jumping from *The Hobbit* chapter I to chapter XIII produced page-count updates for chapters 20, 18 and 19 (32→21, 18→13, 14→10) after the jump. The current chapter stayed on **chapter XIII page 1/11** at 1.5 s and again at 3.0 s instead of sliding back into an earlier chapter. The same jump on *Pride and Prejudice* to chapter XLII landed on **chapter XLII page 1/7** with no page-count update at all.

### 12.5 The shift scroll now waits for the pager to adopt the new count

The shift event is delivered synchronously from the paginator's count update, while Compose may still be adopting the new `PagerState.pageCount` on the next composition. If the resolved target page is at or beyond that stale count, `scrollToPage` clamps it and leaves the reader on an earlier page. `PagerState.scrollToPageWhenReady` now waits up to **500 ms** for `pageCount` to cover the target, then scrolls clamped to the adopted count. The shift log records `pageCountBefore` and `pageCountAfter` so a future reproduction can distinguish a stale-count clamp from a locator resolution error. This is defense-in-depth: the reproduced jump above was removed by the estimate fix, and the chapter-XIII run logs `pageCountBefore=487 pageCountAfter=487` for each shift.

Tests: `:app:testOssDebugUnitTest --tests com.aryan.reader.paginatedreader.PageCountEstimatorTest` and `:shared:desktopTest` for `SharedPageCountEstimatorTest` and `ReaderAppearanceModelsTest` pass. The Android test includes a lazy chapter with no HTML but a non-zero plain-text count, and asserts the estimate is greater than one page and greater than the HTML-discounted estimate.

## What did **not** show up as a win

Measured so these do not get re-litigated:

| Candidate | Measurement | Verdict |
|---|---|---|
| Library filter + sort on the client | 0.34 ms @ 1k; 1.02 ms @ 5k; 0.78 ms @ 20k (noise; all <1.1 ms) | Not a bottleneck |
| Sort alone | 0.05–0.57 ms up to 20k | Not a bottleneck |
| Global-search BM25 index build | 9.7 ms for 1.2M chars; tokenization 4.9 ms | Negligible vs query/IO; do not optimize first |
| Text-layout cache | 11.5 ms cold, ~0 ms warm for a 1800-char paragraph | Compose already caches; focus on the quadratic wrap loop instead |
| Compose stability config | No profile data | Measure before changing; do not add config blind |

The library *filter* is cheap. The expensive part is the database read and the fact that a progress
write triggers that read on every page turn (finding 5), not the in-memory filtering.

## Measurement setup

- Host: Mac, JDK 21, Compose Desktop (Skia) text measurement, single process, warm JVM after warmup.
- Harness: temporary desktop test (since deleted), medians of repeated runs. Synthetic chapters were
  10.4k-char HTML / 40 paragraphs; pagination book was 30 chapters × 25 paragraphs, 180 pages.
- Real EPUB: `app/src/androidTest/assets/epub/the_hobbit.epub` (52 spine chapters, 5.3 MB, 60 images).
- Numeric text layout used width 720 px and density used by the reader; 1800 chars produced 45 lines.
- SQLite numbers come from a desktop simulation of the 33-column `recent_files` projection with
  descriptions, not from an Android device.
- Baseline-profile percentages are Google's published figures, not this app's.
- Extrapolations from 30 → 300 chapters are labelled as such, and assume linear chapter cost.
- The cache serialization fix is covered by a regression test; desktop timings are medians, not
  single runs.
- Android smoke: OSS debug on the arm64 emulator, cold start **1.9–2.2 s**, imported EPUB opened,
  one `reading_progress` row written, and the row mirrored into `recent_files` after close.
- iOS smoke: Debug build on the iPhone 18 Pro simulator launched and rendered the 52-chapter
  Hobbit fixture; the debug simulator reported **15.3 s** load, which is why phone signposts are
  still required.
- Tests: 1,477 Android unit tests pass, including the 42→43 copy test and the existing 29→43
  migration chain. Shared desktop: 3,139 tests, 3 pre-existing failures
  (`PdfOcrGateTest` ×2 and a chapter-cache round-trip assertion), unrelated to these changes.
- Fresh install on the Android emulator created schema 43 with `reading_progress` absent the
  removed `lastScrollYPosition`; opening the Hobbit wrote one progress row and closing mirrored it
  into `recent_files` without a second startup write.

## Validation still needed

1. **Macrobenchmark on a real device:** cold/warm startup, time-to-first-draw, frame timing during a
   page turn, and a 300-chapter import/open. This is the missing source of truth for Android.
2. **iOS signposts** for load/paginate/cache so the cache fix and the windowed paginator can be
   compared on device; the debug simulator's 15.3 s Hobbit load is not a release number.
3. **Chapter-cache assertion:** once the reader reads page ranges, a test must fail if opening
   page one decodes every chapter. Today the whole-book decode is the designed behavior, so that
   test cannot exist yet.
4. **Large-library trace:** 10k+ books, one page turn, measure query time, allocations, and GC. The
   page-turn write is now isolated and the list no longer reads description text, but the library
   load still projects every summary row in ~20.29 ms.

Until those exist, treat the desktop numbers as directional: they are large enough (34x, 43x, 60x,
3.7x) that they survive normal platform variance, but the exact phone milliseconds must be measured.

Second-pass harness notes: the parse numbers are three warm loads of the same fixture in one JVM
after four discarded runs (the first load of the process is ~2× slower because of class loading and
JIT, so it is reported separately, not as the warm median). The SVG numbers are 40 instrumented
decodes on the emulator, not a phone. The book-cache numbers reuse the real `SharedBookLoadCache`
class on desktop, so the ProtoBuf encode is representative while the `NSData` copy and the 80-file
cleanup are iOS-only and not included.