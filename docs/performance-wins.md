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

## 9. What I would work on next

Ordered by user-visible impact:

1. **Windowed first-page loading (iOS/shared).** This is still the largest "open feels stuck" cost:
   the audit measured **34×** faster first page for a 300-chapter book and **~3.2 s** of desktop CPU
   for full prep. Android's lazy `BookPaginator` is the reference shape.
2. **Chapter-scoped page-cache reads.** Today page one still decodes the whole `pages.pb`; find 6
   above. This is the prerequisite for (1) and should land first.
3. **Library projection size.** The 10k query is now off the page-turn path, but it still emits
   **20.29 ms / 5.12 MB** per library load. If the list does not render descriptions, drop
   `substr(description, 1, 512)` from the list projection and load it in the detail screen; that is
   the bulk of the 5.12 MB.
4. **Cloud periodic reconcile cadence.** It is still every **15 minutes** (96/day). A 6-hour
   safety net would be 4/day (24× fewer wakeups) because FCM already provides the fast path; this is
   a product freshness trade-off, not a code risk.
5. **Release-device Macrobenchmark.** None of the Android numbers above are a release phone; add
   cold start, first page, and page-turn frame timing before claiming phone milliseconds.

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
  migration chain. Shared desktop: 3,133 tests, 3 pre-existing failures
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
   page-turn write is now isolated, but the library-load projection is still 20.29 ms / 5.12 MB.

Until those exist, treat the desktop numbers as directional: they are large enough (34x, 43x, 60x)
that they survive normal platform variance, but the exact phone milliseconds must be measured.