# iOS ↔ Android parity audit

Static source audit of where the iOS app and the Android app differ in user-facing behavior,
features, or logic. **Android is the benchmark**: unless noted, the intended state is "iOS
matches Android", and items where Android itself is the weaker side say so explicitly.

This complements `docs/shared-parity-migration.md` (which is about collapsing Android's
implementation into `shared/`). This doc answers a different question: *where do the two apps
actually behave differently?*

- **Revision:** 2026-12-11 (supersedes the 2026-12-10 pass at `ccd08dd99`). Source-level only —
  not device-verified, except where noted.
- File:line references are from the audited revision and will drift. Each item's **Status** is
  the source of truth; append a dated line to [§ Status log](#status-log) when something lands.
- Severity legend: `gap` (feature missing on one side) · `behavior` (same feature, different
  result) · `cosmetic` (presentation/i18n only) · `declared` (deliberate, documented divergence;
  listed so it is tracked, not accidentally "fixed").
- `docs/` is otherwise git-ignored; `.gitignore` un-ignores this file so the audit travels with the
  commits it describes.
- Root-cause clusters are called out where several findings share one fix.

Cross-references use the area IDs (`EP-1`, `PD-3`, …). The cross-cutting de-duplication list is
in [§ Safe unification candidates](#safe-unification-candidates-android--shared).

---

## Top priorities (highest user impact first)

| # | ID | What | Status |
| --- | --- | --- | --- |
| 1 | LB-1 | Multi-select **Delete inside a shelf permanently deletes the books on iOS**; Android removes them from the shelf only. | fixed |
| 2 | TT-3 / TT-4 | iOS cloud read-aloud **ignores speed/pitch** and the overlay offers no slider; the Fish request hardcodes 1×. | fixed |
| 3 | TT-15 | iOS cloud read-aloud **prefetch can never hit** — every chunk transition re-synthesizes. | fixed |
| 4 | TT-16 | **Device read-aloud doesn't arbitrate with an imported audiobook** on iOS. | fixed |
| 5 | TT-2 | One failed chunk kills the whole iOS cloud session; Android retries. | fixed |
| 6 | LB-2…LB-4 | Linked-folder book lifecycle on iOS: edits refused, Save/Share path-gated, delete path-gated. | open — needs a device pass |
| 7 | DC-3 | iOS HTML import is unsanitized with JavaScript enabled. | open |
| 8 | PD-2 | OCR Language row is not Pro-gated on iOS. | **false finding** — already gated, and the PDF screen has no call site |
| 9 | AI-14 | iOS EPUB summaries silently truncate chapters at 24 000 chars. | open |
| 10 | AI-1 | iOS AI never streams; text appears only when the response completes. | open |
| 11 | DC-4 | No generated covers for text formats on iOS (blank grid covers). | open |
| 12 | LB-12 | "Disable local sync" cannot remove sync data on iOS. | open |
| 13 | SH-4 | iOS reader brightness writes the **global** `UIScreen.brightness`. | open |
| 14 | TT-1 | Lock-screen / Control Center controls only for Listen and the device engine on iOS. | open |
| 15 | SY-1 / SY-6 | No cross-platform library sync (two clouds); iOS account deletion leaves the CloudKit zone. | open / declared |

---

## EPUB reader (EP)

- **EP-1 — `declared` — Tap-to-turn defaults differ by format, not by platform.**
  `ReaderModels.kt:149` (`ReaderSettings.tapToNavigateEnabled = true`) is the EPUB default on both
  hosts; PDF defaults to `false` (`ReaderModels.kt:295`, matching Android
  `EpubReaderSettings.kt:675-678`). The 2026-10 audit's "opposite out-of-box behavior" came from
  comparing Android's PDF preference getter with iOS's EPUB model. No action.
- **EP-2 — fixed.** Reflow "View original PDF" / "Delete text view" ride the shared overflow
  sections (`SharedReaderEpubOverflowSections.kt:166,240`), rendered by the chrome both hosts use
  (`SharedMobileEpubChrome.kt:732`); Android delegates through `EpubReaderControls.kt:195-202`.
  *Status: fixed in shared chrome; not device-verified.*
- **EP-3 — `gap` — Custom texture import missing from the iOS theme builder.**
  `SharedMobileEpubFormat.kt:817-818` passes `customTextureIds = emptyList()`, `onImportTexture = null`;
  the shared builder supports it (`SharedReaderControls.kt`). Android: `AndroidReaderThemeEditor.kt`.
- **EP-4/EP-5 — `cosmetic` — iOS format / visual-options sheets still hardcode English** where
  keys already exist (`SharedMobileEpubFormat.kt`; enum titles in `ReaderAppearanceModels.kt:39-54`).
- **EP-6 — `behavior` — iOS footnote sheet is not link-aware** (`SharedMobileEpubFootnote.kt` plain
  `Text`) vs Android `EpubReaderAnnotations.kt:611-628` / `EpubReaderOverlayLayers.kt:203-255`.
- **EP-7 — fixed.** In-reader File Info honours the cover editor on iOS (`ReaderIosApp.kt:7942`,
  shared `SharedBookInfoDialog`). *Status: fixed.*
- **EP-8/EP-12/EP-13/EP-16 — `cosmetic` — hardcoded English in the drawer tabs, chapter fallback,
  jump-history labels and search a11y strings on iOS** (`SharedMobileEpubReader.kt:2028-2034,2121-2126`,
  `SharedMobileEpubNavigation.kt:151,296-306`).
- **EP-9 — `behavior` — iOS slider drag does not live-preview pages** (commits on release) vs
  Android's 200 ms debounce (`EpubReaderOverlayLayers.kt:299-337`).
- **EP-10/EP-11 — `declared` — Highlight deletion confirms only on iOS; volume-key paging has no
  iOS equivalent** (capability gate at `SharedReaderEpubOverflowSections.kt:428-451`).
- **EP-14 — `cosmetic` — iOS font picker sheet differs structurally** (single list, hardcoded
  "Imported Fonts") vs Android Presets/Imported tabs (`EpubReaderSettings.kt:996-1040`).
- **EP-15 — `cosmetic` — collapsed search navigator position differs** (Android bottom-end vs iOS
  top-center; the iOS comment claims parity).
- **EP-17 — `gap` (structural) — iOS reimplements the theme/format/visual sheets** instead of
  Android's adapters over `SharedReaderThemePanel`/`SharedReaderTextFormatSheet`. Root cause of
  EP-3…EP-5 and EP-14.

## PDF reader (PD)

- **PD-1 — `gap` — Smart Comic Zoom (bubble zoom) is Android-only.** Only the shared policy
  (`commonMain/.../pdf/PdfBubbleZoomPolicy.kt`) is portable; Android's detector/render
  (`app/.../pdf/PdfBubbleZoom.kt`) needs an ML runtime iOS does not ship (`IosSettingsParity.kt:10-15`).
- **PD-2 — `false finding`, closed.** The row is already gated:
  `SharedMobilePdfReaderScreen.kt:5735` hides `OCR_LANGUAGE` behind
  `toolbarPreferences.isVisible(...)`, and neither `SharedMobilePdfReaderScreen` nor
  `SharedMobilePdfReaderHost` has a call site in the current tree (no PDF route is wired), so there
  is no live iOS surface to gate. Re-check if the PDF reader is ever hosted. Original note:
  Shared gate:
  `ReaderOverflowMenu.kt:86` (`if (isPro && … OCR_LANGUAGE …)`). iOS builds its own available-tool
  set, `SharedMobilePdfReaderScreen.kt:5977+` (`SharedMobilePdfAvailableTools`), which always
  contains `OCR_LANGUAGE` and drives both visibility and customization. Android:
  `PdfPreferences.kt:108-112` (`BuildConfig.IS_PRO || tool != OCR_LANGUAGE`), consumed at
  `EpubReaderControls.kt`/`PdfToolbars.kt`. Non-Pro iOS users reach a paywalled feature.
- **PD-3 — `behavior` — iOS skips the OCR reindex/clear flow on language change** (commits
  immediately, leaving text indexed in the old language).
- **PD-4 — `declared` — Split View hidden by default** (`PdfToolbarModels.kt:58-65`), matching
  Android's `defaultPdfHiddenTools()` (`PdfPreferences.kt:100-106`). Remaining gap: the Android-only
  tool-order migration (`PdfPreferences.kt:146-171`) has no iOS twin, so a future tool lands at the
  tail of the iOS bar.
- **PD-5 — `behavior` — fixed.** Now uses shared `filterReaderTocEntries` with ancestors and
  Android's `no_chapters_matching` empty state. iOS PDF TOC search was a flat substring filter
  (`SharedMobilePdfReaderScreen.kt:6639`) vs shared `filterReaderTocEntries` with ancestors and a
  no-results state (`PdfDrawer.kt:554`).
- **PD-6 — `behavior` — fixed.** "Locate" expands every collapsed ancestor via the new shared
  `chainsForTocEntries` (`ReaderTocSearch.kt`) before scrolling, matching
  `PdfDrawer.kt:708-741`; covered by `ReaderTocSearchTest`.
- **PD-7 / AI-9 — `behavior` — No background PDF text index on iOS.** The index is built inside the
  query/Listen call and OCRs inline (`SharedMobilePdfSearch.ios.kt`); Android has Room FTS +
  background indexing + a progress banner (`PdfViewerScreen.kt:4115-4127`). Results are also paged
  lazily on Android and mapped eagerly on iOS.
- **PD-8 — `behavior` (perf) — Android vertical scrolling prefetches; iOS renders composed pages only.**
- **PD-9 — `behavior` (perf) — iOS thumbnails keep rendering while the drawer scrolls**
  (`PdfDrawer.kt:859` pauses them on Android; iOS has no gate).
- **PD-10 — fixed.** The PDF overflow menu is shared (`ReaderOverflowMenu.kt`), rendered by both.
- **PD-11 — `iOS-only` — iOS persists per-book zoom + scroll lock; Android forgets both.**
- **PD-12 — `cosmetic` — fixed.** The PDF chapters/bookmarks/highlights drawers, annotation
  sheet and settings panel now resolve through `readerString`/Android keys (`action_locate`,
  `search_chapters_placeholder`, `no_bookmarks_yet`, `menu_add_note`, `label_replying_to`, …).
- **PD-13 — `cosmetic` — fixed.** `SharedMobilePdfReaderScreen` gained an `onBannerMessage`
  hook (wired to `AppAction.BannerShown` in `ReaderIosApp`), posting `msg_page_added_at` /
  `msg_page_deleted` exactly where `PdfViewerScreen.kt:1806,1950` does. `"Extra page removed"`
  (`:2247`) is still open: iOS has no equivalent "extra page" recovery path to trigger it.
- **PD-14/PD-15/PD-18/PD-19 — `cosmetic` — TTS errors in a host banner vs inline, delete-page label
  wording, bookmark rows lack `page_of_pages`, dictionary row label differs.**
- **PD-16/PD-17 — `cosmetic` (perf) — tool-order migration Android-only; search results paging.**

## TTS / read aloud (TT)

- **TT-1 — `gap` — iOS lock-screen controls cover only Listen and the device engine.**
  `SharedMobileEpubPlatform.ios.kt:1016-1072` (device engine) and `IosBookTtsListening.kt:2034-2088`
  (Listen) install `MPRemoteCommandCenter`; `IosSharedMobileCloudTts.ios.kt` installs none, so
  screen-off gives no control for the reader's cloud read-aloud. Android: MediaSession for every
  engine (`tts/TtsService.kt`).
- **TT-2 — fixed.** The cloud loop counts failures per chunk (keyed by its cache path) through
  `shouldGiveUpSharedTtsChunkGeneration`, retries the same chunk while the budget lasts, and only
  then surfaces the error; a new session starts with a fresh budget. Android's
  `MAX_CHUNK_GENERATION_FAILURES = 2` is the benchmark. *Not device-verified.*
- **TT-3 — fixed.** `SharedMobileEpubCloudTts.start`/`setSpeechParameters` carry speed and pitch;
  the iOS cloud player is an `AVAudioEngine` graph (`AVAudioPlayerNode` → `AVAudioUnitTimePitch`),
  so rate and pitch are live playback parameters, applied the way Android's `PlaybackParameters`
  are. Synthesis stays at 1× and the cache key stays text+voice, so no re-synthesis per rate.
- **TT-4 — fixed.** The shared cloud overlay renders the same `SharedEpubTtsSliderBlock` speed and
  pitch controls as the device engine, behind `SharedMobileEpubCloudTts.supportsSpeechParameters`
  (both platforms report `true`). Moves persist into the reader's stored values, which seed the
  next session — matching Android reading `playback_speed`/`playback_pitch` at START.
- **TT-5 — `behavior` — Prefetch depth: Android 5 chunks ahead, iOS 1** (and only on the Fish REST
  path). `TtsPlaybackManager.kt:106,2498-2503` vs `IosSharedMobileCloudTts.ios.kt:1236-1240,1258`.
- **TT-6 — `behavior` — Gemini Live: Android streams PCM progressively; iOS buffers the whole turn**
  (`IosSharedMobileCloudTts.ios.kt:880-920`).
- **TT-8 — `behavior` — Chunking rules differ** (Android regex + smart long-sentence split; iOS
  ICU-safe scan with word-boundary hard splits) ⇒ different chunk counts, boundaries, progress and
  resume points for the same book.
- **TT-9 — `behavior` — Resume precision: Android saves the last spoken word; iOS cloud saves the
  chunk start** (`engineSpokenOffset()` returns 0 for cloud, `IosBookTtsListening.kt:1501-1502`), so
  a resumed cloud session replays up to a whole chunk.
- **TT-11 — `cosmetic` — iOS device-voice preview caps at 2×** (`IosBookTtsListening.kt:444`) while
  the slider offers 3×.
- **TT-12/13 — `cosmetic` — iOS now-playing lacks artwork/duration; no "preparing" notification state.**
- **TT-14 — `behavior` (robustness) — fixed.** `normalizeReaderTtsSpeakerId` (shared) keeps
  catalog voices, Fish reference ids and `fish-` voices and otherwise falls back to
  `DEFAULT_CLOUD_TTS_SPEAKER_ID`; `ReaderAiByokSettings.sanitized()`, Android's
  `normalizeTtsSpeakerId` and iOS's `sessionSpeaker()` all use it, so a leftover Fish id can no
  longer fail every Gemini request. Covered by `ReaderExtrasModelsTest`.
- **TT-15 — fixed.** Listen stamps each chunk with its real index, and the engine keys its
  prefetch map by the chunk's cache path (text+voice identity) instead of the list position, so a
  skip in either direction reuses the audio already synthesized for that text. Depth is still 1
  (see TT-5) and still Fish-REST only.
- **TT-16 — fixed.** The device engine now reports to `SharedListeningArbiter` on `SPEAKING`, with
  the owner read from its surface tag (so a Listen local session cannot release itself), exactly
  like the cloud path.

## Audiobooks / Listen (AU)

- **AU-1/AU-2/AU-3 — `behavior` (Android weaker) — Android Listen sleep-timer state lives on the
  per-sheet controller** (`audiobook/BookTtsListening.kt:1027-1092`): it dies on dismiss and a
  reopened sheet reports none. iOS keeps it app-level.
- **AU-4 — `behavior` — iOS leaves Now Playing stale after a book finishes**
  (`IosBookTtsListening.kt:1651-1666`; lock-screen play resumes the dead session, `:2036-2058`).
- **AU-5 — `behavior` — iOS cannot restart a finished imported audiobook**
  (`AudiobookPlayerController.swift:172-184`); Android restarts from the start.
- **AU-6 / SH-3 — `gap` — No lock-screen / notification tap-through to the player or reading
  position on iOS.** `openTtsTarget` (`ReaderIosApp.kt:1073-1127`) has no callers; Android opens
  the reader at the book/CFI/offset (`TtsNotificationIntent.kt`, `MainActivity.kt:232-246`).
- **AU-7 — fixed.** Lock-screen and in-app skips are both 30 s (`AudiobookPlayerController.swift:310-320`,
  `SharedMobileAudiobooksUi.kt:1494-1530`); Android's Media3 5/15 s default is what changed.
- **AU-8/AU-9 — `behavior` — reflow TTS anchors / PDF Listen anchors diverge** (Android stores the
  page only for PDF Listen; iOS stores page + character offsets).
- **AU-10 — `declared` — ogg/opus audiobooks are rejected at import on iOS** (AVFoundation).
- **AU-11 — `behavior` (Android questionable) — Android Listen speed/pitch rewrites the reader's
  stored TTS preferences; iOS keeps them separate.** Partly aligned: a session that has no saved
  speed/pitch now seeds from the reader's pick (`IosBookTtsListening.setReaderSpeedPitch`), so the
  first Listen session matches what the reader expects; later sessions still use their own saved
  values and nothing is written back to the reader. Deliberately *not* copied: Android's
  persistence mutates reader prefs, which is the questionable half.
- **AU-12 — `cosmetic` — iOS lock-screen title/artist ignores library metadata** (filename + tags).

## Library (LB)

> The live iOS surface is `SharedMobileUnifiedLibraryScreen` (`ReaderIosApp.kt:8215`, wired at
> `:8190-8450`). The legacy `SharedMobileLibraryScreen` also renders for the legacy destination
> (`ReaderIosApp.kt:7872`), but its shelf-crud wiring is separate from the unified surface, so treat
> a capability as reachable only when the unified screen gets it.

- **LB-1 — fixed.** The unified screen now reads shelf context from `state.viewingShelfId` (the
  host copies it in via `onViewingShelfIdChange`, so selection also survives navigation), and
  Delete inside a shelf opens the remove-from-shelf dialog wired to
  `SharedLibraryEditor.removeBooksFromShelf`. Covered by `SharedMobileLibraryMutationsTest`.
- **LB-2/LB-3/LB-4 — `behavior` — Linked-folder book lifecycle on iOS is gated on a plain path.**
  Swift handlers are now bookmark-aware (`ContentView.swift:1134-1167,1232-1268`), but Kotlin still
  refuses in-place EPUB rewrites (`ReaderIosApp.kt:11082-11100`) and share/export requires
  `fileExistsAtPath` + `NSURL.fileURLWithPath` (`:1589-1612`). Needs an on-device pass; open-but-suspect.
- **LB-5/LB-6/LB-7 — `gap` — No Delete/Rename Shelf or shelf-scoped "Add Books" on the iOS unified
  surface.** Wiring exists only for the legacy `ViewedShelf` context (`:1804`).
- **LB-9 — fixed.** Cover editor wired on iOS (`ReaderIosApp.kt:7942`).
- **LB-10 — `gap` — iOS Folders section lacks cloud-folder controls.** It renders the retired
  `SharedMobileFolderSyncScreen` (`SharedMobileLibraryScreens.kt:1019`) with no "Cloud settings"
  entry and no per-folder cloud status (Android: `UnifiedLibrarySections.kt:83,100`).
- **LB-11 — fixed.** OPDS download-to-folder copies through the folder addition handler and deletes
  the temp (`IosOpdsRepository.kt:456-478`).
- **LB-12 — `behavior` — Disable-local-sync dialog lacks the remove-data option on iOS.**
  One button, keep-data (`SharedMobileLibraryComponents.kt:1235-1257`) vs Android's
  remove/keep (`SharedAndroidFolderSyncScreen.kt:233,240`).
- **LB-13/DC-10 — `declared` — iOS never rewrites the linked-folder EPUB source**; the sidecar under
  `EpistemeSyncData/` is the supported channel, so edits do not reach other apps reading the raw file.
- **LB-14 — `gap` — iOS home has no active-tabs (continue-listening) row.**
- **LB-15 — `behavior` — Deleting a catalog's streams is silent on iOS and doesn't purge per-book caches.**
- **LB-16 — `behavior` — "Sync Meta" is a full folder rescan on iOS** (`ReaderIosApp.kt:7986,8347`
  `onSyncFolderMetadata = ::refreshFolders`) vs Android's metadata-only worker.
- **LB-17/LB-18/LB-19 — `cosmetic` — iOS search replaces the whole screen (no filter chips/sort),
  shelf count wording, static back a11y description.**
- **LB-20 — `needs check` — Audiobook projection cleanup strips audiobook `BookItem`s from the grid**
  (`SharedMobileLibraryMutations.kt:466-523`); confirm no overlap can remove a real book.

## Settings (ST)

- **ST-1 — `behavior` (Android bug) — Android Settings shows EPUB margins on a 48px scale** while
  the reader and iOS use 16 (`SettingsScreen.kt:604-605,657-658`), so "Reset" on Format Defaults
  saves the 16px default through the `/48` conversion and margins collapse to ~5px. Android-side;
  fix with the shared `toAndroidEpubFormatSliderValues` / `toReaderSettings` helpers.
- **ST-2 — `gap` (Android bug) — "Export logs" ships on iOS but is hidden in Android release.**
  `SettingsHubModels.kt:415` defaults `includeDiagnosticLogExport = false` and
  `AndroidSettingsHubModels.kt` never sets it; iOS passes `exportLogs = true` (`ReaderIosApp.kt:7860`).
- **ST-4/ST-5/ST-6 — `cosmetic` — unlocalized hub copy on Android; missing literal lookups on iOS.**
- **ST-7 — `behavior` (structural) — Per-book overrides persist in different backends** (Android
  prefs files vs iOS inside the portable snapshot).
- **ST-8 — `declared` — iOS PDF default system-UI mode is Always Show; Android is Sync with Menus.**
- **ST-9 — `declared` — Google sign-in / Drive folder backup absent on iOS** (CloudKit-only scope).
- **ST-10 — `declared` — Screen-capture protection is Android-only.**
- **ST-11 — `declared` — "Clear cloud and local data" hidden on iOS** (`SHOW_CLOUD_DATA_CLEAR`):
  the existing implementation deletes Drive + Firestore, not the CloudKit zone.
- **ST-12 — `declared` — Comic panel / speech-bubble diagnostics never ship on iOS.**
- **ST-13 — `declared` — Volume-key page scrolling not offered on iOS** (no hardware-key hook).
- **ST-14 / SY-4 — `gap` — In-app account deletion exists only on iOS (Apple-linked accounts
  only).** Android maps `DELETE_ACCOUNT -> Unit`. Store-compliance risk on Android.
- **ST-15 — `declared` — "Support project" row is hidden on iOS** (App Review 3.1.1).
- **ST-16 — `ratchet` — `IosSettingsParity.kt` marks `CLEAR_CLOUD_LOCAL_DATA` and `EXPORT_LOGS`
  `IMPLEMENTED_ON_IOS`, but neither row is visible to iOS users** (ST-11 gate; ST-2 shared default).
  Relabel to a *gated* disposition so the ratchet stops claiming a capability the UI withholds.

## Sync / account / cloud (SY)

- **SY-1 — `gap` (declared) — Library sync runs on two disjoint clouds.** Android Firestore +
  Drive; iOS CloudKit (`IosFeatureGating.SHOW_CLOUD_SYNC = true`). Same account = two libraries.
  Largest structural gap.
- **SY-2 — fixed in principle.** `SHOW_FOLDER_SYNC = true` over a dedicated CloudKit zone; no Drive
  gate. UX gaps remain: LB-10, LB-12, SY-18.
- **SY-3 — `gap` — Sign-in providers don't overlap.** Android Google only; iOS Apple only
  (`SHOW_GOOGLE_SIGN_IN = false`). An Apple account cannot sign in on Android at all.
- **SY-5 — `declared` — "Clear cloud + local data" hidden on iOS** (see ST-11).
- **SY-6 — `iOS-only` (bug) — iOS account deletion leaves the CloudKit `LibraryZone` intact**, so a
  re-signup on the same iCloud user resurrects the deleted library. No `deleteRecordZone` anywhere.
- **SY-7 — `behavior` — iOS has no periodic reconcile safety net** (one-shot BGAppRefresh only) and
  `SharedBackgroundSyncPolicy.kt` still claims Android has no `PeriodicWork`.
- **SY-8 — `behavior` — `IosBackgroundSyncScheduler.kt` / `SharedBackgroundSyncPolicy.kt` have no
  callers**; the BGProcessing handler exists (`ContentView.swift:429-433`) but
  `scheduleProcessing()` is never called, so folder sync runs foreground-only.
- **SY-9/SY-10/SY-11 — `behavior` — iOS GC protection for un-pulled remote manifests,
  pending-materialization resume, and metadata-only sidecar sync are unimplemented**
  (`LocalCloudFolderSyncFlow.swift:468-509`; `CloudFolderStore.getPendingMaterialization` uncalled).
- **SY-12 — `gap` — Linked-folder annotation sidecars are never exported or imported on iOS**
  (`IosFolderSidecarStore.kt:50,74-84` skips `_annotations`).
- **SY-13 — `gap` — No push-based folder-update wake on iOS** (CloudKit silent push drives the
  library path only).
- **SY-14/SY-15 — `behavior` — iOS leaves local selection state after "Delete from cloud"; keeps the
  sync switch on after a Pro downgrade.**
- **SY-16 — `declared` — Sync gating differs by design** (iCloud identity vs Pro+Google+Drive).
- **SY-17 — fixed.** iOS cloud-folder screen has Remove from this device / Delete from CloudKit
  (`IosCloudFolderSyncScreen.kt:272-300`) for locally bound roots.
- **SY-18/SY-19 — `cosmetic` — iOS folder-sync screen omits Select all / Clear all and the conflict
  explanation; "Restore purchases" is iOS-only.**

## AI / OCR / media overlays (AI)

- **AI-1 — `behavior` — iOS AI never streams.** The whole SSE body is downloaded, then the chunks
  are replayed synchronously (`IosReaderAiAdapters.kt:1131-1198,780-890`) vs Android's per-chunk
  reads off the live stream (`AndroidAiClient.kt:138-144,210-245`).
- **AI-2 — `iOS-only` (Android weaker) — iOS PDF AI hub has a Story Recap tab; Android passes null**
  (`PdfViewerScreen.kt:4992-4994`).
- **AI-3 — `behavior` — PDF page summaries are image-based on Android, text (+ Vision-OCR fallback)
  on iOS.**
- **AI-4 — `declared` — OCR is absent in Android OSS builds and always available on iOS.**
- **AI-5/AI-6/AI-7 — `behavior` — BYOK prompt, temperature, output budget and `thinkingBudget`
  differ** (Android define 256 tokens / summaries 8192; iOS 1024 / 4096).
- **AI-8 — `behavior` — iOS can relabel the previous chapter's summary as the current chapter's.**
- **AI-10 — fixed.** Both platforms pass the PDF password through reflow (`IosPdfReflow.kt:67-77`).
- **AI-12 — `behavior` — Reflow: Android WorkManager job (resumable) vs iOS app-scope coroutine.**
- **AI-13 — `behavior` — Narration continues after leaving the reader on iOS; stops on Android.**
- **AI-14 — `behavior` — iOS EPUB summaries truncate chapters at 24 000 chars.**
  `SharedMobileEpubReader.kt:4629,4667` (`it.take(24_000)`), `IosReaderAiAdapters.kt:605`; Android
  sends the chapter whole. Long chapters silently lose their tail on iOS.
- **AI-15 — `behavior` — iOS OCR text cache is OS-evictable and capped at 32 books** vs Room FTS.
- **AI-16/AI-17 — `cosmetic`/`note` — reflow font-metadata fallback is Android-only (no iOS action);
  comic detection is debug-only on both.**

## Documents / import / search / misc (DC)

- **DC-1 — fixed.** `IOS_NATIVE_READER_FILE_TYPES` (`ReaderIosApp.kt:482-499`) now includes DOC,
  PPTX and the rest.
- **DC-2 — `gap` — Calibre `.zip` bundle import is Android-only** (`CalibreBundleExtractor.kt`);
  the zip UTI is declared openable on iOS (`ReaderInfo.plist:39-43`) → "unsupported".
- **DC-3 — `behavior`/security — iOS HTML import is unsanitized with JavaScript enabled.**
  Android jsoup safelist (`SingleFileImporter.kt:1222-1242`); iOS passes raw content
  (`IosEpubArchive.kt:570,592-605`) into a JS-enabled WKWebView (`SharedMobileEpubPlatform.ios.kt:1151`).
- **DC-4/DC-5 — `gap` — No cover generation for HTML/MD/TXT/DOCX/ODT/FODT/MOBI (and CBR/CB7/CBT)
  on iOS.** Android `ContentThumbnailGenerator.kt:37-54`; iOS `IosDocumentPresentation.kt:9-12`
  maps title/author only — blank covers in the grid. ComicInfo metadata now parses on both.
- **DC-6 — `behavior` — Listen/TTS PDF text: Android lazy per page, iOS eager for every page.**
- **DC-7 — `gap` — No in-app feedback on iOS** (Android `feedback/` screen + worker).
- **DC-8 — `behavior` — Global search indexing: WorkManager vs in-process reconcile on iOS.**
- **DC-9 — `declared` — Pen Playground is Android debug-only.**
- **DC-11 — `behavior` — Markdown engine diverges: no md4c and no math spans on iOS.**
- **DC-12 — `cosmetic` — iOS import/duplicate/status banners are hardcoded English** (~40
  `showMessage("…")` literals in `ReaderIosApp.kt`); `showMessage` stores them verbatim.
- **DC-14 — `cosmetic` — iOS folder-book metadata flags are never set.**
- **DC-15 — `cosmetic` — iOS wallet top-up cards lack the card-level click.**
- **DC-16 — `declared` — ogg/opus (AU-10), comic panel (AI-17), screen capture (ST-10),
  support-project (ST-15), Files.app integration (SH-15).**

## App shell / platform integration (SH)

- **SH-2 — `declared` — Screen-capture protection Android-only (see ST-10).**
- **SH-4 — `behavior` — iOS reader brightness writes the global `UIScreen.brightness`**
  (`IosPlatformEffects.kt:23-32`). It affects Control Center and other apps; exiting force-restores
  the old value, discarding any change the user made meanwhile; a crash while reading leaves it
  changed. Android uses a per-window override with `BRIGHTNESS_OVERRIDE_NONE` restore.
- **SH-5 — `behavior` — iOS hides all AI entry points when offline; Android's gate has no runtime
  network leg.**
- **SH-6 — `gap` — No in-app review request on iOS** (Android asks after ≥3 opens).
- **SH-7 — `gap` — EPUB hardware-keyboard navigation is Android-only.** PDF has a shared key
  handler (`SharedMobilePdfReaderScreen.kt:2858`); EPUB has none, so an iPad keyboard cannot page EPUBs.
- **SH-9 — `behavior` — No back gesture on iOS, and the shared back hooks are no-ops**
  (`ReaderIosApp.kt:9061`), so a future edge-swipe would silently not close search/selection.
- **SH-10/SH-11 — `cosmetic` — TTS voice language names always English on iOS; StoreKit messages
  hardcoded in Swift.**
- **SH-12 — `behavior` — iOS per-app language is not exposed to the OS** (no
  `CFBundleLocalizations`/`.lproj`).
- **SH-13 — `declared` — Support/donations row withheld on iOS** (App Review 3.1.1).
- **SH-14/SH-15 — `iOS-only` — Apple Pencil eraser shortcut; Files.app integration.**

---

## Safe unification candidates (Android → shared)

These are behavior-preserving moves, i.e. the exception the brief allows: Android may draw the
implementation from `shared/` without changing UI or feature logic. Each was checked on both sides
by the audit; re-verify with a diff before landing, and add/keep a test where the logic is
testable. No status here — this is the list, not a plan.

| ID | Candidate | Android | Shared / iOS | Note |
| --- | --- | --- | --- | --- |
| SU-1 | EPUB slider chrome colors/state | `ReaderSliderChromeState.kt:93-152` | `commonMain/.../ui/SharedReaderSliderChrome.kt:28-67` | Near-verbatim (same 3f/4.5f thresholds, 0.44/0.52 alphas); Android-only bookmark/thumbnail colors are UI extras. |
| SU-2 | PDF ink selection edit bar + style panel | `PdfAnnotationSelectionOverlay.kt:278-333` | `SharedPdfInkSelectionOverlay.kt:289-406` (`SharedPdfInkSelectionEditBar`, `SharedPdfSelectionStylePanel`, offset math at `:314-333`) | Shared already encodes Android's 108/12/8dp constants; palette is `List<Color>` vs `List<Int>` at the call site. |
| SU-3 | TTS Gemini speaker catalog | `TtsUtils.kt:51-82` (used at `:86`, `TtsService.kt:1432`, `EpubReaderControls.kt:1168`) | `ReaderExtrasModels.kt:235-266` (`ReaderCloudTtsVoices`) | Fixed: Android now builds its catalog from `ReaderCloudTtsVoices`, so both say "Warm". |
| SU-4 | Audiobook extension helpers | `data/AudiobookData.kt:146-147` | `AudiobookModels.kt:314-318` (`SharedAudiobookFormats`) | Byte-identical set; two call sites (`:71,130`). |
| SU-5 | Cloud folder GC planner | `data/CloudFolderSyncGc.kt:24-44` (use `CloudFolderSyncWorker.kt:574`) | `commonMain/.../CloudFolderSyncGcPlan.kt:30-50` (iOS uses it at `LocalCloudFolderSyncFlow.swift:485`) | Shared file is a documented direct port. |
| SU-6 | Cloud folder local-manifest builder/equivalence | `CloudFolderSyncWorker.kt:4393-4505` | `CloudFolderLocalManifest.kt:18-122` (iOS at `LocalCloudFolderSyncFlow.swift:68,104`) | Direct port; fixes drift risk. |
| SU-7 | Library snapshot LWW merge | re-implemented in `MainViewModel.kt:6072-6180+` | `CloudLibrarySnapshotMerge.kt` (iOS at `ReaderIosApp.kt:5446,5515,5558`) | Shared merge has no Android consumer. Also: `AccountLinking.planGoogleAccountLink:37-64` is dead on both. |
| SU-8 | Account avatar URL normalization/fallback | `AndroidAccountAvatar.kt:37-77` | `IosAccountAvatar.kt:52-58,96-106` | Share `normalizedAccountPhotoUrl` + failure fallback. |
| SU-9 | OCR language preference store | `pdf/PdfPreferences.kt:24-25,599-620` | `androidMain/.../pdf/SharedPdfOcrGate.android.kt:10-39` | Same prefs file and keys; iOS also implements the legacy-key migration Android lacks. |
| SU-10 | AI HTTP/stream error mappers | `EpubReaderAi.kt:316-342` | `ReaderExtrasModels.kt:341-366` | Adopting shared also fixes Android dropping the `RATE_LIMITED:` sentinel when `retry_after_seconds` is absent. |
| SU-11 | FPS overlay label + persistence | `DebugFpsOverlay.kt:55-70,163` | `IosDebugFpsOverlay.kt:32-47,90` | Same `fps_overlay_enabled` key/default; share the store contract and the (untranslated) label. |
| SU-12 | Reader orientation / brightness / keep-screen-on codec | `ReaderScreenOrientation.kt:45-77`, `ReaderBrightness.kt:70-90` | `ReaderIosApp.kt:2424-2425,2644-2652,2671-2690,2834-2839` | Pure mapping/key codecs duplicated across hosts. |
| SU-13 | Recent-limit and external-file-behavior choosers | `SettingsScreen.kt:695-721`, `HomeScreen.kt:619-661` | shared `NonReaderScreens.kt:863-885` + option sets `AppModels.kt:428-429`; iOS `ReaderIosApp.kt:8795-8870` | Three implementations, identical options; only Android's "✓ selected" vs iOS radio needs a call. |
| SU-14 | Settings reader-default load/save via shared conversion helpers | `SettingsScreen.kt:723-796` | `ReaderFormatSliderModels.kt:208-244,291-307` | Same helpers iOS and the migration path use; adopting them is also the fix for ST-1 (that part is user-visible, unlike pure de-dup). |
| SU-15 | Delete/rename-library-copy strings ownership | shared hub literals currently keyed by English value | see ST-4/ST-5/ST-6 | Converting hub rows to named shared strings (`SharedText`) makes missing translations detectable; cross-platform follow-up. |
| SU-16 | Dead legacy Listen composables in Android `AudiobooksUi.kt` | `AudiobooksUi.kt:191,219,450,851,951,1102,1251,1352,1452,1508,1564,1765,1844,1868` (only `filterAudiobooks` survives via a test) | `SharedMobileAudiobooksUi.kt:812,879,1055,1116,1356,1405,1458,1820,2425` | ~700 lines of superseded twins; deleting them is behavior-neutral. |
| SU-17 | Shared iOS background-sync policy unused | — | `IosBackgroundSyncScheduler.kt:23-74`, `SharedBackgroundSyncPolicy.kt:126-160` (no callers) | Wiring Swift's BG shell to it would surface SY-8 instead of leaving it silent. |
| SU-18 | PDF available-tool set (`isPdfReaderToolAvailable`) | `PdfPreferences.kt:108-112` | `SharedMobilePdfReaderScreen.kt:5977+` (`SharedMobilePdfAvailableTools`) | Android predicates both visibility and the Pro gate here; iOS hardcodes a set that includes the gated tool (PD-2). |

## Checked and at parity (spot list)

Not findings, recorded so future audits don't redo the work: external URL opening
(`CustomTabsIntent` vs `SFSafariViewController`); background sync backoff/one-shot policy
(`IosBackgroundSync.swift:4-23`); clipboard error handling; drawer row model/order
(`MobileAppDrawerModels.kt`); WebKit edit-menu suppression; TTS mini-bar presence on iOS; iOS
reader-session/filter persistence; document type declarations vs intent filters; Pro/paywall
structure and copy (except DC-15); share/save-copy artifact managers; print; annotation export;
OPDS repositories; duplicate-import feedback logic; the Android justify→Left pagination rule
(lives in shared `ContentStylingPolicies.kt` / `SharedMeasuredEpubPaginator`, so iOS is not
exempted by accident); resume-10s-rewind, 5s position persistence, completed=100% at end,
interruption/route-change handling, overlay chapter auto-advance, custom sleep-timer persistence
and voice inheritance in Listen; open-tabs / tab switcher wiring on iOS
(`SharedMobileLibraryScreens.kt:1360-1372`); passage stepping from the in-reader listen bar; the
audiobook import redesign (single Listen-only books, shared model + player on both); Office
imports (`SharedOfficeOxide`).

---

## Deliberate differences — do not "fix" without a product call

Google sign-in / Drive permission absence on iOS · Support row withheld on iOS (App Review 3.1.1) ·
screen-capture protection (Android API only) · "Clear cloud + local data" hidden until a CloudKit
zone reset exists · comic panel / bubble diagnostics debug-only · ogg/opus import rejected on iOS ·
Pen Playground debug-only · PDF default system-UI mode · per-clip media-overlay items on iOS
(needs an iOS sample of the Android word-drop before converging) · iPhone Duo layout ·
Apple Pencil eraser shortcut.

## Fixed since 2026-12-10

Shelf delete removes from the shelf (LB-1) · cloud read-aloud speed/pitch with overlay sliders
(TT-3/TT-4) · cloud prefetch keyed by chunk, not position (TT-15) · device read-aloud arbitrated
against the audiobook (TT-16) · per-chunk retry budget before a cloud session gives up (TT-2).

Small UI/logic divergences found in a follow-up sweep (Android as benchmark): page-edit banners
(PD-13) · PDF TOC search + "Locate" ancestor expansion (PD-5/PD-6) · PDF drawer/annotation/settings
localization (PD-12) · EPUB chrome + library search-row localization · scrub-bubble label now
Android's `page_of_format` copy · Android's Gemini catalog built from shared `ReaderCloudTtsVoices`
(SU-3: "Warn" vs "Warm") · speaker-id normalization shared (TT-14) · Listen seeds its first session
from the reader's speed/pitch (AU-11, partial) · AI-settings save banner reads "Key saved."

Two things deliberately **not** changed: iOS's "24 000"-style number grouping (cosmetic, dozens of
sites — needs a product call before a sweeping change), and Listen's hardcoded English error strings
("This chapter has no narration audio"), which Android hardcodes identically.

## Fixed since 2026-10-18

DOC/PPTX open gate · cover editor in Book Info · Drive→CloudKit folder sync and cloud-root
remove/delete · OPDS download-to-folder duplicate · Listen cloud engine, remote commands and
now-playing · lock-screen and in-app skip intervals both 30 s · Listen rate decoupled from the
reader's stored rate · reflow password pass-through · audiobook taps no longer error on the home
grid · EPUB reflow callbacks wired in the shared chrome · PDF overflow menu shared.

## Suggested order

1. LB-1 (shelf delete), TT-3/TT-4 (cloud speed), TT-15 (prefetch key), TT-16 (arbitration), TT-2 (retry).
2. AI-14 + AI-1 (one server-client contract for chapter text and streaming).
3. PD-2 (OCR Pro gate), LB-12 (remove sync data), LB-16 (Sync Meta) — one-liners.
4. TT-1 (lock-screen for the reader's cloud engine), TT-9 (resume precision).
5. Cosmetic sweep: the hardcoded English literals (DC-12, EP-12/13/16, PD-12, SH-10/11).

## Status log

- **2026-12-10** — Audit refreshed at `ccd08dd99`. October items re-verified; fixes recorded above.
- **2026-12-11** — P0 batch landed: LB-1, TT-3/TT-4, TT-15, TT-16, TT-2. Compiles on iOS (device +
  simulator) and both Android variants; shared desktop suite green except three pre-existing
  failures (`PdfOcrGateTest` ×2, `SharedEpubPaginationCacheTest` ×1) that also fail on the
  untouched tree.
