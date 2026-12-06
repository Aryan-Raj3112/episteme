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
   **502 ms → 11.6 ms** for a 45-line paragraph.
4. **Page turns no longer bump library timestamps.** Position writes update
   `readingPositionModifiedTimestamp` only; they no longer reorder the library or mark the book
   modified. Added indices for the hot library query and URI/folder lookups (schema 42).

Still open from the priority list: windowed first-page loading, the dedicated progress table that
removes the per-turn library reload entirely, and release-device Macrobenchmark coverage.

The release build is minified, but ART still interprets/JITs the startup and reader code paths on
first run and after every update.

**External evidence** (not measured in this app):
- Baseline Profiles overview: ~30% faster code execution from first launch.
  <https://developer.android.com/topic/performance/baselineprofiles/overview>
- Android Calendar case study: ~20% app-startup improvement and ~50% reduction in slow/frozen frames.
  <https://developer.android.com/topic/performance/baselineprofiles/case-study-android-calendar>

**What I would add:**
1. A `baselineprofile` module using `BaselineProfileRule` covering cold start → Home → open EPUB →
   page turn → open PDF → page turn. Generate against a release build.
2. `androidx.profileinstaller` so the profile is installed on API 28+ (and the Play-generated
   profile is used where applicable).
3. A startup profile (DEX layout) in addition to the baseline profile.
4. Macrobenchmark startup + jank tests in CI so the claim is app-specific, not borrowed.

**Why first:** it improves every launch for every user, it is orthogonal to the in-progress Track 1
work in `android-performance-plan.md`, and it has the lowest regression risk of anything here.
Until a Macrobenchmark run exists, expect a 20–30% range and verify it on our device; do not treat
Google's number as a guarantee.

## 2. The shared page cache never saves (iOS / shared mobile, P0)

This is a bug, not just a missing optimization. `SharedEpubPaginationCache` configures
`ProtoBuf { encodeDefaults = true }` (`SharedEpubPaginationCache.kt:65`). ProtoBuf cannot encode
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

**Measured with the one-line change applied temporarily (then reverted):**

| Case | Before | After |
|---|---|---|
| Save 180 pages, 30 chapters | fails, 0 files | 52 ms, 31 files, 847 KB |
| Load those pages from disk | n/a | **2 ms** |
| Re-paginate those pages | **119 ms** | 119 ms |
| Repeat-open speedup | — | **~60x** (2 ms vs 119 ms) |

For a 300-chapter book the untaken path is roughly 1.2 s of pagination on this host versus tens of
milliseconds of cache load. Phones are slower, so the absolute saving is larger.

**Fix:** set `encodeDefaults = false`; keep the schema and bump the page-cache version only if you
want to invalidate any partial old files (there should be none from semantic pages, because saving
never succeeded). Add a regression test that saves and loads a `ReaderPage` carrying a
`SemanticParagraph` with `elementId = null`/`cfi = null`, and assert a real file was written. The
existing cache tests use pages with **no** semantic blocks, which is why this slipped through.

**Risk:** low. The sibling book cache already round-trips semantic blocks with this setting. Note
this path is used by the shared iOS reader; Android has its own `BookPaginator` cache and is not
affected.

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

When a paragraph wraps around a floated image, both paginators re-measure the **entire remaining
text** once per line just to learn that line's height:

- Android: `Paginator.kt:356–407` (and the same shape at `:1005`).
- Shared: `SharedMeasuredEpubPaginator.measureWrappedParagraphLines` (`:719`), which in some paths
  measures both the remaining text and the line text.

Text layout is cached by Compose, but the remaining-text string is a new input each iteration, so
every line duplicates a layout of a progressively shorter paragraph. Cost is quadratic in line
count.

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

`saveEpubReadingPosition` runs on every page change. The chain today is:

1. An **unindexed** `getFileByUri` full-row lookup (`MainViewModel.kt:8563–8569`,
   `RecentFileDao.kt:114–115`; there is no index on `uriString`).
2. `UPDATE recent_files` setting position, `timestamp`, `lastModifiedTimestamp`, and
   `readingPositionModifiedTimestamp` (`RecentFileDao.kt:130`).
3. Room invalidates `recent_files`; `getRecentFiles()` re-runs a `@Transaction` full-library query
   with 33 columns and no `LIMIT` (`RecentFileDao.kt:24–26`), then maps every row to a full
   `RecentFileItem` (`RecentFilesRepository.kt:113–117`).

The table has **no indices at all** (`RecentFileEntity.kt`), including none for
`(isDeleted, timestamp DESC)` or `sourceFolderUri`. The update also bumps recency and
`lastModifiedTimestamp` on every turn, so merely reading a book reorders the library and marks the
row as modified for sync.

**Measured (desktop SQLite simulation, 33-column rows with 512-char descriptions):**

| Library size | Full query, no index | With `(isDeleted, timestamp DESC)` index |
|---|---|---|
| 5,000 | 9.2 ms | 7.9 ms |
| 20,000 | 54.7 ms | 33.5 ms |
| 50,000 | 141.7 ms | 87.7 ms |

That query and mapping run per page turn, on IO. It will not directly drop a frame, but it creates
steady GC pressure and IO contention while the reader is trying to render, and the Flow emission
propagates through the app's unified state.

**What I would do:**
- Move reading progress to a separate `reading_progress` table keyed by `bookId`. Library metadata
  observers then never see a progress write. This is the clean long-term fix and removes the
  full-library reload entirely.
- If that migration is too large for the next release: stop writing `timestamp` and
  `lastModifiedTimestamp` from position updates; throttle progress persistence to page settle/session
  close (the cloud flush already runs on a slow cadence). Keep `readingPositionModifiedTimestamp`
  only for the progress row.
- Add indices `(isDeleted, timestamp DESC)` and `sourceFolderUri` regardless; it is a cheap 1.4–1.6x
  on the query and protects large libraries.
- Pass the reader's `bookId` instead of doing an unindexed lookup on the save path; add a
  non-unique index on `uriString` for any other callers.

**Effect:** design target of ~**100x fewer** library reloads (one per session/interval instead of one
per page), and 9–142 ms less query CPU per turn depending on library size, plus the unindexed lookup.
Recency semantics must be checked: "recently read" should use an explicit `lastOpenedAt`, not the
row's sync timestamp.

## 6. Whole-book cache duplicates every chapter file (iOS, P2)

`SharedEpubPaginationCache.save` writes the complete page list to `<config>.pages.pb`
(`:285`) and then calls `saveChapterCaches`, which writes the same pages again per chapter
(`:289`). Loading uses the whole-book file first, so the chapter files are currently write-only
duplication.

Measured after the serialization fix: **423 KB** whole-book file + **424 KB** chapter files =
**847 KB**, i.e. 50% of the bytes are redundant. Save took 52 ms for 180 pages; roughly half of that
is the duplicate encode/write.

**Fix:** keep only the per-chapter files, load the requested chapter range, and delete legacy
whole-book files on the next cleanup. This also avoids decoding all pages just to show page one.
Expected: ~2x less cache write time/disk and lower peak memory on open. Do this after finding 2
(otherwise there is nothing to duplicate).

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
- The cache fix was validated by temporarily setting `encodeDefaults = false`, measuring, then
  reverting it. `git status` is clean; no production code changed.

## Validation still needed

1. **Macrobenchmark on a real device:** cold/warm startup, time-to-first-draw, frame timing during a
   page turn, and a 300-chapter import/open. This is the missing source of truth for Android.
2. **iOS signposts** for load/paginate/cache so the cache fix and the windowed paginator can be
   compared on device.
3. **Cache-hit assertion:** a test that fails if `save` writes zero files for semantic pages. The
   current test suite passes while production silently never caches.
4. **Large-library trace:** 10k+ books, one page turn, measure query time, allocations, and GC; then
   the same with progress writes suppressed.

Until those exist, treat the desktop numbers as directional: they are large enough (34x, 43x, 60x)
that they survive normal platform variance, but the exact phone milliseconds must be measured.