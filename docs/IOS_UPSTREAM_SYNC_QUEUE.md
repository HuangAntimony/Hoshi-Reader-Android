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

### 1. Drive attachment and deletion records

Status: Open

**Commits** `8fbfefb`, `3b4ffa3`

**Dependency and value** Independent of shelf presentation. The attach decision controls whether two libraries can merge without a prompt.

**iOS behavior** Live shelves count as local library data. Attaching without a prompt drops old deletion records before the first merge. An archive with only deleted sessions does not count as live statistics.

**Android current gap** `SyncStorage.hasData` skips live named shelves. `GoogleDriveSyncManager.loadLayout` can bind a new root without calling the cleanup already used by `attach(Device)`. With sync disabled, `SyncStorage.deleteBook` retains tombstone-only statistics archives for books that have never been attached.

**Suggested slice** Recognize a shelves-only library during attach, apply existing deletion-record cleanup on the prompt-free first attachment, and make the never-attached deletion path distinguish live sessions and completion data from obsolete records.

**Validation** Extend `GoogleDriveSyncManagerTest` and `SyncStorageTest` with shelves-only conflicts, prompt-free attachment, same-root resumption, and deletion with live sessions, completion dates or only tombstones. Check both local sidecars and published state.

### 2. EPUB metadata, navigation labels and TTU import

Status: Open

**Commits** `ffe77b1`, `961bcfe`, `83f0ca5`, `2d5968f`

**Dependency and value** Independent import and parsing fixes. Incorrect metadata can hide an imported book or affect navigation and narration.

**iOS behavior** Nav labels read nested text and omit ruby annotations. EPUB XML accepts leading whitespace. TTU import can recover an incomplete destination without metadata. An explicitly tagged author takes precedence over another creator.

**Android current gap** The `hoshiepub` rbook nav parser collects nested text including `rt` and `rp`, and `EpubBook::author` takes the first creator. Native EPUB parsing tolerates the whitespace, but `EpubBookParser.readGuideTocHrefs` passes raw container and OPF XML to JAXP and loses EPUB 2 guide classification on parse failure. `TtuBookDataConverter.importBookData` returns a synthetic entry for a nonempty destination missing `metadata.json` without building the EPUB.

**Suggested slice** Recover the TTU destination through the staged import path. Update EPUB label extraction, author role preference and guide parsing at their respective boundaries.

**Validation** Use `TtuBookDataConverterTest`, `EpubBookParserTest` and the native parser fixtures. Cover an orphan destination, an existing valid book, nested span/ruby labels, EPUB 2 guide declarations after whitespace, and EPUB 2/3 creator lists with an illustrator before the author.

### 3. Dictionary result consistency and WebView recovery

Status: Open

**Commits** `62ee37c`, `4bbe749`, `2d71a00`

**Dependency and value** Keep result identity and content together through redirects and retained-host replacement. Applies to frequent Dictionary and popup operations.

**iOS behavior** Entries are prepared once per lookup. Redirects can start while lower sections are rendering, with initial entries delivered alongside the replacement. The Dictionary WebView reloads after its renderer terminates.

**Android current gap** `DictionarySearchIframe.kt::dictionarySearchResultsContentKey` reserializes entries on frame payload updates. In `popup/popup.js`, an old render can fetch a lower entry from the new native list while a redirect is pending. `ReaderLookupPopupBridge` identifies the fetch by popup and index, so Back can restore a mixed result. `DictionarySearchSession` retains a WebView whose `LookupPopupIframeWebViewClient` has no renderer-exit recovery.

**Suggested slice** Scope result identity and entry requests to the lookup that owns them. Publish redirects with their initial entries, then restore active Dictionary content into a replacement WebView on renderer exit and reconcile its popup history.

**Validation** Extend `popup.test.mjs` with a deferred old fetch, redirect and Back. Check stable serialization counts through geometry updates. Force renderer termination on a disposable device and verify recovery in the visible Dictionary and after returning to a retained tab.

### 4. AnkiConnect offline mining

Status: Open

**Commits** `3faf24c`

**Dependency and value** Independent of Anki sync servers. This allows users to mine while the configured AnkiConnect host is unreachable.

**iOS behavior** Mining saves a durable queue entry and its media. Pending cards participate in duplicate checks. The queue offers per-card errors, removal and Send Now, and retries when the configured host becomes reachable.

**Android current gap** `AnkiUiState.popupSettings` gates mining on live AnkiConnect reachability. `AnkiRepository.mineEntry` checks availability, uploads media and calls `AnkiConnectBackend.addNote` in the same attempt. It has no durable note/media queue, send controls or pending duplicate source.

**Suggested slice** Persist the rendered note, destination and task-owned media together for AnkiConnect. Route foreground and manual retries through the same sender and handle profile or endpoint changes, duplicate responses and ambiguous send failures.

**Validation** Extend `AnkiRepositoryTest`, `AnkiConnectBackendTest` and popup state tests. Exercise offline mining, process restart, reconnect, mixed success and retry, endpoint changes, removal and media lifetime.

### 5. Bookshelf sorting, selection and bulk storage actions

Status: Open

**Commits** `09db21b`, `04369d3`, `152623a`, `99fe470`, `4e12893`

**Dependency and value** Extend existing shelf and reading-state operations. Reuse sync deletion semantics for any bulk action that changes local files.

**iOS behavior** Users can reverse automatic sorting. Books with a saved manual position stay first in that order, followed by books in automatic order. Unselected covers dim in both grid and list during selection. The detail view closes after losing its last displayed book. Bulk Delete can remove local copies only, and bulk Mark Read can also remove eligible EPUB files.

**Android current gap** `BookshelfSettings`, `BookshelfHomeControls` and `BookshelfViewModel.sortedBooks` have fixed sort directions. `BookshelfView` keeps a still-existing empty shelf open after edits. `BookGridCell`, `BookshelfBookCell` and `BookSpineArtwork.BookSpine` show selection without dimming unselected artwork. Only the single-book confirmation offers Delete Local, and `CompletionDateDialog` and `BookshelfViewModel.markSelectedBooks` restrict optional EPUB removal to a single book.

**Suggested slice** Add the missing presentation and sort options while honoring manual order and keeping empty named shelves available for imports. Offer the two bulk file operations using their existing single-book eligibility and storage paths.

**Validation** Extend bookshelf model and UI fixtures for reversed sorting with manual order and unknown dates, last-book move/delete, and unselected artwork dimming in every layout. Exercise mixed local, cloud-only and ineligible selections and verify remote references, completion and statistics after each action.

### 6. Reader scrubbing, history and scroll gestures

Status: Open

**Commits** `09db21b`, `108c016`, `715775b`, `7824d9a`

**Dependency and value** Use the existing position index and history. Scrubbing and navigation affect all reading modes.

**iOS behavior** A scrubber previews the chapter and position while dragging and records one jump on release. It reverses direction for vertical text. Always-visible progress can appear at the top. A manual page turn clears forward history, and a scroll pan cannot also trigger a tap.

**Android current gap** `ReaderGoToSheet` exposes a numeric character jump but no drag preview. `ReaderAppearanceView.readerAppearanceShowsProgressPosition` hides position selection for always-visible progress, which `ReaderChrome.readerBottomSafeProgressText` pins to the bottom. `ReaderWebViewStateHolder.clearForwardHistoryAfterManualMovement` keeps forward history when back history also exists. `ContinuousScrollTouchListener` can dispatch a tap when a drag crossed the threshold and returned near its start before release.

**Suggested slice** Build the scrubber from the current TOC and `ReaderPageIndex` with history applied on release. Honor selected progress placement and align the forward-history and scroll gesture rules.

**Validation** Extend `ReaderWebViewStateHolderTest` and Reader navigation and layout fixtures. Verify drag preview/cancel/release in both writing directions, back and forward after manual turns, top progress in focus mode, and a drag that returns to its start.

### 7. Reader spreads and illustration placement

Status: Open

**Commits** `09db21b`, `3e03eed`

**Dependency and value** This establishes visible page geometry for wide displays and foldables. Isolated-image centering can land before spread-specific placement.

**iOS behavior** Paginated reading can show two pages with a center gap, spread turns and separate progress labels. A lone image centers within its page. Wide images can span both sides, and portrait images from adjacent spine items can form a pair.

**Android current gap** `ReaderChapterWebView.readerViewportCssLayout`, `reader/reader-paginated.js` and `ReaderPageIndex` use one viewport/page and have no spread or hinge geometry. `reader/reader-media-semantics.js::setupReaderImages` and `reader/reader.css` scale illustrations but do not assign physical-page bounds to isolated images or group facing illustrations. `LookupPopupLayout` has viewport bounds only, with no hinge exclusion.

**Suggested slice** Establish page bounds, direction, hinge-aware popup constraints and measurement identity. Add isolated, wide and paired illustration layouts using the EPUB image facts and existing position model.

**Validation** Use the Reader pagination and viewport fixtures and a wide/foldable device. Check LTR, RTL and vertical writing, seams, fold changes on resume, first/last pages, image ordering, popup occlusion, page counts and bookmark restore.

### 8. Reader image gallery

Status: Open

**Commits** `97b33ea`

**Dependency and value** Independent of spread layout. Use the existing image viewer and gallery index.

**iOS behavior** The gallery pages through full images, tracks the current thumbnail and image count, and returns to the same image after closing fullscreen. Opening from the reading page leaves Reader in focus mode.

**Android current gap** `ReaderGalleryTab` is a vertical list. `ReaderWebView.openFullscreenImage` opens a standalone viewer and the gallery path dismisses Go To first. There is no shared selected-image position or count, and opening from the page does not set focus mode.

**Suggested slice** Add a gallery position shared by paging, thumbnails and the fullscreen viewer. Preserve the existing zoom, status bar and image resource behavior.

**Validation** Verify navigation and thumbnail selection on a multi-image EPUB, fullscreen back and focus state, rotation, zoom, and switching between gallery and page entry points.

### 9. Sasayaki highlight persistence and appearance

Status: Open

**Commits** `9ae0d20`, `6ee15df`

**Dependency and value** Applicable to normal Reader reloads and appearance changes. Follow the narration renderer restrictions in [ARCHITECTURE.md](ARCHITECTURE.md#prohibited-narration-highlighting-changes).

**iOS behavior** Reader reapplies the active cue after a reload. Underline is an alternative highlight style with separate light/dark colors and thickness.

**Android current gap** `ReaderWebView` recovers the Sasayaki cue after renderer termination, but its ordinary `onRestoreCompleted` path does not passively repaint an unchanged paused cue after a style or viewport reload. `SasayakiSettings` and `ReaderSasayakiColors` expose text/background colors, with no configurable underline style.

**Suggested slice** Restore the active cue without seeking or restarting playback. Add the underline through the existing inline narration renderer and settings.

**Validation** Check paused and playing cue restore after font, margin and direction changes. Verify light, dark, E-ink, ruby and vertical glyph rendering with painted WebView evidence.

### 10. Sasayaki timing and media controls

Status: Open

**Commits** `7168179`, `0d77652`, `e74cd74`

**Dependency and value** Use the existing playback service, audio metadata parser and aligner. Each behavior can be validated independently.

**iOS behavior** System media controls show the current chapter, preferring embedded audio chapters and falling back to the cue's EPUB chapter. Image holds can start just before the next cue and resume at its start if playback overshot. Chapter probes reject ambiguous repeated openings.

**Android current gap** `SasayakiPlaybackServiceRuntime` publishes the book and current sentence. The chapter metadata parsed by `SasayakiAudioRepository` is used in the Reader sheet only. `SasayakiPlaybackEventCoordinator.updateCue` detects image-hold targets when the next cue has arrived, and `SasayakiPlaybackController.resumeAfterAutoPageHold` resumes without correcting overshoot. `NakuruTranscriptAligner` can still accept a later exact match for a repeated opening when sequential anchors give insufficient evidence.

**Suggested slice** Feed chapter titles into the media session, add image-hold look-ahead and seek correction, and guard the ambiguous opening probe while preserving existing long lead-in handling.

**Validation** Use `SasayakiAudioRepositoryTest`, `ReaderPlaybackPresentationTest` and `NakuruTranscriptAlignerTest`. Cover embedded and TOC fallback titles, seeks, early/late image holds across chapters, and repeated openings with and without reliable anchors.

### 11. Reading statistics detail and completed-book tracking

Status: Open

**Commits** `09db21b`, `2a4cf23`, `1c6ac11`

**Dependency and value** Independent of Reader spreads. Use existing completion states and statistics-day logic.

**iOS behavior** On wide windows, Daily Goal and the reading dashboard show side by side. Session editing groups sessions by the configured statistics day, with newest entries first. Completed books suppress automatic tracking.

**Android current gap** `StatisticsView` always lays out the dashboard in one column. `StatisticsBookView` shows a single oldest-first session list. `ReaderWebView` autostarts on book open and page turn without checking completion.

**Suggested slice** Add the wide dashboard layout and date-grouped session editing with stable IDs. Gate both automatic triggers on completion and continue to allow manual tracking.

**Validation** Extend statistics and Reader tracker fixtures for custom reset boundaries, tied timestamps and editing/deleting by ID. Verify both autostart settings with read/unread books and exercise the wide and narrow dashboard on-device.

### 12. Reader paragraph alignment and adaptive panels

Status: Open

**Commits** `cd0b514`, `10a0d7b`

**Dependency and value** Independent appearance controls. Paragraph alignment affects page layout and page-count identity.

**iOS behavior** Paragraph text can opt into inline centering. Appearance, contents and Sasayaki panels use more of the available height on tablets.

**Android current gap** `ReaderContentStyles` always centers paragraph fragments inline, and `ReaderAppearanceView` has no toggle. `ReaderSheetChrome.readerPanelHeight` always returns 70% of container height for these panels.

**Suggested slice** Expose inline centering in paragraph settings and include it in layout identity while retaining block-axis centering. Size panels for the available window and orientation.

**Validation** Use `ReaderParagraphWebViewTest` for both settings, writing directions, continuation pages and restore. Check Appearance, Go To and Sasayaki in compact and wide windows, including short E-ink panels.

### 13. Dictionary search history and Yomitan colors

Status: Open

**Commits** `d7bdfdc`, `b6b6a6d`

**Dependency and value** Independent of the popup transport. Use the existing history store and semantic theme.

**iOS behavior** Search history records dates, displays day sections and retains up to 1,000 terms. Dictionary CSS can use seven additional Yomitan color variables in light and dark themes.

**Android current gap** `DictionaryLookupHistoryRepository` stores an undated `List<String>` capped at 100, and `DictionaryLookupHistoryView` has a flat list. `popup/popup-theme.css` omits the accent, link, headword reading, light/medium border, dictionary tag and active danger-button variables.

**Suggested slice** Migrate existing search entries without assigning them fictional dates, preserving the Android history submission rules and delete action. Map the added variables to the current Android palettes.

**Validation** Extend `DictionaryLookupHistoryRepositoryTest`, `DictionaryLookupHistoryViewTest` and `LookupPopupThemeWebViewTest`. Verify migration, deduplication, day grouping, deletion and rendered dictionary CSS in light, dark and E-ink.

### 14. Japanese lookup rules

Status: Open

**Commits** `a2b0199`

**Dependency and value** Independent of popup presentation. The current Android bridge owns multilingual lookup.

**iOS behavior** The engine recognizes more historical kana and Japanese emphatic negative forms.

**Android current gap** The pinned `hoshidicts-kotlin-bridge` Japanese `src/language/ja/deinflector.cpp` lacks the upstream historical kana and `-やしない`/`-やしません` rules.

**Suggested slice** Port the missing Japanese rules through the current bridge.

**Validation** Verify matched terms, consumed UTF-16 spans and deinflection traces with `DictionaryLanguagesNativeTest`.

### 15. Anki field templates

Status: Open

**Commits** `ebb85c7`, `b087375`

**Dependency and value** Independent of either Anki queue or sync server. Add the same field behavior to both current mining backends.

**iOS behavior** `{furigana}` exports HTML ruby markup. A configurable fallback fills `{popup-selection-text}` when the popup selection is empty.

**Android current gap** `popup/popup.js` supplies `furiganaPlain` only, and `AnkiMiningPayload` and `AnkiHandlebarRenderer` also recognize only the plain variant. `AnkiSettings` and `AnkiView` expose a selected glossary fallback, while `{popup-selection-text}` renders the raw selection alone.

**Suggested slice** Reuse popup furigana segmentation for escaped ruby markup and add a persisted popup selection fallback with recursion protection. Keep rendered field, tag and duplicate-preview inputs consistent.

**Validation** Extend `AnkiHandlebarRendererTest`, settings migration and popup mining fixtures. Cover mixed kana/ruby, HTML escaping, real and empty selections, and fallback cycles.

### 16. Paginated page-turn animations

Status: Open

**Commits** `3e03eed`, `333549b`

**Dependency and value** Use the page and spread geometry from slice 7 before adding transitions that animate both layouts.

**iOS behavior** Paginated reading offers optional Curl and Card effects with adjacent page snapshots, including across chapters.

**Android current gap** `ReaderWebView.navigateReaderPage` and `ReaderPaginationScripts` jump to the page or chapter directly. `ReaderSettings` has no animation option or adjacent-page presentation.

**Suggested slice** Add optional animation around settled navigation while keeping one committed Reader position. Respect reduced motion and E-ink settings.

**Validation** Use real WebView paint evidence for gestures, cancellation, chapter boundaries, single pages and spreads, and verify progress persistence and selection after animation.

### 17. Anki collection snapshots and sync-server media

Status: Open

**Commits** `a1297ae`, `0660cba`

**Dependency and value** Optional Anki workflow, independent of the AnkiConnect queue. Existing Android clients already have direct duplicate checks and media upload.

**iOS behavior** An imported `.colpkg` or a configured sync server provides a local collection snapshot for duplicate checks. A sync server also accepts queued media for mined cards. An incompatible endpoint shows an invalid-response error.

**Android current gap** `AnkiRepository` routes duplicate checks to `AnkiDroidBackendAdapter` or `AnkiConnectBackend`. `AnkiConnectBackend.storeMediaFile` sends to the AnkiConnect endpoint. `AnkiView` and the backend layer lack collection snapshot import, an Anki sync protocol client and a sync-server media workflow.

**Suggested slice** Add a read-only snapshot duplicate source first, then optional authenticated snapshot updates and sync-server media delivery with independent account and queue state.

**Validation** Test collection imports, scoped duplicate lookups, invalid endpoint responses, credential changes and resumable media with generated collections and a test server.

## Open Commit Inventory

| Slice | Open commits | Remaining Android behavior |
| --- | --- | --- |
| 1 | `8fbfefb`, `3b4ffa3` | Detect shelves-only libraries, clean tombstones on prompt-free attach, and classify tombstone-only unattached archives. |
| 2 | `ffe77b1`, `961bcfe`, `83f0ca5`, `2d5968f` | Omit ruby annotations in nav, tolerate whitespace in guide XML, recover incomplete TTU destinations, and prefer the tagged author. |
| 3 | `62ee37c`, `4bbe749`, `2d71a00` | Avoid duplicate result serialization, keep Back consistent mid-redirect, and recover terminated Dictionary WebViews. |
| 4 | `3faf24c` | Persist and retry AnkiConnect notes and media offline. |
| 5 | `09db21b`, `04369d3`, `152623a`, `99fe470`, `4e12893` | Reverse automatic sort, close a shelf emptied by edits, dim unselected covers, and offer bulk local deletion and EPUB removal. |
| 6 | `09db21b`, `108c016`, `715775b`, `7824d9a` | Top always-visible progress, scroll/tap exclusion, scrubber preview, and forward-history clearing. |
| 7 | `09db21b`, `3e03eed` | Wide spreads, hinge-aware popup placement and physical-page illustration layout. |
| 8 | `97b33ea` | Paged gallery with retained image and thumbnail state, and reader focus after image viewing. |
| 9 | `9ae0d20`, `6ee15df` | Repaint unchanged Sasayaki cues after regular reloads and offer underline styling. |
| 10 | `7168179`, `0d77652`, `e74cd74` | Media chapter titles, image-hold cue timing, and ambiguous opening probe handling. |
| 11 | `09db21b`, `2a4cf23`, `1c6ac11` | Wide dashboard, newest-first session days, and completed-book autostart suppression. |
| 12 | `cd0b514`, `10a0d7b` | Adaptive Reader panels and optional inline paragraph centering. |
| 13 | `d7bdfdc`, `b6b6a6d` | Dated search history and missing Yomitan theme variables. |
| 14 | `a2b0199` | Additional historical kana and Japanese negative deinflections. |
| 15 | `ebb85c7`, `b087375` | Ruby HTML field and configurable popup-selection fallback. |
| 16 | `3e03eed`, `333549b` | Optional Curl/Card visual transitions using adjacent pages. |
| 17 | `a1297ae`, `0660cba` | Anki snapshot duplicate checks and optional sync-server updates and media. |

## Suggested Implementation Order

1. Address the data and recovery paths in slices 1–3.
2. Prioritize offline mining and everyday Bookshelf and Reader interactions in slices 4–8.
3. Follow with Sasayaki, statistics, Reader appearance, dictionary and template work in slices 9–15.
4. Build the visual page turns in slice 16 after slice 7. Keep optional Anki sync-server integration in slice 17 independent of slice 4.

## Covered Or No Android Action

| Upstream changes | Covered behavior or Android decision |
| --- | --- |
| `09db21b`, `58103a1` | `BookshelfView` and `BookshelfViewModel` already support grid/list layouts, shelf context actions, manual ordering and a shared selection across shelves, verified by `BookshelfHomeTest`. Android keeps named empty shelves available as destinations. |
| `37603b3`, `1e6d318`, `98c14cf` | These change iPhone Duo collection offset, snapshot and edge effects. Android uses Compose shelf state and its own system bar handling. |
| `941c6fd` | `BookCover3D` already scales artwork, binding and shadow as a unit. The iOS pixel and material adjustments are platform-specific. |
| `ad4e277`, `ef35cbc`, `d2fb850`, `2f38030` | `BookRepository`, `BookshelfHomeContent` and `SyncStorage` handle cloud-only reading state, dated completion, Completed membership and EPUB removal guards. `bookshelfSections` excludes marked-read books from Reading, and `BookGridCell` already shows the iOS grid completion badge. iOS `BookRow` displays progress and uses its checkmark for selection. |
| `ffe77b1`, `961bcfe`, `cc24553` | `EpubBookParser` already handles SVG covers and XHTML fallback spines, and native manifest/NCX parsing tolerates leading whitespace. `ReaderWebViewStateHolder` and `ReaderPageIndex` identify chapter positions by index, which avoids the iOS snapshot URL mismatch. |
| `71d204d`, `e64cc90`, `83f0ca5` | `GoogleDriveSyncManager` builds book facts in private download scratch space and `BookRepository.saveProcessedBookInfo` resolves the bookmark by character count. `EpubBookParser` rejects incomplete cached facts. The normal book deletion path prepares its sync record and `BookStatisticsStore` can read missing metadata. |
| `5851b83` | `BookContextMenu` offers Download for available cloud EPUBs. Android opens Sasayaki matching from a loaded Reader, so cloud-only shelf rows cannot launch the match flow. |
| `022f2ad`, `0fc4685`, `3b4ffa3` | `GoogleDriveSyncManager` preserves the library association on same-root reauthorization and the OAuth paths retain credentials across transient failures. `SyncQueueView` and sync settings show activity during change checks. Existing device-replacement cleanup already removes shelf-order tombstones. |
| `bd2c978` | `ReaderStatisticsTracker.update` starts a new session after crossing the configured reset boundary and persists the completed session. |
| `108c016`, `9638865`, `ed09c77`, `22333aa`, `9e84701` | Android has no UIKit host crossfade, uses full-width bottom chrome, and loads chapter WebViews only after measuring the viewport. The web root uses the reader theme instead of publisher root colors. Reader page measurement follows the started lifecycle. The iOS background host resizing workaround concerns its fold layout. |
| `c9d170b`, `0a56088` | `ReaderContentStyles` centers paragraph fragments in the measured viewport, verified by `ReaderParagraphWebViewTest`. The scrubber overlay and hit-test adjustment is specific to iOS 18. |
| `9ae0d20`, `e7f9dcf` | `ReaderWebView` restores the cue on renderer recreation. Sasayaki settings and resource controls already describe and offer transcription and subtitle matching in the Android Reader. |
| `2014698`, `259dfdc`, `4fd9b01`, `94afa31`, `09d8b60` | Android's iframe host stages first entry and progressive glossary rendering, prewarms the reusable frame and renders popup content separately. `popup.js` toggles an existing glossary section without replacing it when lower entries arrive. The exact iOS frame budget and pool behavior need no port to this host. |
| `ccd71fc`, `d68f1e2`, `7feff96` | `LookupPopupLayout` clamps height, `LookupPopupStack` opens a nested popup only on a hit, and `shared/selection.js::findParagraph` already bounds selections within list items. |
| `d7bdfdc`, `185bcf5` | `DictionaryLookupHistoryRepository` already records original submissions and supports individual deletion, which the history view exposes directly. `DictionarySearchViewModel` propagates source offsets and `AnkiHandlebarRenderer.clozeParts` verifies them before falling back to text search. |
| `fc5fc58`, `0dd8185`, `fdf0a95` | The width threshold belongs to the previously excluded two-column popup redesign. Android uses its existing popup navigation and transitions. |
| `98ecb20`, `a2b0199`, `261ebb1`, `d37dc95` | The Android bridge already includes the earlier native revision. The later CLI fix has no app entry point. The iOS in-place database option was reverted. `LocalAudioRepository` has Android copy and SAF link paths. |
| `6d5ac68` | `LocalAudioResolver` already ranks an exact nonempty reading ahead of a same-source NULL-reading candidate for the same spelling, as checked by `AudioSourceResolverTest`. |
| `a084728`, `855bbe5`, `23c50af`, `0106bae`, `3537a56`, `8a2bac8` | Android settings migration recognizes the current card-format schema. `AnkiView` and `AnkiConnectView` expose formats and force-sync settings while disconnected and display connection errors. AnkiDroid and AnkiConnect browse the live collection with the scoped query, which includes unsynced notes. The iOS settings wording, local-network permissions and issue badges have no additional Android behavior to port. |
| `f8eeb96`, `78ce79f`, `0bbdfc2`, `bd431c8`, `4d476b9`, `330df45`, `c13498a`, `82487db`, `4b2f900`, `836b15e` | iOS documentation, release metadata and the 1.5.0 merge. Android's setup and privacy copy already describe its own integration paths. |
