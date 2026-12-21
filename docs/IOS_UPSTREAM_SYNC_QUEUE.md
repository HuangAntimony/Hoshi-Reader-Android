# iOS Upstream Sync Queue

## Checkpoint

- Source: `reference/Hoshi-Reader-iOS`, upstream `develop`
- Latest checked: `8a2bac802b9b4113730651bca0c75cac11bd0d02`
- Checked on: 2026-12-06

The checked revision matches the current reference pointer. Use it as the start
of the next upstream comparison.

Kotlin paths below are relative to `app/src/main/java/moe/antimony/hoshi/`;
web paths are relative to `app/src/main/assets/hoshi-web/`. Test names identify
their existing JVM, JS or device fixtures. Implementation checks and device-data
protection follow [VALIDATION.md](VALIDATION.md). Confirm Android/Jetpack API
details against official documentation when implementing platform-facing slices.

## Current Queue

### 1. Optional Sasayaki underline

Status: Open

**Commits** `6ee15df`

**Dependency and value** A line can mark the current sentence without filling its background. Follow the narration renderer restrictions in [ARCHITECTURE.md](ARCHITECTURE.md#prohibited-narration-highlighting-changes).

**iOS behavior** Background is the default. Underline has separate light and dark colors and a shared thickness of 0.5–2.5 CSS px (default 1.25).

**Android current gap** In E-ink mode, `reader/reader-sasayaki.js` supplies ruby-aware bounds to `popup/reader-popup-host.js`, which already draws a fixed 1.5 CSS px line below horizontal text or to the right of vertical text. Outside E-ink mode, audiobook and TTS highlighting share text and background colors with no underline option.

**Suggested slice** Decide whether to offer underline outside E-ink mode and which controls to share with TTS. Preserve the existing inline cue targets and E-ink overlay.

**Validation** Compare painted WebView frames for both writing directions, ruby, light and dark themes, E-ink, TTS and audiobook playback. Check line placement while scrolling and after reflow. In continuous vertical text, ruby in the first column can extend past the body viewport and put the entire E-ink line outside `applyReaderHighlightClip`.

### 2. Sasayaki image hold timing

Status: Deferred to avoid extra WebView work between sentences.

**Commits** `0d77652`

**Dependency and value** Keep the beginning of a sentence audible after an illustration without adding a second layout query for ordinary cues.

**iOS behavior** During a gap, the player looks up the first image between matched sentences up to 150 ms before the next cue. After the hold it seeks back if playback passed the cue start.

**Android current gap** `SasayakiPlaybackEventCoordinator.updateCue` dispatches the cue when it arrives. `ReaderPlaybackPresentation` visits media stops in the rendered pages, including multiple illustrations across chapters. `SasayakiPlaybackController.resumeAfterAutoPageHold` resumes at the paused position.

**Suggested slice** If revisited, preserve Android's layout-based stops and repeated-image filtering. Android-generated subtitle and transcription matches do not populate the iOS image index.

**Validation** Compare WebView query counts and playback timing on ordinary text and illustrated pages. Cover seeks, manual turns and multiple stops across chapters with `ReaderPlaybackPresentationTest` and device playback.

### 3. Reading statistics detail and completed-book tracking

Status: Open

**Commits** `09db21b`, `2a4cf23`, `1c6ac11`

**Dependency and value** Independent of Reader spreads. Use existing completion states and statistics-day logic.

**iOS behavior** On wide windows, Daily Goal and the reading dashboard show side by side. Session editing groups sessions by the configured statistics day, with newest entries first. Completed books suppress automatic tracking.

**Android current gap** `StatisticsView` always lays out the dashboard in one column. `StatisticsBookView` shows a single oldest-first session list. `ReaderWebView` autostarts on book open and page turn without checking completion.

**Suggested slice** Add the wide dashboard layout and date-grouped session editing with stable IDs. Gate both automatic triggers on completion and continue to allow manual tracking.

**Validation** Extend statistics and Reader tracker fixtures for custom reset boundaries, tied timestamps and editing/deleting by ID. Verify both autostart settings with read/unread books and exercise the wide and narrow dashboard on-device.

### 4. Reader two-page spreads

Status: Deferred until the iOS 2.0.0 reader source is available.

**Commits** `09db21b`, `3e03eed`, `333549b`

**Dependency and value** Review the native iOS layout before choosing how to display facing pages on wide and foldable Android devices.

**iOS behavior** Paginated reading can show two pages with a center gap, spread turns and separate progress labels. Wide images can span both sides, and portrait images from adjacent spine items can form a pair.

**Android current gap** `ReaderChapterWebView.readerViewportCssLayout`, `reader/reader-paginated.js` and `ReaderPageIndex` use one page per viewport. `ReaderPageTurnHost` animates only single pages. The reader does not pair images across spine items or place wide images across a spread. `LookupPopupLayout` has no hinge exclusion.

**Suggested slice** Establish page bounds, direction, hinge-aware popup constraints and measurement identity. Extend Curl and Card to facing pages and use the same bounds for wide and paired illustrations.

**Validation** Use the Reader pagination and viewport fixtures and a wide/foldable device. Check LTR, RTL and vertical writing, seams, fold changes on resume, first/last pages, image ordering, popup occlusion, page counts and bookmark restore. Check painted spreads when completing and cancelling turns across chapter boundaries.

## Open Commit Inventory

| Slice | Open commits | Remaining Android behavior |
| --- | --- | --- |
| 1 | `6ee15df` | Optional underline styling outside E-ink mode. |
| 2 | `0d77652` | Deferred image hold timing and resume correction. |
| 3 | `09db21b`, `2a4cf23`, `1c6ac11` | Wide dashboard, newest-first session days, and completed-book autostart suppression. |
| 4 | `09db21b`, `3e03eed`, `333549b` | Deferred two-page spreads, Curl and Card turns, hinge-aware popups, wide and paired illustrations. |

## Suggested Implementation Order

1. Decide on the optional underline in slice 1. Statistics in slice 3 can proceed independently.
2. Keep slice 2 deferred until early image detection can reuse existing work.
3. Revisit slice 4 once the iOS 2.0.0 reader source is available.

## Covered Or No Android Action

| Upstream changes | Covered behavior or Android decision |
| --- | --- |
| `7168179` | Android keeps the current sentence in the media card's artist field through `readingMediaMetadata`. Chapter titles remain in the audiobook panel. |
| `e74cd74` | `NakuruTranscriptAligner` accepts a repeated opening as the starting point only when a sequential match confirms the offset. `NakuruTranscriptAlignerTest` covers short front matter and long spoken introductions. |
| `cd0b514` | `ReaderBottomPanel` skips half height in short windows. Contents always opens fully expanded. Appearance and Sasayaki retain Material's half-height stop in taller windows. |
| `3e03eed`, `333549b` | `ReaderPageTurnHost` and `reader/reader-paginated.js` support optional single-page Curl and Card turns within and across chapters, verified by `ReaderPageTurnWebViewTest`. Spread turns remain in slice 4. |
| `3e03eed` | `reader-paginated.js::centerIsolatedIllustrations` centers an illustration alone on its page in both writing directions. `EpubImageFallbackDeviceTest` and `ReaderViewportWebViewTest` cover mixed pages, taps and painting. |
| `97b33ea` | `ReaderGalleryTab` shares paging, count and thumbnail selection. `ReaderFullscreenImageOverlay` keeps Contents open underneath, and `ReaderWebViewStateHolder` enters focus mode for images opened from the page. |
| `09db21b`, `108c016`, `715775b`, `7824d9a` | `ReaderScrubber` previews TOC positions and commits one jump on release. Reader chrome honors top or bottom progress in focus mode. `ReaderWebViewStateHolder` clears forward history after movement, and `ContinuousScrollTouchListener` excludes taps after a pan. |
| `ebb85c7`, `b087375` | `popup.js` exports escaped ruby alongside bracketed readings. `AnkiHandlebarRenderer` resolves the profile’s popup text fallback for fields, tags and duplicate previews on both backends. |
| `3faf24c` | `AnkiConnectQueue` persists rendered notes and their media. `AnkiRepository` drains the queue in the foreground and combines pending and remote duplicate checks. The queue opens from Anki settings. |
| `a1297ae` | Skip collection snapshots for duplicate checks. `AnkiRepository` checks the active backend and pending notes. Offline AnkiConnect checks cover only queued notes. |
| `a1297ae`, `0660cba` | Defer standalone sync-server media uploads. At this revision, `AnkiManager.addNote` still requires AnkiMobile or AnkiConnect. Revisit authentication, media and retries together when upstream includes the direct note creation and offline queue described for iOS 2.0.0 (1). |
| `09db21b`, `58103a1` | `BookshelfView` and `BookshelfViewModel` already support grid/list layouts, shelf context actions, manual ordering and a shared selection across shelves, verified by `BookshelfHomeTest`. Android keeps named empty shelves available as destinations. |
| `09db21b`, `04369d3`, `152623a`, `99fe470`, `4e12893` | `BookshelfSettings` reverses automatic sorting while preserving manual shelf order and series volume order. `BookshelfView` closes a shelf detail when its last book leaves and dims unselected artwork. `BookshelfViewModel` applies bulk local-only deletion and optional EPUB removal through the guarded `SyncStorage` paths. |
| `37603b3`, `1e6d318`, `98c14cf` | These change iPhone Duo collection offset, snapshot and edge effects. Android uses Compose shelf state and its own system bar handling. |
| `941c6fd` | `BookCover3D` already scales artwork, binding and shadow as a unit. The iOS pixel and material adjustments are platform-specific. |
| `ad4e277`, `ef35cbc`, `d2fb850`, `2f38030` | `BookRepository`, `BookshelfHomeContent` and `SyncStorage` handle cloud-only reading state, dated completion, Completed membership and EPUB removal guards. `bookshelfSections` excludes marked-read books from Reading, and `BookGridCell` already shows the iOS grid completion badge. iOS `BookRow` displays progress and uses its checkmark for selection. |
| `ffe77b1`, `961bcfe` | `hoshiepub` omits ruby annotations from EPUB 3 nav labels. `EpubBookParser` reads EPUB 2 guide declarations after leading XML whitespace. SVG covers, XHTML fallback spines and whitespace in native manifest/NCX parsing were already supported. |
| `cc24553` | `ReaderWebViewStateHolder` and `ReaderPageIndex` identify chapter positions by index, which avoids the iOS snapshot URL mismatch. |
| `2d5968f` | `EpubBook::author` prefers the first creator tagged `aut` in EPUB 2 or 3 and falls back to the first creator. Import and one-time missing-author recovery share this rule. |
| `71d204d`, `e64cc90`, `83f0ca5` | `GoogleDriveSyncManager` builds book facts in private download scratch space and `BookRepository.saveProcessedBookInfo` resolves the bookmark by character count. `EpubBookParser` rejects incomplete cached facts. The normal book deletion path prepares its sync record and `BookStatisticsStore` can read missing metadata. TTU import now stages a validated replacement for incomplete destinations. |
| `5851b83` | `BookContextMenu` offers Download for available cloud EPUBs. Android opens Sasayaki matching from a loaded Reader, so cloud-only shelf rows cannot launch the match flow. |
| `8fbfefb`, `3b4ffa3` | `SyncStorage.hasData` counts live named shelves. Before prompt-free first attachment, `GoogleDriveSyncManager.loadLayout` clears old deletion records, including shelf orders. Unattached offline book deletion discards session tombstones when there are no live sessions or completion data. |
| `022f2ad`, `0fc4685` | `GoogleDriveSyncManager` preserves the library association on same-root reauthorization and the OAuth paths retain credentials across transient failures. `SyncQueueView` and sync settings show activity during change checks. |
| `bd2c978` | `ReaderStatisticsTracker.update` starts a new session after crossing the configured reset boundary and persists the completed session. |
| `108c016`, `9638865`, `ed09c77`, `22333aa`, `9e84701` | Android has no UIKit host crossfade, uses full-width bottom chrome, and loads chapter WebViews only after measuring the viewport. The web root uses the reader theme instead of publisher root colors. Reader page measurement follows the started lifecycle. The iOS background host resizing workaround concerns its fold layout. |
| `c9d170b`, `0a56088`, `10a0d7b` | `ReaderContentStyles` centers paragraph fragments on the block axis. `ReaderAppearanceView` offers optional inline centering, verified in both writing directions by `ReaderParagraphWebViewTest`. The scrubber overlay and hit-test adjustment is specific to iOS 18. |
| `9ae0d20` | `ReaderWebView` repaints an unchanged audiobook cue by its installed ID on ordinary document restore without following it. Pending playback actions and renderer recovery take priority. |
| `e7f9dcf` | Sasayaki settings and resource controls already describe and offer transcription and subtitle matching in the Android Reader. |
| `2014698`, `259dfdc`, `4fd9b01`, `94afa31`, `09d8b60` | Android's iframe host stages first entry and progressive glossary rendering, prewarms the reusable frame and renders popup content separately. `popup.js` toggles an existing glossary section without replacing it when lower entries arrive. The exact iOS frame budget and pool behavior need no port to this host. |
| `62ee37c`, `4bbe749`, `2d71a00` | `DictionarySearchRootContent` memoizes entries on demand. The shared popup bridge stages redirects with the first entry, matches entry reads to the committed result key and takes history counts from the iframe. `DictionarySearchSession` replaces the exited renderer and restores the latest root lookup when the tab is active. |
| `ccd71fc`, `d68f1e2`, `7feff96` | `LookupPopupLayout` clamps height, `LookupPopupStack` opens a nested popup only on a hit, and `shared/selection.js::findParagraph` already bounds selections within list items. |
| `d7bdfdc`, `185bcf5` | `DictionaryLookupHistoryRepository` retains 1,000 distinct submissions. `DictionaryLookupHistoryContent` groups them by local day, separates undated entries and supports individual deletion. `DictionarySearchViewModel` propagates source offsets and `AnkiHandlebarRenderer.clozeParts` verifies them before falling back to text search. |
| `b6b6a6d` | `popup/popup-theme.css` supplies the seven additional Yomitan colors. `LookupPopupThemeWebViewTest` verifies dictionary styles across light, dark and E-ink themes. |
| `fc5fc58`, `0dd8185`, `fdf0a95` | The width threshold belongs to the previously excluded two-column popup redesign. Android uses its existing popup navigation and transitions. |
| `98ecb20`, `a2b0199` | The multilingual bridge includes the upstream Japanese rules for historical kana and emphatic negatives. `DictionaryLanguagesNativeTest` checks matched text, headwords, ordering and traces. The CLI keeps language-specific preprocessing. |
| `261ebb1`, `d37dc95` | The iOS in-place database option was reverted. `LocalAudioRepository` has Android copy and SAF link paths. |
| `6d5ac68` | `LocalAudioResolver` already ranks an exact nonempty reading ahead of a same-source NULL-reading candidate for the same spelling, as checked by `AudioSourceResolverTest`. |
| `a084728`, `855bbe5`, `23c50af`, `0106bae`, `3537a56`, `8a2bac8` | Android settings migration recognizes the current card-format schema. `AnkiView` and `AnkiConnectView` expose formats and force-sync settings while disconnected and display connection errors. AnkiDroid and AnkiConnect browse the live collection with the scoped query, which includes unsynced notes. The iOS settings wording, local-network permissions and issue badges have no additional Android behavior to port. |
| `f8eeb96`, `78ce79f`, `0bbdfc2`, `bd431c8`, `4d476b9`, `330df45`, `c13498a`, `82487db`, `4b2f900`, `836b15e` | iOS documentation, release metadata and the 1.5.0 merge. Android's setup and privacy copy already describe its own integration paths. |
