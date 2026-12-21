# Architecture and Implementation Contracts

Agent entry point for current owners and the constraints their callers must preserve.
For App changes, read the common contracts, then the relevant domain and its code/tests.
Local algorithms, UI specifications and individual regression cases belong there.
Future work belongs in [ARCHITECTURE_REFACTORING.md](ARCHITECTURE_REFACTORING.md);
execution and measurement guidance lives in [VALIDATION.md](VALIDATION.md).

## Find the owner

Kotlin paths below are relative to `app/src/main/java/moe/antimony/hoshi/`.
Web paths are relative to `app/src/main/assets/hoshi-web/`.
Names without an extension are searchable types, not necessarily filenames.

| Task / search terms | Start here | Responsibility |
| --- | --- | --- |
| App startup, dependency injection | `HoshiApplication.kt`, `di/` | Hilt graph, application scope and dispatchers; `HoshiUiDependencies` is a lazy Compose bridge |
| Tabs, back stacks, opening books | `navigation/AppShell.kt`, `navigation/MainShell.kt`, `navigation/MainTabScaffold.kt`, `navigation/AppRoute.kt`, `navigation/ReaderRouteStateHolder.kt` | Route lifetime, per-tab state, book loading and profile activation |
| Settings loading, retry | `features/settings/SettingsDetailScaffold.kt`, `SettingsLoadState` | Readiness gate shared by pages and embedded settings |
| Settings lists | `features/settings/SettingsHome.kt`, `features/settings/SettingsGroup.kt` | Shared segmented rows, navigation indicators and group styling |
| Settings writes, concurrent edits | `features/reader/ReaderSettings.kt`, `features/sasayaki/SasayakiSettings.kt`, `features/tts/TtsRepository.kt` | Field transformations, persistence transactions and profile write targets |
| Profiles, content language | `profiles/ProfileRepository.kt`, `profiles/ProfileActivationService.kt` | Profile metadata, activation and effective language |
| Theme, E-ink, app surfaces | `features/display/`, `ui/theme/HoshiSurfaceRoles.kt`, `webview/HoshiWebView.kt` | Global display policy, native containers and WebView theme integration |
| Manual list ordering | `ui/ReorderableLazyList.kt` | Long-press and handle gestures, insertion preview and edge scrolling for dictionary rows, audio source rows, shelf cards and books |
| Books, import, sidecars | `epub/BookRepository.kt`, `epub/BookModels.kt`, `importing/` | SAF input, packed EPUB storage and iOS-compatible sidecar I/O |
| EPUB parsing, search text, counts | `epub/EpubBookParser.kt`, `epub/ReaderTextFilter.kt`, `app/src/main/rust/hoshiepub/` (repo root) | Rust/UniFFI parser boundary and Kotlin reader models |
| Bookshelf, covers | `features/bookshelf/`, `BookCoverThumbnailStore` | Shelf UI/repository and persistent cover derivatives |
| Reading statistics | `epub/BookStatisticsStore.kt`, `features/statistics/` | Session transactions, archives, aggregation and dashboard state |
| Reader lifecycle, progress, restore | `features/reader/ReaderWebView.kt`, `features/reader/ReaderChapterWebView.kt`, `features/reader/ReaderWebViewStateHolder.kt` | WebView attachment, document generations, navigation and accepted position |
| Reader page turns | `ReaderPageTurnHost`, `ReaderPageTurnTouchListener`, `ReaderPageSheet`, `ReaderPageTurnRenderer`, `ReaderPageSnapshot`, `ReaderChapterPreview` in `features/reader/` | Single-page drag, reversible preview, drawing and handoff to navigation |
| Reader page counts and position labels | `ReaderPageCounter`, `ReaderPageMeasurementCoordinator`, `ReaderPageMeasurementScheduler`, `ReaderPageMeasurer`, `ReaderPageMeasurementResources`, `ReaderPageIndex`, `ReaderPageCountRepository` in `features/reader/` | Reader-scoped measurement, layout cache and character/page conversion |
| Reader commands and resources | `ReaderPaginationScripts.kt`, `ReaderScriptTemplate.kt`, `ReaderWebAssets.kt`, `ReaderWebResourceBridge.kt` in `features/reader/` | Typed commands, asset composition and safe resource loading |
| Reader layout, paragraph mode, highlighting | Web `reader/` (ownership table below) | Mode runtimes and shared text/media semantics |
| Selection, native handles, lookup context | `features/reader/ReaderSelectionBridge.kt`, Web `shared/selection*.js` | Selection state, source offsets and native menu integration |
| Popup stack, history, geometry | `features/reader/ReaderLookupPopupBridge.kt`, Web `popup/reader-popup-host.js`, `popup/popup.js` | Shared iframe lookup host and native service bridge |
| Dictionary import/query | `dictionary/DictionaryRepository.kt`, `dictionary/DictionaryNativeBridge.kt`, `dictionary/DictionaryLookupQueryService.kt` | Native session and repository boundary; algorithms live in the bridge submodule |
| Dictionary UI, updates | `features/dictionary/`, `DictionaryMutationCoordinator` | Retained search session, profile configuration and serialized mutations |
| External lookup, URL scheme | `features/dictionary/DictionaryDeepLinkRequest.kt`, `ProcessTextLookupActivity.kt`, `features/settings/ExternalLookupView.kt` | Build, copy, test and route lookup links, including optional profile selection |
| Lookup submission history | `features/dictionary/DictionaryLookupHistoryRepository.kt` | Global persistent original submissions from Dictionary and external lookup entry points |
| Word audio | `features/audio/LocalAudioRepository.kt`, `LocalAudioSettingsViewModel.kt`, `LocalAudioNativeDatabase.kt`, `features/audio/RemoteWordAudioRepository.kt`, `AudioRequestHandler` | Copy/link binding, reusable read-only SQLite session and ordered candidates shared by playback and Anki |
| Anki cards and media | `features/anki/AnkiRepository.kt`, `features/anki/AnkiBackend.kt` | Backend selection, formats, duplicate checks, export and the durable AnkiConnect queue |
| Hoshi/TTU Drive sync | `features/sync/GoogleDriveSyncManager.kt`, `features/sync/GoogleDriveSyncHandler.kt`, `features/sync/GoogleDriveFileTransfer.kt`, `features/sync/TtuSyncManager.kt`, `SyncStorage` | Provider protocols, state merge and background synchronization |
| Backup, cleanup, cover publishing | `features/backup/`, `features/storage/`, `features/wallpaper/` | Repository-owned archive/cleanup operations and platform output targets |
| Reading media cards | `features/playback/ReadingMediaMetadata.kt`, `ReadingMediaArtworkRepository`, `ReadingMediaArtwork` | Shared title/sentence metadata and playback-owned artwork loading through the book-cover thumbnail store |
| Audiobook playback | `features/sasayaki/SasayakiPlaybackService.kt`, `SasayakiPlaybackController` | Service-owned Media3 player/session and reader cue callbacks |
| Transcription, subtitle matching | `features/sasayaki/SasayakiTranscriptionCoordinator.kt`, `features/sasayaki/SasayakiTranscriptionRepository.kt`, `features/sasayaki/transcription/` | Checkpointed recognition, alignment and verified native resources |
| TTS source text, speech, playback | `features/tts/TtsBookRepository.kt`, `features/tts/TtsAudioRepository.kt`, `TtsEngineRouter`, `TtsPlaybackController`, `TtsPlaybackService` | Source extraction, synthesis/cache, provider adapters and sentence transport |
| [Errors and diagnostics](#errors-and-diagnostics) | `ui/ErrorDetails.kt`, `ui/ErrorDiagnosticEvents.kt`, `features/diagnostics/NonfatalDiagnostics.kt` | Visible error adaptation, original failure events and application-owned persistence |
| WebView debugging, release inspection | `features/diagnostics/WebViewDebuggingSettings.kt`, `features/diagnostics/WebViewDebuggingSetting.kt` | App-local persisted debugging policy and the Diagnostics toggle |
| [Network and credentials](#network-and-credential-boundaries) | `network/PrivateHttpHost.kt`, `features/tts/OnlineTtsTransport.kt`, `TtsCredentialCipher` | Endpoint policy, cancellable transport, secret storage and diagnostic redaction |
| App updates, About | `features/update/`, `.github/workflows/` and `tools/` (repo root) | Stable releases, manual previews, APK downloads and build provenance |

## Common implementation contracts

### App and settings boundaries

- One Android `app` module; Compose/Material 3 UI, Hilt DI, coroutine/Flow state.
  Remaining Compose orchestration is tracked in ARCHITECTURE_REFACTORING.
- Release builds merge app rules from `app/src/release/baselineProfiles/` with
  dependency Baseline Profiles. `core-baseline-prof.txt` marks cold launch and
  initial shelf loading as startup paths, then targets EPUB opening, reader
  navigation and dictionary lookup after startup. `baseline-prof.txt` covers
  opening the reader's shortcut menu and its six panels.
- New dependencies use constructor injection and Hilt modules/qualifiers;
  ViewModels use `@HiltViewModel`, immutable `StateFlow` state and state down /
  events up. `HoshiUiDependencies` resolves the Hilt graph lazily for Compose.
- Repositories own file/database/native/network operations and blocking-work
  dispatcher boundaries. Small global preferences use DataStore behind a
  repository. Persistent scheduled/retryable jobs use WorkManager with Hilt worker injection;
  current workers cover app updates, dictionary updates and Drive sync.
- Books, Dictionary, Statistics and Settings own independent Navigation3 back
  stacks and per-entry ViewModel/saveable stores. `MainShell.kt` hosts one navigation
  bar or rail around the tab stacks. `navigation/MainTab.kt` owns their order
  and `MainShellLayoutSpec` owns the responsive width, height and gutters.
  Compact widths use stacked navigation labels. Medium widths, short windows
  and tabletop posture use a horizontal bottom bar when space permits.
  The collapsed rail needs at least 840 dp of width and 480 dp of height.
  Grid sizing and book sections belong to `BookshelfLayout.kt` and `BookshelfSections.kt`.
  The initial Books entry resolves the default destination once. Opening the
  last book reuses the first local shelf discovery, independent of display order
  and remote listings. A tab action, manual open or external intent dismisses
  the pending default. Restoring the shell preserves that decision.
  Reader routes hide navigation. `BooksSelectionMode` exposes the Books entry's
  live selection flag to the shell. Read it in the same snapshot as the page
  so the bottom bar and its insets change together. Multi-select hides only
  bottom navigation. `LocalBottomBarHeight` exposes the space used by the app's
  bottom bar, excluding the system navigation inset, during the same layout.
  The rail centers its destinations independently of the
  Add action registered by `BooksRailAction`. The shell hides that action
  from the same selection flag.
  Switch the Books scene and navigation visibility together so the outgoing
  page never uses the incoming page's bounds. The bottom bar reserves its
  system navigation inset even while Android is restoring the system bars.
  Switching tabs preserves each stack and shows the page immediately. Only
  the selection indicator animates outside E-ink mode. Navigation items disable
  press ripples in both modes. Reselecting Statistics or Settings pops
  to its existing root. Dictionary requests search focus. Books asks the mounted
  `BooksTab` to close its local shelf, series and search views without resetting
  the overview grid. Back from a search result still restores the query.
  Statistics book records stay on the Statistics stack. Statistics preferences
  and Advanced pages use the Settings stack. Both stacks use `SettingsNavDisplay`
  and `SettingsDetailScaffold`. Dictionary preferences, collapsed dictionaries and CSS use a nested
  Navigation3 stack with the parent dictionary ViewModel. Both hierarchies
  use `SettingsNavDisplay` inside the Settings tab. The main shell hosts blocking
  progress above the page and its navigation bar or rail.
  `RetainedTabContent` keeps the Dictionary WebView, Statistics dashboard and
  Settings overview composed after their first visit. For Statistics and
  Settings, `RetainedRootNavDisplay` renders the decorated root once outside
  `SettingsNavDisplay`. Its matching scene keeps the overview visible during
  short loads. Popping to the root unplaces the outgoing page immediately.
  Only the roots are retained across tab switches. Hidden roots are unplaced
  with lifecycle capped at CREATED. Statistics waits for the first successful
  snapshot (which may be empty) before composing charts and keeps the last
  dashboard visible during refresh. Book records and archive settings observe
  changes at STARTED, so the dashboard can stay visible until the detail page
  is ready, before RESUMED.
  Each main tab stack uses `rememberSaveableStateHolderNavEntryDecorator()` and
  `rememberViewModelStoreNavEntryDecorator()` with typed route keys.
- Sync settings and its transfer queue are separate Settings-stack routes.
  Show the queue link only while there are queue items, including failed ones.
  With no items, show ongoing checks and progress beside Sync Now. An already
  open queue keeps observing application-owned state when it empties. Leaving
  the page does not stop synchronization.
- Persisted controls require a confirmed `SettingsLoadState.Loaded`; pages use
  `SettingsDetailScaffold`, embedded controls use `SettingsContent`. Profile
  switches reset readiness and reject late results from the previous profile.
  All required sources must load. On entry, `SettingsNavDisplay` keeps the
  previous scene visible while waiting for data (up to 200 ms at normal
  system animation speed). The delay ends on success or failure and cannot
  interrupt composition or layout. Longer data waits and restores without a
  previous scene show a loading indicator. Embedded sheets keep their
  own loading feedback.
  Theme uses the host's confirmed display projection and color scheme. Only
  the accent editor generates a draft scheme. The standalone Theme sheet
  collects display preferences on demand. Appearance, playback and sync share
  the host's reader or Sasayaki state where required. While Settings is visible,
  `AppShell` observes the
  update preference and download record for Behavior and About. Profile-bound
  loads stay scoped to their owners.
  `StaticSettingsDetailScaffold` serves static menus/actions.
- Settings pages share the home list width through the detail scaffold. Use
  `SettingsPagePadding` for standard lists, `SettingsPageMargin` for embedded
  controls and `SettingsGroupSpacing` between groups.
  Use `SettingsSection` for a titled group or footer and
  `SettingsGroup` for rows alone. `SettingsNavigationRow` distinguishes
  subpages from external links. Use `SettingsActionRow` for local actions,
  `SettingsEditRow` for values edited in a dialog or file picker,
  `SettingsMenuRow` for choices and `SettingsSwitchRow` for toggles.
  `SettingsRemoveButton` pairs a trailing warning icon with a confirmation
  dialog. Key it to the target so a replacement cannot inherit confirmation.
  Use `iconLabel` for the full action and `confirmLabel` for the verb (default
  **Delete**). Keep scope in the button when it distinguishes deletion choices.
  Compound controls use `SettingsItem` slots or `Modifier.settingsSegment()`.
  Keep Material's icon slots and vertical alignment. Groups own conditional
  corners and gaps, including the single outer outline and inset dividers in
  E-ink mode. For lazy groups, call `LazyListScope.settingsItems`
  once per section, passing stable keys for mutable lists and the supplied
  shapes to each row. Contents shares `SettingsLazyRow` to keep its own
  Material list spacing outside E-ink mode. Pass `highlightedIndex` for a
  full-width inverse row to omit both adjacent dividers. Keep headers outside
  the group.
- `ProfileRepository` owns profile identity. A book resolves forced profile,
  then EPUB-language primary profile, then global active profile.
  `ContentLanguageProfile` supports `ja`, `en`, `zh` and `ko`; Chinese region/script
  tags resolve to the single `zh` profile. Content language controls dictionary
  sessions, input locale, typography and shared selection policies independently
  of the app UI language. Chinese and Korean scan from the tapped codepoint,
  while English rewinds to the word start. The legacy `scanNonJapaneseText` key
  controls scanning outside the current Japanese/Chinese/Korean character ranges;
  explicit dictionary searches remain unrestricted. Reader and popup asset loaders
  must supply the same language policy, including externally loaded iframe scripts.
  Load language policies before calling selection `configure`, which binds the
  boundary functions using the profile's canonical language ID. Character scanning
  extracts each codepoint once and reuses its UTF-16 width; it does not normalize
  language tags or reselect boundary implementations. `SelectionLanguageAssets`
  shares lazy language-script reads between reader documents and popup resource routes.
- Reading appearance, dictionary and Anki settings are profile-owned JSON.
  `ProfileAnkiSettingsRepository` serializes profile reads and edits. Deck and
  note type bindings, mappings and tags belong only to `cardFormats`.
  `AnkiHandlebarEditor` edits a field or tags as a local draft. Save commits
  only the template and requires the same profile, card format and note type.
  Search, category and definition format stay local to the editor. They affect
  future insertions without rewriting existing tokens or restricting rendering
  of manually entered templates. Lookup actions require the requested format
  ID. Missing formats cannot submit notes. Selected glossary and popup text
  fallbacks are independent profile settings. Each resolves one token and
  cannot refer to either selection.
  Reader behavior, theme/E-ink and statistics goals are global. TTS keeps one
  DataStore with shared enablement, service definitions, credentials, ruby,
  segmentation and replacement rules. Profiles of the same content language
  share the selected TTS source and that language's per-source Voice settings.
  `ReaderSettingsRepository` combines profile appearance with global behavior
  and statistics from DataStore and the palette from `AppDisplaySettingsRepository`.
  Only appearance edits and profile migrations write the profile file. Loading an
  absent profile uses default appearance without creating a file. Resolve display
  settings before any migration can rewrite the profile's original colors.
  `ReaderSettingsHostViewModel` gates both Activity hosts on confirmed settings.
  Statistics reads the repository's dedicated global reset-time flow, without
  loading profile appearance or display settings for each book/session operation.
- Controls submit field transformations against the latest repository state.
  TTS/Sasayaki repositories apply them to the latest state inside DataStore edits.
  Reader profile writes capture the target profile before suspension and keep
  that target through initialization/read/write under the profile settings lock.
  Shared TTS reading controls preserve audiobook-specific preferences.
- `AppDisplaySettingsRepository` owns display persistence; `resolveDisplaySettings`
  resolves it with `SystemThemeObserver`'s Application-level system brightness.
  Activity `uiMode` contains the resolved app theme. Both Activity hosts use
  `HoshiReaderTheme` for Material Expressive motion. E-ink mode switches all
  six motion specs to snap and disables Material press ripples. Local themes
  inherit the motion scheme when overriding colors or shapes.
  `HoshiSurfaceRoles` owns native container colors/outlines; reader content and
  dictionary HTML keep their separate styling paths.

### UI and localization contracts

- The edge-to-edge `MainActivity` requests `adjustResize` for keyboard insets.
  All four tab roots use `MainTabScaffold`. Books, Statistics and Settings share
  `MainTabHeadingBar` with leading-aligned expanded titles and centered
  collapsed or fixed titles. Statistics and Settings use it through
  `MainTabHeadingScaffold`. `DetailTopAppBar`
  in the same file keeps the back button and actions on the first row. Shelf,
  series and per-book statistics pages opt into a two-line expanded heading
  that collapses to one line. Both patterns use fixed small bars on E-ink and
  in short windows. Ordinary Settings subpages keep their static app bars.
  `MainTabScaffold` applies and consumes Material's
  default padding once below the optional app bar and reserves any remaining
  navigation bar space during reader exit and waterfall edges. Dictionary
  measures the history overlay and WebView in the same local viewport, with
  the search field height as the root iframe offset. The history list follows
  the keyboard without repositioning the retained WebView.
  Settings content that resizes for the keyboard applies `imePadding()` after
  consuming any scaffold padding it already applied.
- `hoshiContentKeyboardOptions` supplies profile language hints to the IME for
  content searches, book titles, series names and shelf names. Dictionary and
  Books use the effective profile. Reader search uses the profile activated for
  the open book. The custom pronunciation editor uses the language in the
  loaded TTS settings. Fields for technical values or app-wide settings use
  their own input options.
- App-authored visible text uses resources in both `values/strings.xml` and
  `values-zh-rCN/strings.xml`, following [TRANSLATING.md](TRANSLATING.md).
  Compose uses `stringResource`/`pluralStringResource`;
  non-UI messages use `UiText` or an equivalent resource reference, without
  retaining a `Context`. Original external diagnostics retain their actual text.
- `AppLanguage` uses `AppCompatDelegate` for the global app language on API 26+;
  AndroidX auto-storage owns pre-33 persistence and framework migration. Keep
  language preferences out of DataStore and Profiles. Locale changes use normal
  Activity recreation; consumed launch requests must not replay after restore.
  `ui/AppLanguageResources.kt` supplies locale-aware resources outside AppCompat
  Activities; `UiText.resolve(context)` uses it too. Resolve background text at
  generation time instead of caching a localized Context. Media notifications
  adopt the language on normal generation/update without restarting playback;
  cached session buttons refresh when regenerated. Existing download requests
  and historical diagnostics retain their original text.
- `ui/HoshiChoiceButtonGroup.kt` owns connected single-choice buttons, including
  the outline and disabled selection colors in E-ink mode. `ui/HoshiTabRow.kt`
  owns primary text tabs for content views and statistics ranges. Reader panels
  attach a pager to their primary tabs. The audiobook Resources page uses fixed
  secondary tabs for its matching methods so horizontal swipes stay with that pager.
- Use `ui/HoshiModalBottomSheet.kt` for modal bottom sheets. It owns Material
  sheet state, dismissal, swipe handling, insets, E-ink outlines and the backdrop.
  Full-height sheets without a half-height stop reserve the consumed top inset
  below the body during a drag. This keeps the viewport height constant and
  moves fixed footers with the header.
  Reader panels use it through `ReaderBottomPanel` for hardware keys.
- Use `ui/HoshiProgressIndicators.kt` for page loading, inline busy states and
  task progress. Show results immediately and suppress indicators for the first
  200 ms. An entering Settings scene handles that delay itself. The reader moves
  the same loading page from EPUB opening to WebView restoration. Choose a
  loading indicator for expected short waits and a progress bar for longer
  work such as imports, including the phase before a total is known. Keep
  interrupted transfers, saved reading positions and all E-ink indicators static.
- For blocking operations, compose `HoshiBlockingProgressOverlay` while the operation
  is active. It registers with the nearest `BlockingProgressHost`. Use `delayFeedback`
  to intercept input immediately and defer both the scrim and dialog for 200 ms.
  The main shell blocks tab changes and system back. Each sheet hosts progress above its own window,
  replaces the sheet backdrop and locks dismissal until completion. Standalone content uses a
  full-window progress dialog. All three paths leave the background undimmed in
  E-ink mode.
- `ui/HoshiContainers.kt` owns shared dialog actions and the labeled tonal
  add button. Use `HoshiAlertDialog` for alerts and `hoshiDialogProperties`
  for other dialog windows so E-ink mode leaves the background undimmed.
  Overlays that draw their own backdrop use `hoshiScrimColor()`.
  Use `HoshiEditDialog` for draft edits. The caller owns validation,
  save completion and any secondary action. Sheet forms reuse `HoshiSaveButton`.
  For multi-step form editing, `HoshiFormDialog` owns compact full-screen or
  wider bounded presentation, keyboard insets and discard confirmation.
  Anki templates and TTS replacements own their drafts. Filters and preview
  samples do not count as edits. A prefilled replacement can be saved without
  changes. While a write is pending the form locks its actions and dismissal.
  `HoshiRemovalDialog` clears local confirmation state before invoking the
  selected action. Use `HoshiDestructiveDialog` when the operation must handle its own
  pending state. Bookshelf passes a `RemovalAlternative` for local-copy removal
  when deletion everywhere is also available.
  Single and batch deletion wait for confirmed sync settings to decide scope.
  A failed read offers retry or cancel, including after state restoration.
- `ui/HoshiVerticalMenu.kt` owns anchored vertical menus, group and item shapes,
  cascading submenus, and the E-ink palette and immediate dismissal. Keep `HoshiVerticalMenu`
  at its anchor even when closed. It defers Material setup until the first
  opening and preserves the exit transition outside E-ink mode. `hoshiPickerHeight`
  limits anchored menus and the series picker list to the smaller of 360 dp and
  60% of the window height. `HoshiMenuGroup` keeps one rounded surface and any
  submenu header fixed while its items scroll. Use `HoshiMenuDivider` between
  sections inside the scroll area. Feature owners supply the selected value,
  enabled actions, grouping and callbacks. Build picker-only lists inside
  the menu or sheet. Appearance uses `ReaderFontManager.resolveFont`
  for the selected family and variant. Only rendering needs `resolveRenderSpec`
  and its local file URLs. Book and shelf previews embed the same menu group
  in their gesture-owned popup. Both orientations of the Books selection toolbar
  use the outlined page colors in E-ink mode and Material's vibrant palette otherwise.
- New/replacement icons use Material Icons, Material vector assets or established
  brand assets. `ui/HoshiIcons.kt` shares icons for destinations and actions
  used across screens. `MainTab.icon(selected)` supplies both navigation layouts.
- `ui/HoshiFabMenu.kt` owns floating actions and menus. Books, Profiles and
  Dictionaries share `FabScrollState` and `Modifier.fabScroll` for gesture direction
  and scroll limits, and `HoshiAddFabVisibility` for the show and hide animation.
  The Books menu toggle shares the medium size and E-ink outline of
  `HoshiAddFab` in Profiles and Dictionaries. Use `AddFabSize` for clearance
  and keep content padding stable when the button hides. E-ink skips the
  visibility animation.
- `ReorderableLazyColumn` and `ReorderableLazyGrid` share drag input and the lifted
  item independently of lazy item composition. `ReorderGestures` keeps the drag
  handle and long-press region separate. Each group supplies unique stable
  keys and consecutive items. Grid spans follow their keyed items through the preview order. Long
  press claims only the body region supplied by the caller. Bookshelf supplies the
  lifted shelf surface. Its `ShelfFocusMenu` keeps one stationary preview from
  pickup through the menu, reserving space for the actions before revealing them.
  Book menus use the same popup layout to fit a full copy of the pressed card
  outside the scrolling grid. In compact-height windows the actions can take
  up to half the available height before the preview scales to fit.
  In Spines view the popup uses the bounds and artwork
  of the same pulled-out cover and spine as the shelf.
  The grid retains the original pointer to resume dragging. In E-ink mode, Bookshelf
  draws the dragged shelf or book at the current drop position. Only
  release publishes a move, which the feature owner validates and persists.

### Errors and diagnostics

This contract applies across repositories, backends, controllers, workers and UI.
Typed categories select recovery alongside the original failure.

| Boundary | Required behavior / owner |
| --- | --- |
| Failure → visible state | `ui/ErrorDetails.kt`: localized operation/category plus original nonempty messages and cause chain; missing messages fall back to the original type or actual platform/service code. Dialogs, Snackbar and retry states retain these details for terminal/manual failures. Batch results retain each object's name and reason. |
| Throwable → runtime history | `withErrorDetails` formats and enqueues the original Throwable. If a boundary converts it to a string/enum/batch result first, call `ErrorDiagnosticEvents.buffer.record(operation, originalError)` there. Background failure/retry paths also record the original failure. |
| Service response → runtime history | With no Throwable, `recordServiceFailure` records the actual platform/service response details. |
| Event → persistent history | `NonfatalDiagnosticsLogger`, started by `HoshiApplication`, drains `ErrorDiagnosticBuffer` on the injected IO dispatcher in application scope. `NonfatalDiagnosticsStore` serializes and atomically replaces bounded `diagnostics/handled-errors.json` history. UI error formatting does no disk I/O. |

- `CancellationException` propagates to the caller. Runtime history records
  operational failures; live form validation uses pure `diagnosticMessage()`
  formatting with `UiText`. Successful optional/cache fallbacks and explicitly
  defined automatic offline suppression may stay quiet.
- The buffer deduplicates the same Throwable by weak identity; separate retry
  failures remain separate. Snapshots flush pending events. A drained batch
  finishes its bounded writes even if the requesting screen is cancelled.
- Logger failures are isolated from the business error and event buffer.
  Corrupt history JSON keeps a damaged-file backup and its parse failure in the
  rebuilt log; other read failures must not overwrite the source history.
- Error dialogs/details expose diagnostics to the user. The producing boundary
  removes credentials/auth headers before display or recording; `ErrorDetails`
  formats the supplied failure.
  Diagnostics reports combine handled errors with crash/process-exit history;
  sharing uses FileProvider-backed files.
- `ProcessExitDiagnosticsReport` supplies mutually exclusive crash and other-exit
  categories to the screen and exports. Local captures and Android Java/native
  crash entries belong to crash history, preserving each original source record;
  all other exit reasons stay in process-exit history. `NativeCrashTrace` decodes
  API 31+ tombstone protobuf into the original signal, abort message, causes and
  crashing-thread frames. Trace reads are bounded; missing or malformed traces
  never remove the crash event. Single-record copy uses the full retained text
  independently of preview and export limits.
- `ProcessDiagnosticEnvironment` supplies the running build and platform to
  local crash files and handled-error history. It registers a bounded, non-user
  process summary on Android 11+ for system crash records. Missing snapshots
  must never be attributed to a later build. Details and exported reports use
  the saved environment for each crash or handled error. Other process exits
  use the current environment identified at review time.

- `WebViewDebuggingSettings` owns the app-local Diagnostics toggle and applies
  `WebView.setWebContentsDebuggingEnabled` on the main thread, including to existing
  WebViews without reloading documents. Release defaults off; debug builds retain
  automatic debugging until explicitly disabled. Application startup restores the
  saved choice without initializing WebView for a disabled release setting.
  The switch only shows confirmed state; failed writes restore the previous
  runtime choice and report the error. This setting is independent of profiles.

Validation guidance and failure injection methods are in
[VALIDATION.md](VALIDATION.md#test-and-fixture-pitfalls).

## Storage and native boundaries

- Books live in app-specific `Books/` folders with a packed EPUB and sidecar JSON.
  SAF supplies imports. `BookRepository` owns import/extraction/I/O; parsing
  extracts only into controlled cache/temp locations. Metadata keeps the full
  title independently of its byte-bounded physical filename.
  Import validates the packed EPUB in staging and reuses the parsed book for
  cover and book info. Only a resolved local EPUB counts as a duplicate.
  If publication fails, restore or remove the EPUB, cover, book info, bookmark
  and metadata according to their prior presence. Publish the directory hint only after
  sync registration. Moving the extraction into the reader cache is optional.
- App startup calls `BookRepository.migrateCacheGroups` on IO independently
  of sync configuration. The scan shares the book storage and reserved-name
  migration locks. It repairs the group of app-owned regular files under
  `Books/` (including archived books) that retain the cache directory's
  group, without following symlinks or rewriting content. A local no-backup
  marker is written after a successful pass so interrupted work can retry.
- `resolveBookEpub` restricts library reads to the packed file named in the
  current entry's metadata. A leftover archive or extracted directory cannot
  make a cloud-only book readable. Imports parse their staging files explicitly.
  Imported covers come from the parsed EPUB. `resolveBookCover` validates the
  same `Books/` path for the library, Reader, statistics and sync, including the
  `statistics_archive/` prefix for archived entries.
- `EpubBookParser` resolves unsupported spine items through cycle-checked manifest
  fallbacks to HTML. Chapter resources, reader facts and media use the resolved
  href; the original href remains a navigation alias. Rebuilt reader facts restore
  bookmarks from character counts. Rust exposes explicit cover candidates in
  EPUB 3 `cover-image` then EPUB 2 `meta name="cover"` order; Kotlin validates
  local resources and bitmap dimensions, trying later declarations when a
  preferred cover is unusable. The existing cover-ID heuristic applies only
  without explicit candidates; body illustrations are never promoted to covers.
  EPUB 3 TOC labels keep nested base text and omit ruby readings and fallback
  parentheses. The Kotlin parser recognizes EPUB 2 guide TOCs even when the
  container or package XML starts with whitespace before its declaration.
  Parsing unwraps only lossless single-raster SVG covers and preserves complex
  SVGs when no declared bitmap is usable.
  On opening, `BookRepository.restoreCoverIfNeeded` reuses the parsed EPUB
  to replace missing/SVG covers with a local bitmap and marks only the cover for
  sync. Publication finishes across cancellation; repair failures stay nonfatal
  and retry on the next opening. Normal covers, books without a usable bitmap
  cover and Sasayaki matches remain unchanged; there is no library-wide migration or remote orphan cleanup.
- `BookStorageLock` serializes atomic sidecar/statistics transactions.
  Book backup restore holds it while replacing or rolling back the library.
  TTU import builds and parses a complete replacement in staging before publishing
  under this lock. Import and remote-book deduplication recognize incomplete
  destinations left by interrupted TTU imports.
  Publication restores a displaced destination if installation fails.
  `BookWorkRegistry` joins active book work before deletion or generation
  replacement, before acquiring that lock.
  Discovery rechecks each directory under the storage lock and lists only books
  with published metadata. It never creates identities for partial imports or
  recreates a directory after deletion.
  Discovery and local imports record ID-to-directory hints in `BookRepository`. Single-book
  reads check the directory and freshly read metadata under the storage lock.
  Missing or stale hints fall back to discovery. Reader rechecks the root,
  identity and EPUB after opening sync before publishing a ready book.
  `readBookMetadata` distinguishes an absent file from `BookMetadataReadException`.
  Discovery skips and diagnoses unreadable directories. Archive, restore and
  other mutations validate the identities they depend on before writing.
  EPUB parsing prefers the first creator tagged `aut` through an EPUB 2 role attribute
  or an EPUB 3 role refinement and falls back to the first creator. Discovery uses
  the same rule to backfill missing authors from local EPUBs. Metadata records a completed
  check even when the EPUB has no creator; cloud-only entries wait for a local file.
  This local check survives same-generation sync and does not advance the shared title timestamp.
  Directory ordering snapshots modification times before sorting; comparators
  must not reread timestamps that concurrent sidecar writes can change.
- The bookshelf sorts discovered entries when publishing the snapshot with
  confirmed view settings. Backup uses the same comparator in recent order.
  Shelf loading reuses the `BookEntry` snapshot. Conversion of array-format
  shelves copies memberships before discovery and publishes the index only
  after all metadata reads succeed. Discovery may show a partial library.
  Edits and sync require the complete index. `SyncStorage.prepareLibrary` prepares
  only missing live bookkeeping and checks empty archives; live-book sessions are loaded/migrated
  when needed by sync/statistics, not eagerly under the startup storage lock.
  A live directory with a deleted sync record is marked pending during preparation
  so the next sync reapplies its state even when the remote version is cached.
  Sync directory lookup checks the normalized exact path first, enumerating the
  library only for legacy Unicode-equivalent names that need fallback resolution.
- `resolveBookSeries` builds the catalog from the full in-memory library snapshot.
  `TitleSeriesGrouping` finds recurring text across display titles and `GroupVolumeDiscovery` resolves volumes
  using the books in each series. Explicit series membership and volume labels take precedence. The home series cards and spine
  bookmarks read the same catalog. Enabling Series Shelf in Library view exposes series groups
  in the overview and search and excludes their members from Unshelved. Series membership is
  independent of custom shelf membership and order. `SeriesLibrary` in `Bookshelf/series.json`
  owns series definitions, display names and explicit book assignments. Recognition ignores spacing
  between Japanese name characters in the author field and retains existing saved series keys.
  Manually created series have their own ID. Batch assignment updates the library atomically.
  An absent assignment enables recognition and an empty ID explicitly excludes the book from series.
  The picker, cards and search use the same nonempty catalog groups. Removing a series clears
  its definition and name and sets its current members and archived explicit assignments to no series.
  Reassigning the last member of a manual series retires its ID when no archived assignment still uses it.
  Volume label editing uses the current keyboard language. Custom labels retain
  their entered text after trimming, and numeric ordering folds full-width digits.
  The per-book volume override remains in local metadata (null for automatic,
  empty for no label). Archive and restore preserve the book’s
  membership key and volume override. Android book backups include the series library alongside the books.
  These fields are local to Android. Series edits publish the committed volume or series library to
  the loaded bookshelf. A full load resolves series on the calculation dispatcher alongside sidecar reads
  and publishes both together. Unchanged recognition inputs reuse the previous catalog with refreshed
  book entries, independently of library sort order. Overlapping
  shelf loads and reader returns preserve edits committed since their snapshots began.
- Shelf identity uses NFC (`syncKey`): trim new name input, then use the canonical
  name for duplicate checks, creation, rename, move targets and published UI state.
  Existing identity lookups normalize without trimming stored names.
  `BookRepository.saveShelves` rejects canonical-name collisions before sidecar
  writes, preserving shelf order and book memberships when validation fails.
  `BookRepository.reorderShelves` checks the displayed order under the storage
  lock and updates shelf indexes without rewriting book memberships. Moves between existing shelves
  validate the destination and all selected book identities before updating their memberships.
  Structural shelf edits reuse one locked membership snapshot for validation and persistence.
  Book order within each custom shelf lives in `Books/shelf_orders.json` and syncs
  via `SyncShelves.orders`. Each shelf owns a timestamped list of normalized book
  folder keys. Reset publishes a timestamped null. A drop checks the membership
  and order version under the storage lock before saving. Library sort direction
  applies to unranked members and series cards. Saved shelf ranks stay first in
  their stored order, and series members keep their volume order.
- `BookshelfHomeContent` projects the loaded library into the overview and shelf
  details, including empty custom shelves and the pending order after a drop.
  A detail that loses its last book returns to the overview. Empty named shelves
  remain available to open and import into.
  The home grid uses the ViewModel's shelf expansion state, with Reading expanded
  in a new ViewModel until the user collapses it. Collapsed Shelves and Series
  use the same compact row of stacked covers. Dictionary keeps its standalone
  `HoshiSearchField` mounted and expands it on focus in compact windows.
  `BookshelfHomeBar` and Contents use the same `HoshiSearchHeader` transition.
  The search button and Back share bounds independently of the field, so each
  header supplies its own button positions. The field reveals its text at full
  size. E-ink mode skips both transitions. These screens, Dictionary and the
  Anki handlebar picker use `HoshiSearchInput`.
  Books requests focus on explicit search and clear actions only. Submitting,
  interacting with results or entering selection releases focus without ending
  the search. A blank query hides the overview and tapping the empty area closes
  search. The overview retains its own scroll and title state. Results scroll
  independently and follow keyboard insets.
  When enabled in Behavior, `BookshelfVolumeKeys` registers the resumed grid
  with the same `MainActivity` key handler slot used by the reader.
  Books handles only volume keys, respects the global reverse direction and
  pages without animation. Determine the first clipped row at the grid's
  bottom edge or above the bottom selection toolbar. For rows taller than
  the available page, move one row at a time in either direction and align
  the tallest cell's bottom to that edge. Only a visible bottom toolbar
  shortens a page. Books subtracts the current bottom bar height from
  the toolbar clearance to keep the last row aligned across selection changes.
  Rail layouts keep the regular bottom margin.
  `BookshelfHomeContent.searchResults` groups matches by
  membership for the current book layout. `BookshelfSpines.kt` packs rows by available width
  in the same lazy grid. `BookshelfSpineGestures` tracks a horizontal scrub across rows against
  the visible resting spine positions. The grid handles vertical scrolling. In a custom shelf,
  the same slot keeps its cover pulled through a stationary hold and the book menu.
  Movement past touch slop transfers the spine to the shared reorderable grid. The shelf owns
  pull progress by book ID so a returning cover can keep moving through pickup and landing. Local thickness
  uses the total from the existing reading-state load and remote thickness uses TTU book-data metadata.
  Spine colors use the cover fingerprint to reuse a sampled paper color from Coil's disk cache
  across launches. A cache miss samples the thumbnail on demand.
  For books without artwork, grid and list covers and pulled spine previews share the title/author
  renderer and use the same book-ID-based palette as the spine, with the theme palette in E-ink or Hide mode.
  Books has one Add action, hosted in the rail or a floating menu and hidden
  during search, selection and dragging. The overview and each detail grid
  own separate floating button visibility. Volume paging in either direction
  hides the button until the grid reaches the top or the user scrolls back
  by touch. When a single page extends into the button area, a swipe or
  volume-key page command can hide or restore the button without moving content.
  Scrolling leaves the rail action and main navigation in place.
  Returning from a shelf or series opened
  from results restores the query and result position without reopening the keyboard.
  Selection belongs to the Books ViewModel across home, shelf details and search.
  Filtering changes the displayed books. Bulk actions use the full set of selected IDs.
  A nonempty selection shows the total and actions in a floating toolbar
  at the bottom, or vertically opposite a rail. Both layouts block touches through
  the count and toolbar background while leaving the outer margin interactive.
  The vertical toolbar overlays the library and owns its edge margin so entering
  selection leaves the grid width unchanged.
  Search occupies the leading slot on the overview. The expanded field owns
  Back and stays aligned to the start so the original search tap still hits
  Back on wide screens. Shelf and series details keep Back in the app bar.
  All three bars share the trailing Library view and selection actions.
  Selection replaces Library view with Select all. Select all applies to the library,
  current shelf or series, or matching books in search, with no targets for a
  blank search. The unfiltered overview supports
  dragging entire shelves outside selection mode. Custom shelf details use one keyed grid item per book in every layout.
  Each spine spans its measured thickness so the preview and saved order use the same row packing. A drop immediately projects the
  pending order for that shelf version until the stored order is published. Successful local
  reorders schedule sync and notify Books to reread the two order tables.
  Local shelf creation, removal, rename and creation with a move publish the saved
  shelf list and changed memberships together. Storage schedules sync without a
  second Books invalidation for these edits. Shelf order and membership tombstone
  writes stay under the storage lock. A stale snapshot, a failed write that may
  have partially applied, or external shelf changes still trigger full discovery.
  Shelf cards and shelf headings in search share `ShelfMenuItems`. Restore
  library order appears only for a saved custom order with no pending edit.
  Confirmation targets the entire shelf even when search shows a subset.
  `BookshelfViewSheet` opens Library view in a modal bottom sheet in both
  shell layouts. It reads the current library settings. Each control updates its field
  through `BookshelfSettingsRepository` in tap order. In-flight library loads
  preserve view settings committed since the load began.
- `BookshelfViewModel` reuses its local and remote snapshots on an ordinary
  tab switch, including an in-flight initial load. The Books entry supplies the
  IDs visited in Reader, including automatic opens and media intents. A missing
  identity or deferred library invalidation requires discovery. Full shelf reads
  join pending Reader writes before enumerating books. While Books is hidden,
  external changes stay pending until it returns. `SyncSettingsRepository`
  invalidates remote listings on enablement, provider, TTU login, sign-out or
  cache changes. Stale responses cannot repopulate the previous account's list.
  A failed listing can retry independently when Books returns.
  `BookshelfViewModel` keeps the loaded library visible during file operations.
  Only initial discovery uses page loading. File tasks own the blocking overlay
  from folder scanning through publication, independently of background loads.
  File and folder pickers retain the originating shelf
  across Activity recreation. New EPUBs record that membership with their
  initial metadata. Duplicate local files keep their existing membership.
  A local import returns the book identity and directory. `SyncStorage.handleBookImport`
  keeps statistics notifications, pending records and sync scheduling, leaving
  only the bookshelf update to the importing command. A single TTU import
  refreshes after sidecars finish. A failure after publication still invalidates
  the shelf so the installed book remains discoverable. Backup restore invalidates
  the shelf at folder replacement. TTU backup batches invalidate it once after
  installing any books, including partial failure. The ViewModel reads one saved snapshot
  per distinct imported book and publishes the batch together. Partial writes,
  uncertain identity or membership, and concurrent library changes fall back
  to full discovery. Changes arriving during that load refresh afterward.
  Cloud transfers continue normally. A refresh failure is reported separately
  from per-book import results.
- Bookshelf progress and read/unread capabilities come from `BookRepository`'s
  persisted reading state, including cached bookinfo or a positive character count
  on cloud placeholders. During full discovery, a disposable count index under the
  app cache reuses a validated BookInfo count only when the current file bytes match its SHA-256.
  Missing or changed files follow the normal reading-state rules. Local metadata and Hoshi sync share the timestamped
  `completed` field. Its value is a Unix millisecond date, zero for an unknown
  date, or null to clear completion. Older records may omit the field. Reader,
  archive and sync writes preserve the newest completion edit independently of
  the bookmark. Editing a date alone leaves the bookmark in place.
  Corrupt statistics leave other shelf state available with diagnostics; resets
  fail without replacing unreadable statistics. Read/unread actions join the
  reader route's registered pending saves before acquiring the storage lock.
  Mark Unread resets the bookmark and tombstones live/coalesced archived sessions
  through `BookStatisticsStore` under the shared storage lock; once writes begin,
  both sidecars finish across caller cancellation. Shelf reloads and progress
  refreshes publish updated action availability together with progress. After local metadata,
  reading-status or membership edits, Books reads snapshots for the affected books and updates
  its loaded entries, series and sections together. Missing or replaced books and overlapping
  discovery fall back to a full refresh. A single TTU progress import reads that book’s state.
  On-demand EPUB downloads refresh the affected book, including its cover, reading
  state and local-copy actions. Opening a downloaded book defers any pending full
  reconciliation until the Books view can apply it without holding up Reader.
  Deleting known books updates membership, progress, selection and series together
  after storage verifies their identities and archives them. Local copy removal and
  EPUB archival refresh the affected entries. Statistics still receive file
  invalidations, and uncertain deletions, partial writes and external changes keep
  full discovery. Deleting a session in Statistics refreshes the affected book's
  reading actions without invalidating the library for ordinary reading ticks.
  Trashing a TTU listing updates the remote list only.
  Opening updates cached recency immediately. `BookshelfView` handles the open
  event before displaying the reordered covers. Returning refreshes only that
  book's metadata, reading state and cover after joining registered Reader saves;
  return results are versioned per book, so opening another book does not discard
  a pending update. Reopening the same book rejects its older snapshot, and
  concurrent full loads wait for all pending return reads before superseding them.
  Sync changes received during Reader remain dirty and trigger a full load after the single
  book is published. Local and remote load generations are independent, so a
  Reader round trip does not discard pending remote results. Stored sort
  preferences reorder the loaded snapshot without another library read.
- `BookStatisticsStore` is the shared owner for reader sessions, edits, sync and
  archive/restore. UUID-keyed nullable records retain deletions; daily totals
  derive from sessions and reset time. `Books/statistics_archive/` participates
  in Books backups but not ordinary book discovery or TTU exports.
  `StatisticsRepository.changes` pairs store revisions (sessions, archives and
  displayed book metadata) with library revisions from `SyncStorage`. The
  dashboard compares the revisions, reset time and time zone captured before
  the last read on resume. A new day updates calendar selection without a
  file scan. Failed or partial reads can retry, and writes during a read
  remain pending. Detail pages reuse unchanged data across tab switches.
  `StatisticsViewModel` prepares chart points, totals and books together for the
  selected period and its immediate neighbors. It reuses prepared periods
  while the snapshot, goal, statistics day and locale match. The dashboard
  updates the date, totals and books together when the chart settles.
  Repeated arrow taps adjust a single destination. A cancelled swipe
  preserves the selected bucket.
  `StatisticsBookViewModel` groups live sessions by `StatisticsDay.date` with
  the global reset time and local time zone. Edits and deletions target session
  IDs even when multiple sessions share a start time.
  `ReaderWebView` checks the current setting and completion marker when a
  book opens or a page turn commits. A completed book, even with an unknown
  completion date, skips automatic starts without interrupting manual tracking.
  `ReaderStatisticsTracker` rolls sessions at the configured statistics-day
  boundary and queues completed segments through the reader's serialized saves.
  Pending segments remain in totals and save snapshots until store readback
  confirms their values or deletions; late readback must not drop unsaved segments.
- Removing a completed book’s EPUB retains the live library record and its reading
  sidecars. `SyncStorage` owns the removal intent, EPUB and transcript cleanup,
  retained cover and sync file tombstone. The tombstone distinguishes this state
  from an ordinary downloadable placeholder. Reimport supplies a new file version.
  Completion confirmation snapshots each local EPUB version along with its size.
  `SyncStorage` rechecks that version under the storage lock before recording the
  removal intent. Local-only deletion rechecks the book identity, EPUB path and
  published version. It clears the source stamp before switching to cloud-only
  metadata and unlinking the local file so the remote copy remains downloadable.
- Sidecars preserve iOS contracts. Bookmark dates use the Apple reference epoch;
  sync/session timestamps use Unix milliseconds. Provider conversion belongs
  at the sync boundary. JSON uses Kotlin Serialization or Moshi. Android upgrade
  paths start from the formats written by v1.3.3. Preserve migrations introduced
  in v1.4.0 and later. Current iOS backup and sync formats remain independent
  of that cutoff.
- Dictionaries are global under `Dictionaries/`; profile config/settings live
  under `Profiles/<profileId>/`. Enabled dictionary membership is independent
  of Anki categories: `exclude` removes aggregate Anki definitions, not lookup.
  Manual ZIP imports replace the installed directory matching the detected type
  and title in place, retaining its directory name for profile bindings.
- `DictionaryLookupQueryService` atomically replaces the active native session.
  Lookup clients call `DictionaryRepository.ensureLookupQueryReady` off Main
  to reuse the session for the active profile and dictionary language.
  Changes to dictionary files, enabled dictionaries or their order refresh the
  session. Opening Books or loading dictionary lists for Settings does not
  initialize it. Dictionary settings derive update candidates from the same
  per-profile dictionary lists displayed on the page. `DictionaryStorageDataSource`
  reuses parsed indexes by exact file contents in a bounded cache. Directory
  membership and profile configuration are read on every scan.
  Import, term/Kanji query, deinflection, frequency, pitch, styles and media are
  owned by `third_party/hoshidicts-kotlin-bridge`; keep the parent's Kotlin ABI
  copy compatible. UI accesses them through `DictionaryNativeBridge`/repository APIs.
- New dictionary imports use native format 5. Opening an older dictionary can
  write a new `phf.table` and remove its legacy index files. Keep the dictionary
  directory writable during session creation. Builds that require the legacy
  index files cannot open a migrated dictionary without restoring those files.
- Dictionary backups carry the iOS `config.json` at the archive root and Android
  profiles in `.hoshi-profiles/`. Only explicit restore imports the root config.
  Live dictionary configuration comes from the effective profile unless an
  external lookup explicitly selects a profile for its own search session.
  DataStore holds update scheduling, last update time and the low-memory import
  flag. These values stay out of the profile JSON.
- `LocalAudioRepository` owns both private-copy and external-link imports, source
  settings and one serialized reusable session on the injected IO dispatcher.
  `LocalAudioSettingsViewModel` owns loading, progress, mutations and recoverable
  errors; Compose owns the mode chooser and document launchers. Copy uses ordinary
  content selection; Link uses `ACTION_OPEN_DOCUMENT` and a persisted read grant.
  A failed replacement preserves the prior binding; unlink never deletes a provider
  document. Switching Copy to Link retains the private copy until explicit cleanup.
- Audio binding/source metadata publishes atomically in `filesDir/local-audio/`;
  private copies use generation-specific `Audio/android-<UUID>.db` names. Legacy
  `Audio/android.db` and its source config are adopted without copying. Startup
  reclaims only abandoned generated files, preserving active/retained references.
  Candidate URLs carry a binding generation so stale popups cannot read a newly
  selected database. External bindings restored without URI grants need reselection.
  Reordering local sources checks the displayed order and binding generation
  under the repository lock before saving.
  The source scan records which sources have no non-NULL readings among supported
  audio entries. The repository persists that set with the binding and fills it
  on first lookup for older bindings. Only those sources can rank a spelling-only
  match alongside an exact spelling and reading match.
- `LocalAudioNativeDatabase`/`app/src/main/cpp/localaudio` own bundled SQLite and a
  read-only FD VFS: duplicate the provider FD, honor its offset/length, use 64-bit
  positioned reads, retain four prepared queries and an approximately 4 MiB page
  cache, and close everything on replacement/read failure. It never creates
  database/journal/temp files, opens paths, or loads extensions on Android. Link
  requires a seekable, static standalone SQLite database; pipes and WAL databases
  are rejected. A single document grant cannot inspect sibling WAL/journal files,
  so select a completed export, not a database being edited by another app. File
  metadata/header identity checks detect common replacements and mutations;
  providers may still cache data internally. Other storage engines remain separate.
- `app/build.gradle.kts` wires independent bundled native stacks: CMake/JNI
  hoshidicts and local-audio SQLite, and Rust/UniFFI EPUB parsing. UniFFI keeps `android = true`;
  `cargo-ndk` builds library targets, while bindgen runs on the host. Android
  uses the JNA AAR, JVM tests the JNA jar. SDK/NDK/CMake/ABI values come from the
  build file and workflows.
- Nakuru and the FFmpeg decoder are separately downloaded, hash-verified native
  resources under `noBackupFilesDir`. Catalogs
  live in assets, component build/publication tools in `tools/`. Native files
  are marked read-only before writing and atomically published after verification.

## Network and credential boundaries

- `network/PrivateHttpHost.kt` is shared by AnkiConnect URL validation and
  `TtsCustomSource`: internet hosts require HTTPS; HTTP is limited to the accepted
  private/local hosts. Custom TTS retains proxy path prefixes and rejects embedded
  credentials/query/fragment in its base URL.
- `OnlineTtsTransport` disables redirects, uses normal TLS verification and
  cancels the active HTTP call/socket with coroutine cancellation. It redacts
  request credentials from service/transport diagnostics before errors leave
  the transport. Only complete synthesis responses enter the audio pipeline.
- `TtsCredentialCipher` binds Keystore ciphertext to a source/profile ID. Stored
  keys remain ciphertext in settings; UI drafts expose keep/remove/replace actions.
  `TtsEngineRouter` uses the selected provider consistently
  for Reader, preview and Anki, including failure recovery.

## Reader web ownership

Reading and lookup remain WebView-based. The three reading modes share semantics
while retaining their navigation and rendering mechanics. Kotlin composes assets
and sends typed commands; durable JavaScript/CSS stays in assets. Local resources
use the existing safe loader.
`allowUniversalAccessFromFileURLs` stays disabled.
Kotlin retains only small typed commands, parameter escaping, asset loading,
dynamic configuration and bridge calls.
`ReaderWebAssets` owns immutable asset snapshots and their lazily compiled
`ReaderScriptTemplate` parts. Static components are expanded once per snapshot;
chapter setup appends literals and escaped parameters without rescanning the full
runtime. Templates never retain chapter tokens, settings or restore commands,
and copying an asset snapshot creates independent template caches.

| Web asset under `reader/` | Owns | Consumers |
| --- | --- | --- |
| `reader-text-semantics.js` | Normalization, raw/matchable counts and character predicate, Sasayaki punctuation ownership and search range semantics | Paginated (including paragraph) and continuous |
| `reader-dom-text.js` | Live DOM ruby normalization, selected body-text slices and Sasayaki structural boundaries | Paginated/continuous normalization; selection and Sasayaki adapters across modes |
| `reader-media-semantics.js` | Image/gaiji setup, SVG ratio, blur/tint, tap bridge, scoped loading, asynchronous image-reference counts and image-hold eligibility | Paginated (including paragraph) and continuous |
| `reader-document-preparation.js` | Defer initial publisher layout until reader viewport/styles and ruby/paragraph DOM are prepared | Chapter WebView document-start hook; all modes resume before content geometry, with selected reader fonts preloaded in both modes |
| `reader-paginated.js` | Columns, snapping, reversible page preview, page metrics, page-start measurement, current page and restore | Paginated |
| `reader-continuous.js` | Book scrolling, visible section, chapter-local text indexes and position restore | Continuous |
| `reader-paragraph.js` | iOS paragraph splitting/centering, cross-column fragments, Range reveal and current-page cue IDs | Paginated when paragraph mode is enabled |
| `reader-sasayaki.js`, `highlights.js` | Live-DOM cue presentation and persistent/search highlight operations | Both modes |

### Prohibited narration-highlighting changes

- **Do not change the TTS/Sasayaki highlighting implementation without explicit
  user approval.** Permission to fix animation, migrate paragraph mode or refactor
  Reader does not authorize replacing its highlighting renderer. Preserve the
  established inline cue wrappers for normal text/background coloring and the
  existing E-ink geometry overlay.
- **Do not replace TTS/Sasayaki coloring with CSS Custom Highlights
  (`CSS.highlights` / `::highlight`), including in paragraph mode.** Android
  WebView can clip the painted edges of vertical Japanese glyphs through this
  path. The regression was reproduced with complete cue text, unchanged DOM,
  unchanged Range rectangles and unchanged page position: removing the Custom
  Highlight restored the missing strokes; reapplying it clipped them again.
  Correct ranges, stable layout and visible highlight pixels therefore do not
  establish rendering correctness. See the
  [glyph comparison procedure](VALIDATION.md#narration-highlight-glyph-integrity).
- Range objects used for offsets/geometry and the existing paragraph reveal
  mechanism do not authorize reusing Custom Highlights for narration coloring.
  Fix animation conflicts at the animation/DOM-mutation boundary; do not trade
  away intact glyphs or silently introduce another renderer as a workaround.

### Reader runtime contracts

- `ReaderContentStyles` owns root viewport sizing in both modes, clearing
  publisher `max-width`/`max-height` on `html` and `body` while retaining
  descendant size limits and the continuous body's reader-configured insets.
- Continuous mode loads one book-scoped document at `/reader-book/index.html`.
  `ReaderBookDocument` assembles the spine with a section per chapter and
  `ReaderBookStyles` scopes publisher styles and resolves EPUB resources.
  For packed EPUBs, `ReaderBookDocumentCache` reuses this HTML and CSS together
  across opens in a bounded, app-private disk cache keyed by extraction revision,
  title and generator version. Bump the version when generated content or its
  sanitization changes. Reading appearance is applied by the WebView after load.
  Chapter text indexes start at the original body so stored raw offsets remain
  valid in every mode. Known illustration dimensions reserve the final fitted
  width and height, so the reader can restore its position while images load.
  SVG illustrations begin observing viewport proximity at the restored position.
  The inset body owns native scrolling in both writing directions. Chapter
  crossings, jumps and same-direction layout changes reuse this document. Changing
  writing direction reloads it for direction-specific ruby preparation and indexing.
  User-activated external HTTP(S) links open through Android's browser handler.
- The continuous runtime locates the leading visible section by its live bounds,
  then uses that section's text index for character progress. Scroll reports
  carry the document token, chapter index and local progress. Live reports drive
  the footer and statistics. Settled reports save the bookmark, and explicit exit
  reads the visible position before disposing the reader.
- Native selections can span sections in the same WebView. Lookup offsets
  belong to the selected node's chapter. A cross-chapter highlight produces
  one chapter-local record per selected chapter in a single repository write.
  Each record retains its own ID for editing and sync.
- Raw code-point offsets, normalized matchable offsets and DOM UTF-16 positions
  are different coordinate systems. Convert through the live DOM text index.
- Reader initialization starts image-reference counts alongside image setup and
  DOM preparation. Ruby normalization and paragraph sentence/block preparation run
  before document preparation resumes display, avoiding layout of the unprepared
  chapter. Continuous documents set their viewport and illustration dimensions
  from the window size while hidden, before any whole-book layout. Both modes
  preload the selected reader-owned font face during DOM preparation. Paginated
  documents await font and image readiness before measuring cross-column fragments
  and building character indexes. In ordinary vertical pagination, a paragraph
  containing only one block illustration has no default block margins. The
  visible reader and hidden measurement honor publisher and user margins and
  fit the illustration within the remaining page width before measuring pages.
  After paragraph fragmentation, `reader-paginated.js` centers an illustration
  alone on its page in either writing direction. It moves the illustration
  and its hit target together without changing page breaks or text offsets.
  Image counts must settle before cues/highlights and
  position restore so media holds use the correct counts. Unknown counts preserve
  ordinary holds. No counts request blocks structural DOM preparation.
  A fresh paginated document restores saved highlights, installs any supplied narration
  cues and builds the text index once on the resulting DOM. With neither
  payload, indexing can proceed while image-reference counts are still pending.
  In-place cue updates rebuild the index only when they change inline wrappers.
  `ReaderChapterWebView` records the setup's document token, cue payload (empty
  when absent) and segmentation version. Cue delivery after accepted restore
  reuses that snapshot; changed content or versions still install normally, and
  document replacement/close invalidates pending installation callbacks.
  Before an ordinary restored document becomes visible, `ReaderWebView` repaints
  an unchanged Sasayaki cue by its installed ID with `reveal = false`. A missing
  ID leaves the new text untouched. Pending cues, playback targets and TTS
  retain their own presentation paths.
  Once TTS starts, paragraph mode prepares cues for each loaded chapter before
  reveal. Continuous mode prepares narration for the playback chapter independently
  of the visible section. Ordinary pagination prepares cues when playback has a
  sentence in that chapter, so browsing ahead of the playback position can
  restore the chapter directly. A prepared batch stays available while that
  chapter is loaded, even if the playback position moves. The batch is keyed by
  chapter and segmentation and installed before presenting the target sentence.
  Repeated requests during installation share its completion and subsequent
  sentences reuse the prepared targets.
- Ordinary single-page turns use the profile's `pageTurnAnimation` (Curl by
  default, Card or Off). The profile's `disablePageSwipes` blocks animated
  and direct swipes while keeping taps and hardware page keys. Neither setting
  participates in layout or page-count keys.
  Paragraph, continuous, E-ink and system-disabled animations retain direct
  navigation. `ReaderPageTurnTouchListener` lets Chromium keep taps and native
  selection. A claimed horizontal swipe and hardware page keys both enter
  `ReaderWebView.navigateReaderPage`.
- `ReaderPageTurnMotion` owns the Curl geometry and release rules. Pickup
  starts at gesture claim. Slow drags use the release half of the screen
  and flicks use the signed horizontal velocity. `ReaderCurlTiming` caps the
  normal release animation while preserving shorter travel times.
- `ReaderPageTurnHost` gives an unseen Curl or Card preview up to one scaled
  settle duration after an accepted release or key press. Expiry commits the
  accepted turn once, using the confirmed target if available. During a turn,
  taps on the page and its margins stay blocked through finger lift. A reverse
  swipe can take over a settling sheet at its current pose. Only its final
  landing can commit. During a return to the original page, a swipe along
  the returning sheet's motion queues a turn from that page. An in-chapter
  preview must repaint the original page before the queue resumes. A failed
  restore or interrupted animation clears the queue.
  Card claims a same-direction drag on MOVE. Within a chapter Curl queues
  a same-direction flick on release. Both can shorten the remaining animation
  without shortening the preview deadline.
  At a chapter edge both track a claimed drag through the expected adjacent
  chapter and restore epoch, retaining its position and release velocity.
  While the adjacent chapter covers the restoring document, a new swipe in
  the same direction can join the queue. Taps and reverse swipes that start
  under the cover stay blocked through finger lift. Other restores block input.
  Only released swipes have an age limit. After a chapter handoff they must
  start within one scaled settle limit of the original UP. A different restore
  or a timeout of the chapter preview or cover discards queued turns.
  Up to three swipes can wait without extra snapshots. Each re-enters normal
  navigation after the previous sheet lands.
  For visible same-chapter previews on API 29+, a queued swipe or key press
  can capture the first frame submitted after removing the outgoing sheet.
- `ReaderPageSheet` draws the full page, including focus controls and progress,
  while the WebView retains its inset viewport for layout and touch. The live
  face reads a temporary `ReaderTurnPosition` for its labels. Within a chapter,
  `previewPageWithPosition` reads the physical page and its character offset
  without publishing either to the reader. The outgoing face keeps its own
  labels in the window snapshot. When a turn clears overlays, the sheet
  removes `ReaderBottomChrome` before capture so the buttons' exit animation
  stays out of both page faces.
- `ReaderPageSnapshot` serializes PixelCopy requests into one bounded buffer.
  On eligible devices the host prepares the outgoing page at idle for animated
  turns. Another window draw, a different document or bounds, or clearing
  overlays requires a fresh capture. Memory pressure, focus loss and detach
  release the idle copy. Card can keep its destination WebView in a temporary
  hardware layer during movement, restoring its drawing mode on every exit.
- Within a chapter, `previewPageTurn` moves the live DOM while its snap anchor,
  progress and page reports stay at the origin. Cancellation restores the
  viewport. An accepted turn consumes the target once through `commitPageTurn`,
  reusing the preview progress only for the same measurements and scroll
  position.
- Only an animated turn that reaches the primary document's chapter limit can
  create a `ReaderChapterPreview`. Loading and laying out a second document
  while idle can block interaction with the visible WebView. Direct navigation
  (including Off and E-ink) uses only the primary WebView for the turn.
  The temporary WebView opens the adjacent chapter at its first or last page
  with a restore-only bridge. A ready preview covers the primary WebView until
  its normal chapter restore completes. A successful handoff detaches the
  preview immediately and posts its disposal to the UI thread after traversal.
  Only primary navigation publishes position, history, statistics and bookmarks.
- `ReaderPageTurnRenderer` draws the captured and live faces in reading order.
  Curl uses `ReaderCurlGeometry` and an Android 13+ runtime shader, with a
  reflected Canvas fold on older APIs. Card uses translated, shaded layers.
  No page capture or JavaScript runs on the animation frame loop.
- Paragraph mode extends the ordinary paginated DOM: split only inside paragraphs,
  center blocks and mark cross-column fragments. Vertical
  Android pagination uses Y/page-height; horizontal pagination uses X/page-width.
  Paragraphs and continuation fragments use the same page-sized CSS block box
  and `align-content` to center content on the block axis. The profile setting
  `centerText` defaults to true. When enabled, intrinsic inline sizing and
  automatic inline margins center the passage as a unit, preserving the common
  starting edge of explicit lines. Only paginated paragraph mode includes this
  preference in the reload and page-count keys.
  Fragment detection indexes text/element nodes in a virtual UTF-16 coordinate
  space and binary-searches only page boundaries, keeping surrogate pairs intact.
  Hidden positions are skipped without discarding visible candidates to their left.
  Fragment wrappers provide per-page layout containers; Android does not require
  the iOS selection workaround that originally motivated them. Spacing-only
  paragraphs keep their anchors in flow without occupying page space.
  Continuous/ordinary pagination do not run paragraph preprocessing.
- Paginated `paginationMetrics` retains text-node bounds in content coordinates
  and document order. Progress and paragraph reveal reuse that same layout pass;
  progress measures individual characters only for nodes crossing the viewport
  boundary. Punctuation-only nodes participate in reveal, while ruby annotations
  stay outside the body-text index. `buildNodeOffsets()` invalidates the metrics
  and replaces the ordered node/text/count snapshot after cue/highlight wrapping
  or unwrapping. Content reflow replaces the document. Position restoration
  uses the indexed character total and binary-searches cumulative node offsets.
  Geometry scans reuse one Range
  and batch adjacent single-BMP Japanese text nodes only when their rectangles
  map unambiguously within one page, falling back to individual reads otherwise.
  Page boundaries binary-search UTF-16 code-point boundaries and count intervening
  prefixes once in bounded, yieldable chunks. The shared ruby-adjacent text
  workaround splits vertical text on older or unrecognized WebView engines.
  Chromium WebView 158 and later skip the split.
  An overflowing suffix containing
  only uncounted punctuation/whitespace must not claim the next page's text start.
- Inline narration cue spans reserve their paint boxes with a transparent outline
  during initial layout. Blink otherwise creates a box on the first background
  highlight and invalidates the containing layout, making each new cue reflow a
  long chapter (see Blink's [inline box creation](https://chromium.googlesource.com/chromium/src.git/+/de2d3a5fc72ebf0c3f84c8c5aff4088112812165/third_party/blink/renderer/core/layout/layout_inline.cc)).
  The outline takes no layout space; active foreground/background
  coloring still uses the existing span classes, and E-ink still uses its overlay.
- Paragraph reveal uses a Custom Highlight Range and elapsed-time animation frames;
  its clock starts at the first frame timestamp. Native page-turn commands return
  the new character progress in the same JS task, before reveal frames paint;
  a delayed second progress query must not interrupt the reveal.
  Gaiji images and generated fallback spans toggle visibility at the same text
  boundary; their layout space and character offsets stay unchanged. Completing
  or cancelling reveal restores all pending gaiji. Frames never split nodes or
  change text. Restore (including previous chapter) and forward page turns animate;
  same-chapter backward turns show complete text.
  Like iOS, same-document narration following neither starts nor finishes an
  existing reveal: its Range remains on the original page, so following to another
  page shows that destination's text in full. Automatic cross-chapter restores
  still animate. Paragraph Sasayaki cues must be
  loaded before document setup. Both narration sources reuse the existing inline
  highlighter with chapter targets installed before reveal. Paragraph following
  never lazily wraps missing cues. Cue-source changes
  finish the old reveal before replacing nodes; ordinary cue changes do not.
  Explicit Reader exit flushes progress/statistics, then marks its WebView closing
  before cancelling presentation and stopping playback. A closing WebView rejects
  scripts, cue installation (including cached readiness), and late bridge/restore
  callbacks. Its cue wrappers are discarded with the document by the existing
  detach/destroy path, never bulk-unwrapped in response to the stopped TTS state.
  This boundary is per WebView and does not apply to backgrounding or stopping TTS
  while staying in Reader.
  Paragraph E-ink changes reload the chapter at the displayed character position
  through the existing restore gate. Do not convert the chapter's cue DOM during
  appearance refresh: saved highlights can invalidate cached text segments, and
  bulk wrapping with existing live geometry ranges can stall WebView. Restore
  persistent highlights before building narration cues so their node splitting
  cannot distort the initial E-ink ranges.
  The first tap during reveal only completes it. Native and DOM callbacks share
  one decision per tap, so a delayed click cannot finish a new page's reveal.
  Afterwards lookup/media/link/popup operations retain priority; optional blank tap
  calls the same native navigation entry as swipe/keys. Native selection and restore
  locks apply to every entry.
- `ReaderProgressCount` is profile appearance state: Off, Characters or Pages.
  Profile reads, including restored backups, convert legacy visibility before
  decoding. Explicit counts take priority. English retains
  estimated words, other languages characters, including continuous mode.
  `ReaderPageIndex` supplies one-based book/TOC chapter progress and row labels;
  percentages, statistics, contents summaries, jump input and durable positions
  remain character-based. Pending counts show an ellipsis in progress and use
  language counts for rows; measurement failure records its original diagnostic
  and falls back until the next enable, open or layout change.
  Known indexes remain visible during chapter restore. `ReaderWebViewStateHolder`
  derives provisional progress from the navigation target (first/last physical page
  at chapter boundaries); actual page callbacks are scoped to the restore epoch.
  `ReaderPageBridge` checks both the loaded and expected document tokens, including
  while chapter cues delay the next load and the old document remains attached.
- The profile's Appearance → Progress tab controls whether `ReaderScrubber`
  is shown independently of the progress labels. The scrubber previews
  book-relative character targets using TOC anchor labels and the available
  page index. A TOC link to a textless chapter opener labels the following
  text until the next TOC boundary.
  Position zero can resolve to a cover entry that shares its character offset
  with the first text chapter. While the scrubber is expanded, the bottom chrome
  hides its playback controls and live progress. Top progress continues to show
  the current reading position. The preview uses its measured width to place its caret at
  the fill endpoint during the track's layout pass. The gesture owns its unpublished
  target until release. `ReaderWebView` validates the origin and restore epoch,
  then routes the changed target through the same history and bookmark path
  as Go To. Accepted manual movement clears the forward branch of jump history.
  `ContinuousScrollTouchListener` latches a pan across movement samples until the
  next touch, leaving native scrolling to the WebView.
- Reader chrome honors the profile's top/bottom progress position in and out of
  focus mode. Always-visible top progress reserves the space needed by the single
  focus label in both modes. Ordinary bottom chrome stacks book and chapter
  progress below the scrubber and anchors the menu above the entire control row.
  The statistics display settings reserve a row before session data arrives.
  The side buttons anchor to the bottom of the controls independently of the
  text height. The reader's back button matches its closed menu toggle in size
  and appearance. Material staggers its standard FAB menu items above the toggle.
  Books and Reader share their FAB components in `HoshiFabMenu.kt`.
  The loading, empty and populated library share one search entry position
  inside `MainTabScaffold`. The grid, snackbar and floating selection toolbar
  follow the search keyboard. Reader controls and full-screen image menus
  use `readerFabInsets` to combine physical cutouts with reader clearance
  independently of document layout.
  Books uses the app's primary container for its closed toggle and items and primary
  for its open toggle. The reader scopes those roles to the effective paper and
  text colors, including custom palettes, independently of the active light/dark slot.
  In E-Ink these use an outlined page surface and a solid inverse toggle.
  In focus mode, pinned bottom progress occupies one line in the safe area.
  These overlays preserve the WebView size and pagination when changing focus.
  While ordinary chrome is visible outside E-ink mode, the WebView covers
  the page edges with the reader's background color. Compose derives the
  backdrop depths from the chrome layout and stable system insets. A wide blur
  near each edge tapers off within a finer blur under the paper tint. Both
  effects end inside the edge overlay, leaving the center sharp.
  Document setup and same-document restores stage the backdrop before the
  first visible frame. When leaving focus mode on a visible page, Compose
  presents ordinary chrome after WebView reports the backdrop ready to draw.
  Focus mode keeps the backdrop geometry and makes it transparent. This paint
  effect leaves content geometry, native touch handling and lookup layers intact.
- `ReaderFabMenu` removes its items on destination selection and lets Material animate manual menu dismissal.
- `ReaderBottomPanel` hosts the reader menu destinations in Material modal sheets.
  Contents always opens fully expanded. Below 480 dp of window height, all reader
  panels skip the half-height stop. In taller windows the other reader menu panels
  open at half height and expand before scrolling. Material handles downward drags
  and flings after the content reaches its start. Horizontal controls get first
  use of sideways drags. The panel consumes unclaimed sideways drags before
  Material can turn their vertical movement into a sheet drag.
  Theme, Appearance, Sasayaki and TTS share form composables with the corresponding
  Settings routes. Each host supplies its own navigation and the existing settings owners
  apply changes. Book-specific media, matching and transport actions belong to the reader.
  The Advanced TTS route hosts the same `TtsTabbedPanel` as the reader, with the
  global enable switch above it. The Settings host shows the tabs once TTS is enabled.
  `TtsProviderPicker` owns one expanded sheet for source selection and configuration.
  Keep its list state while `TtsSourceForm` edits a cloud provider or custom service.
  Back and successful saves return to the caller, including direct entry from a
  voice error. Keep credential drafts local to the editor and out of saved state.
  Sheet height controls how much content is visible. Forms use the same layout at
  every height and start with their tabs, content, or playback controls.
  Contents, Appearance, Sasayaki and TTS use `ReaderSheetTabPager` for tab taps and
  horizontal swipes. The strip follows the current page, and each page owns its vertical
  scroll position. Contents and Sasayaki report the settled tab to the reader.
  `ReaderGoToSheet` keeps book search in the sheet window. The search icon beside
  Jump opens a top input with results below. Outside E-ink mode, only the header
  participates in the shared bounds transition. The pager stays composed but
  unmeasured during search, preserving the active tab and its scroll position.
  `ReaderGalleryTab` uses one pager position for the preview, count, strip and
  fullscreen selection. `ReaderWebViewStateHolder` owns the open image.
  `ReaderFullscreenImageOverlay` uses a separate window above Contents so Back
  returns to the mounted gallery. Opening from the page enters focus mode.
  Raster gestures and the SVG WebView share `ReaderImageControls`. Only an
  expanded action menu consumes Back before the viewer closes.
  `ReaderSheetTabPager` confines swipe navigation to its page content.
  `rememberReaderPagerSelection` uses the native Pager animation for adjacent
  panel tabs and any Gallery thumbnail. E-ink and nonadjacent panel tabs jump
  directly to the requested page.
  `ReaderSheetControls.kt` provides `ReaderSheetSliderRow` for Appearance,
  TTS and audiobook settings. Tick visibility is independent of step size.
  `ReaderSheetIntegerSliderRow` previews drags locally, commits on release and
  applies each button step to the latest value. Inside a page,
  `ReaderSheetSlider` gives track drags to the pager or list, handles track taps on
  release and gives thumb drags to Material. Outside the pager it uses the standard
  Material slider. The fixed audiobook timeline accepts drags across the whole track.
  `ReaderAudioPanelLayout` places the fixed player beside the tabs in wide windows.
  Contents and Audiobook share `ReaderChapterListRow`. Each caller supplies its own
  chapter selection, jump action and position label (book progress or audio start time).
  The sheet window allows the moving sheet and reader to draw behind the system
  navigation bar and forwards page and volume keys to the active reader handler.
  `ReaderHardwareKeyNavigation` handles volume key codes, including remapped
  E-ink buttons, only when a configured action applies. Leave headset and
  media keys to the system playback session.
  E-ink outlines enclose the handle's top safe-area padding, which still
  shrinks as Material moves the sheet below the status bar.
  Font and audiobook imports use the shared blocking progress overlay without
  changing panel height.
- `ReaderPageCounter` reads the layout cache as soon as the viewport and layout
  are known, only in Pages and paginated modes; cache hits publish page progress
  before visible document restore. Only a cache miss waits for reader readiness
  and the activity gate before creating a measurement WebView. Readiness changes
  alone do not restart fingerprint/cache reads; the synchronous restore cancellation
  hook is installed only for active measurement. Physical viewport changes restart
  publication to match Reader's count-state reset, even if CSS rounding leaves the
  persisted layout key unchanged. Its lifecycle cancels work on background, exit, book/profile
  or layout replacement. `ReaderPageMeasurementCoordinator` retains completed
  spines for the same layout; generations reject superseded results. One attached,
  transparent `ReaderPageMeasurer` runs on Main, sequentially reusing document
  preparation, styles, fonts and safe resources without interaction, playback,
  statistics, bookmark writes or reveal. Cancellation destroys that instance;
  never use process-wide WebView
  [`pauseTimers()`](https://developer.android.com/reference/android/webkit/WebView#pauseTimers())
  for measurement. `ReaderPageMeasurementScheduler` pauses hidden work during
  visible restore, touch/navigation and playback reveal. Restore completion alone
  permits immediate measurement; actual foreground input requires one quiet second,
  and a restore does not restart that deadline. The token-checked bridge reads a thread-safe activity snapshot;
  intentional pauses reset the idle measurement timeout. Page turns and gestures
  retain the in-flight document. Visible restore synchronously cancels and destroys
  that document before loading foreground content, because a JS gate cannot stop
  already queued native layout. Completed spines and known counts survive this
  cancellation; a restore generation also restarts work after a same-frame readiness
  transition. Cache hits bypass the scheduler and measuring WebView.
- `ReaderPageMeasurementResources` gives each immutable measurement instance a
  unique `/reader-pages/<uuid>/` URL namespace. Font, CSS and image responses in
  that namespace allow Blink resource-cache reuse across spines; HTML and errors
  receive no cache headers. Font URLs and relative EPUB resources share the namespace.
  Another measurement instance cannot resolve those URLs, so book/font replacement
  cannot reuse stale decoded resources. Ordinary root-absolute publisher URLs and
  remote-resource fallback retain `ReaderWebResourceBridge` behavior without added
  cache headers. This renderer cache is separate from the persisted page index.
  Visible and hidden pagination both measure after image setup and font
  readiness without a fixed delay. Hidden initialization skips the playback-only
  image-reference fetch.
- Page starts reuse `paginationMetrics` and normalized body-text offsets, querying
  individual character geometry only at page boundaries. Hidden pagination-metric and page-boundary
  scans yield between node batches (a 4 ms budget checked between batches) and consult
  the native foreground gate. Continuations use background-priority `scheduler.postTask`,
  with a closed-after-delivery `MessageChannel` fallback (timers only if neither API
  exists). Do not wait for a new idle period for every batch: it dominates total
  counting time even with an untouched foreground page. Visible pagination drains
  the same steps synchronously. DOM preparation and
  native layout remain synchronous, with activity gates between preparation phases. Page reporting derives
  the ordinal directly from the actual scroll offset, without forcing the deferred
  chapter-geometry scan before restore. The paginated scroll context caps turns,
  restores and jumps at the last whole-page boundary. Count reachable whole-page
  stops, including image-only pages and excluding the synthetic tail spacer.
  Duplicate offsets are retained; visible document-token
  callbacks report the actual page because characters cannot distinguish image
  pages. Known spine identities take precedence for row locations. TOC chapters
  retain existing character-boundary grouping, including shared image offsets.
  Text locations select the last matching page start, including offset zero after
  leading images; TOC spine entries explicitly prefer the first physical page.
- Injected `ReaderPageCountRepository` hashes book content/spine order and stable
  font contents on IO, and atomically stores only complete results under `cacheDir`.
  The key also includes viewport/density, layout settings, content language,
  WebView/system version and algorithm version; font-library revision invalidates
  only the session. `readerPageCountKey` uses the stable content-language ID rather
  than a runtime object's identity. Keep one latest layout per book, treat corrupt data as a miss,
  and exclude this rebuildable cache from backup/sync. Cache hits create no
  measurement WebView.
- `ReaderParagraphSettingsMigration` converts VN fields in profile JSON before enum
  decoding, including display migration and restored backups. New fields win,
  only new fields are written, and blank-tap false is preserved. Paragraph layout
  fields reload content; animation/speed/blank-tap updates do not. Character-based
  bookmarks, highlights and sync formats are unchanged.
- `EpubBook.tocChapterStarts` lazily caches sorted directory boundaries for that
  book snapshot. `EpubBookFacts` owns href/fragment resolution; `ReaderTocRange`
  queries the cached boundaries so page turns and statistics ticks do not rebuild
  the directory index. `EpubTocHrefIndex` indexes full paths and slash-delimited
  suffixes once, retaining the first spine match in either suffix direction.
  The Contents sheet reuses `EpubBook.contentsEntries` in directory order and
  selects the last entry starting at or before the current reading position.
  A copied or reparsed book owns fresh caches.
- `EpubBook.imageReferenceCounts` lazily caches original image references across
  distinct linear, non-navigation spine documents for that book snapshot; first
  access runs on a resource/loading worker. `ReaderWebResourceBridge` serves the
  counts at `/reader-media/image-references.json`. Shared media semantics start
  loading them during Reader initialization and wait for completion before
  cues/highlights and position restore. They suppress holds at three references
  without changing layout. TTS source extraction consumes the same counts,
  including background and cross-chapter barriers. Unknown counts preserve holds.
- `ReaderWebViewStateHolder` owns document/restore generations. Stale bridge
  callbacks cannot alter a replacement document. Renderer recovery preserves
  the latest accepted position and rebuilds WebView-local state. The appearance sheet
  updates its controls on each edit. Layout previews use the latest settings after
  taps settle, or immediately on dismissal, before starting a document restore.
  Font-size and margin sliders keep the value local during a drag and commit it on release.
- Reader navigation callbacks passed through Compose use lambdas when invoking
  local functions that capture changing values. Local function references can
  compare equal despite different captures, leaving `rememberUpdatedState` with
  a pre-load null statistics tracker or outdated settings.
- `HoshiReaderWebView` and `ReaderPageMeasurer` use the same feature-checked
  document-start script installation and removal in `ReaderWebAssets.kt`.
  Each WebView owns one script and removes it on release. The script defers
  book and chapter reader documents at the
  appassets origin, preserving the publisher's inline display property. Mode
  initialization resumes layout before measuring content geometry;
  the existing restore/visual-state gate still controls visibility. Unsupported
  WebViews retain the ordinary initialization path.
- DOM selection state owns the navigation lock. `blocked` is distinct from a
  chapter-boundary `limit` result.
- Reader, Dictionary and Process Text use the same iframe popup host and native
  service bridge. After reader restore, the popup host preloads the root iframe
  for the current popup URL and reuses it across word changes and continuous
  chapter boundaries. Nested popups have their own frames. Resetting a frame
  settles its pending bridge requests with null. The host accepts messages for
  the active popup ID from its own frame, and the frame accepts replies for its
  current popup ID. The host signals the iframe once content and selection
  geometry allow it to show. Initial glossary rendering yields at that point
  so the first dictionary can paint before the remaining sections are built. `popup.js`'s
  `hoshiPopupGeometry` owns CSS-zoom coordinates.
  It converts between unscaled layout coordinates and visual scroll/viewport
  coordinates. `popup-gestures.js` recognizes gestures through per-pointer events,
  including non-primary popup pointers when another document retains a touch.
  Reduced-motion scrolling sets `touch-action: none` on the popup root and its
  embedding iframe; ordinary scrolling keeps `pan-y`. Theme-only changes preserve
  popup DOM/history. `popup/popup-theme.css` provides shared Yomitan color
  variables for dictionary styles. The app's light or dark palette supplies
  the defaults, with E-ink overrides for text, borders and backgrounds.
  `LookupPopupThemeWebViewTest` compares the standard palettes with the pinned
  iOS CSS in `app/src/androidTest/assets/ios-reference/`.
- Popup entry requests use the current result key in addition to the frame ID.
  A term redirect prepares a result set with its first entry and publishes it
  after the iframe commits that key. Back and Forward report the iframe's
  resulting history counts. A Dictionary root lookup memoizes entry JSON on
  demand and reuses its result key and first entry across geometry and theme updates.
- `DictionarySearchSession` releases the WebView whose renderer exited.
  It rebuilds the active host from the latest accepted root lookup and its
  source offset, clearing browser history and child popups. A hidden tab
  defers WebView creation until reentry.
- Reader popup mining resolves word audio in the popup and starts in the reader
  scope once Android receives the request. Dismissal drops its reply without
  cancelling the job. Sentence audio is prepared independently for each request.
  Sasayaki clips use request-owned temporary files released after mining.
- Reader, Dictionary search and Process Text use `AnkiViewModel.popupUiState`
  to share the active profile's ordered term dictionary categories for exclusions
  and duplicate previews. Anki settings use `uiState` without starting this scan.
  `popup.js` derives escaped HTML ruby and bracketed readings from the same
  segments. Duplicate checks and Show Notes share the first-field preview and
  mining context. First-field previews and card creation resolve both selected
  glossary and popup text fallbacks from the current selection. Prepare extra
  definition and media inputs only for templates and fallbacks in use.
- Anki word audio is loaded before the repository's write lock. HTTP downloads
  have four-second connection and read timeouts, a 15-second total timeout,
  and follow the caller's cancellation. The direct Android client lock covers
  shared media writes and note creation. Optional synchronization runs after release.
- AnkiConnect mines from cached catalog metadata and one profile settings snapshot.
  `AnkiConnectQueue` publishes each note and its referenced media atomically in
  the app's private no-backup directory. Its destination is the profile ID and
  validated endpoint fingerprint. API keys come from current settings. Changing
  backend or address invalidates catalog bindings and leaves queued destinations intact.
- `AnkiQueueLifecycle` drives one serialized `AnkiRepository` sender while the
  process is foregrounded. The sender rechecks the destination before each
  upload and add, commits confirmed sends and explicit duplicates locally,
  and retains media when a note is rejected or its outcome is unknown. An
  unconfirmed add is retried in a later pass. Popup duplicate results merge the
  pending and remote checks, and browsing is offered only for remote matches.
  AnkiConnect settings and its queue have separate Settings-stack routes under Anki.
- `DictionarySearchSession` retains search/popup navigation history across tabs.
  Successful book opening resets it before book-profile activation; failed opening
  leaves it. The shared search field’s inner clear action refocuses the input and preserves
  lookup content and popup navigation. Closing search resets the session, dismisses the
  keyboard and reveals the stored lookup history. Dictionary and external
  lookup retain tappable source text even when a successful query has no matches.
- `DictionaryDeepLinkRequest` owns the `hoshi://search` format. `text` uses UTF-8
  percent encoding with literal plus signs. `mode=app` or blank text targets
  Dictionary through a pending request. Other searches open the overlay.
  Dictionary consumes pending requests when active, after syncing the effective
  profile from the shell's current `ProfileState`. The optional `profile` is a
  local ID. Reject unknown IDs without searching. Never activate a global or book
  profile from a link. `DictionaryRepository.ProfileLookup` isolates the native
  session, including redirects, kanji, styles and media. Its language and
  dictionary settings follow the requested profile. The overlay releases it
  on disposal. Dictionary releases it on reset, a new link, a profile change
  or ViewModel teardown. History stays global. Anki reads glossary images from
  the lookup session and keeps its own deck, templates and category settings.
- Ordinary Dictionary/Process Text queries ensure the existing native session is
  ready. The repository manages rebuilds for query-affecting mutations.
  UI observers refresh lists only. Anki category edits leave the session intact.
  The update service collects completed replacements, migrates references in
  every profile even if a subsequent check is cancelled, and restricts glossary
  template changes to term dictionaries. Profile changes invalidate readiness.
  `DictionaryRepository` captures one profile and its dictionary configuration for
  each rebuild, publishes that same identity with the ready session, and retries if
  the active profile changes during initialization. Committed manual and recommended
  imports invalidate readiness and notify the mutation coordinator, including after
  a later import step or configuration write fails. Manual directory commits share
  the repository's lock with lookup rebuilds and media reads, which reopen the
  installed media path. Rebuild failures leave readiness
  invalid so the next query retries; unchanged queries reuse the existing session.
  `DictionaryLookupQueryService` caches dictionary styles with the committed session
  under the same query lock. Failed rebuilds preserve the previous session and styles.
- `DictionaryLookupHistoryRepository` separately owns global original-submission
  history in `dictionary-lookup-history` DataStore. Only explicit Dictionary
  submissions and fresh external lookup requests write it; Reader lookup, popup
  selection/redirects and recreation/profile refreshes do not. Application-scoped
  serialized operations retain the latest 1,000 distinct trimmed texts and publish
  only persisted changes. Each submission replaces any exact match with its new
  submission timestamp. The first successful edit converts the previous string
  list atomically, keeping unknown dates null. `DictionaryLookupHistoryContent`
  groups entries by local calendar day and lists undated entries under Earlier.
  Resetting a search or opening a book preserves this
  history; only the empty Dictionary page displays it. Storage failures retain
  confirmed entries and report original diagnostics without blocking lookup.

## Integration boundaries

| Area | Contract to preserve |
| --- | --- |
| Anki | All mining/media/duplicates go through `AnkiRepository` and its backend. `AnkiDroidBackendFactory` binds each operation to the profile-selected AnkiDroid or kuma3 client; its package, provider authority, database permission, media grants and intents must agree. Provider-returned note URIs contribute only their ID; rebuild subsequent URIs for the bound client. Changing clients invalidates deck/model bindings and cached lists; fetch writes and permission callbacks reject stale profile/connection identities (including client revisions). Stable format IDs cross popup bridges. Render active note fields before reading their dictionary media. AnkiConnect uses the repository's content-hashed cover names to check the remote collection and falls back to upload if lookup cannot confirm a match. `{sasayaki-audio}` is audiobook-only; `{sentence-audio}` uses an associated audiobook cue or, without an audiobook, enabled TTS. A missing audiobook cue must not silently fall back to TTS. |
| Sync | Hoshi and TTU retain distinct provider protocols behind the shared transport/settings. Reselecting the current provider preserves active transfers, upload sessions and caches. `SyncStorage` applies atomic sidecar merges; Android-only profile/language/audio URI fields stay local. |
| Hoshi Drive state | State documents reference immutable generation files. Deletion wins within a generation; session deletions survive generations. Unknown versions block cursor advancement. Background work completes only after uploaded references are published. |
| Hoshi metadata failures | `GoogleDriveClient` retries replay-safe Hoshi metadata requests after I/O failures with at most four exponential backoffs (1/2/4/8 seconds plus jitter), releasing the HTTP slot before waiting. Ambiguous POST creates are reconciled by the next sync pass, never blindly replayed. Exhausted metadata and payload network failures stay on the affected book/pass and preserve pending state/cursors without cancelling healthy payloads; authentication failures stop the transfer run, as do explicit stop/reset and format failures. TTU and payload retry policies are separate. |
| Hoshi automatic retries | `GoogleDriveSyncManager.requestSync` gates new automatic requests through `DriveSyncRetry`; the first fresh network or native authorization-recovery failure per admitted request advances a monotonic deadline from 30 seconds exponentially to one hour. State checks, in-flight transfers and publication continue without consulting that deadline, so healthy uploaded references publish immediately. Failed book checks rejoin later state passes; failed payloads are not replayed within the same file pass. Manual requests and recovered network capabilities release the deadline immediately; successful idle completion resets outage history. Automatic diagnostics retain the first network failure and first authorization-recovery transition separately per outage. WorkManager owns persistent background retries and shares diagnostic suppression. |
| Hoshi reconnection | `GoogleDriveSyncManager.reauthorize` stops transport and persists root verification before accepting credentials, blocking lifecycle restarts until acceptance finishes. Before consuming an old cursor or starting payloads, verify the new authorization's root: the same root retains generations, file references and cloud placeholders; a different root follows the existing reset/attach flow. Priority reader downloads require a completed state pass and verified connection too; a superseded check cancels that download before looking up old references. Native recovery stays persisted until the manager saves a successful root check; entry points reconstruct verification from that auth marker before requesting tokens, including after process death. Recovery failures stop queued and priority payloads; same-root silent recovery needs no attach choice. Verification survives process death, offline failures and cache clearing. |
| Hoshi first attachment | Live named shelves count as local data even without books. A new association checks the Drive format and prompts before merging two libraries with data. If no choice is needed, clear stale deletion records before binding. Same-root verification keeps pending edits. Deleting an unattached book with sync disabled keeps live reading sessions and completion data. |
| Hoshi file transport | `GoogleDriveFileTransfer` owns cancellable OkHttp payload I/O and resumable uploads; metadata and TTU stay on `GoogleDriveClient`. Socket and response I/O retain `DrivePayloadNetworkIOException` classification through credential redaction; upload source and download destination failures remain local errors. `GoogleDriveSyncManager` stages downloads under `files/.drive-downloads/` (excluded from Android backup and device transfer), removes abandoned parts before the first transfer of a process, and atomically moves validated downloads into the book directory with regular app ownership. `DriveUploadSessions` atomically persists local-only session capabilities in `noBackupFilesDir`, never diagnostics or backups. Resume queries the server offset; completed responses survive until local file references are saved. Payload requests start at 4 MiB and adapt from confirmed bytes / full request duration toward 30 seconds, aligned to 256 KiB within 256 KiB–8 MiB; network failures reduce the next chunk. Source versions, connection resets and removed books invalidate sessions. |
| Hoshi EPUB downloads | A newer published EPUB in the same generation invalidates the previous published local copy even when the device misses the removal record. The state merge joins book work and stops the active reader before removing that copy. Bookshelf opens and resumed Reader routes check the stored file version before opening and download a known newer reference if needed. The manager parses the staged file outside the book storage lock. Publication validates the book identity, generation and file reference, writes chapter counts and translates the latest character bookmark to a chapter position while preserving its timestamp. Queued downloads and reader opens use this path. |
| Hoshi transfer queue | `BookTransferScheduler` shares the configured 1–8 book slots across uploads, queued downloads and priority reader downloads; the default is 8 and saved choices take precedence. Reductions drain existing work. `SyncTransferTracker` accepts identity-checked byte callbacks, uses a monotonic clock, and the manager publishes every 500 ms only while active. UI progress and effective speed are per file: useful progress since this attempt’s starting offset / elapsed payload time, including confirmation and retry waits, excluding preparation and duplicate retransmitted bytes. In-flight progress is provisional and can roll back on recovery; 60 seconds without payload or acknowledgement progress yields zero. `SyncQueueAccounting` combines each file pass’s completed payloads with planned sizes and live bytes by file version, deduplicating priority downloads against queued work. Archive covers with reading sessions contribute while waiting through a read-only session check. Queue planning rechecks file-task ownership after storage reads and starts a new pass if the previous owner drained. Each direction sums active effective rates and estimates remaining time as soon as total bytes and a positive rate are known and work can proceed. Interrupted rows retain confirmed upload offsets or received download bytes in memory, outside aggregate progress, until retry, invalidation or stop/reset. A failed priority EPUB download retains its error on the interrupted payload for display, independent of background retry state and reader diagnostics. Sync settings and the grouped queue share this state. The manager exposes ownership of the state pass separately from overall sync activity. Settings and the queue distinguish checking (including state publication) from other sync work. An empty queue only claims completion after a successful state check and idle sync. |
| Authentication | Hoshi uses native Google authorization or browser PKCE; TTU keeps device-code auth. Native `hasResolution` preserves the connected flag as `RecoveryRequired`, allowing automatic and manual retries plus explicit recovery/sign-out actions; only explicit sign-out/provider replacement clears that native link. Browser tokens stay under `noBackupFilesDir`; credentials and token bodies must not enter diagnostics. `NativeDriveAuthorization` preserves SDK error codes/causes and safe consent, token-presence, Play Services and network flags when authorization fails or requires resolution; HTTP 401 token invalidation is recorded without its token. Never dump authorization results, Intents, accounts or scope contents. Build configuration is in VALIDATION. |
| Reader sync | Flush pending local saves before reconciliation; suppress write-back during remote restore. `SyncStorage` reports audiobook changes against the persisted position/delay/rate under the storage lock; local snapshot echoes and timestamp-only updates must not seek live playback. Reader highlights refresh only when visible records change; reading back local snapshots or timestamps must not overwrite pending highlight edits in the UI. Remote deletion/replacement closes the reader after statistics/audio cleanup. |
| Backup restore | `BackupSettingsView` coordinates `HoshiBackupRepository` with sync: stop sync before Books replacement, reset bookkeeping on success, disable sync on failure before restarting the manager. |
| Playback | Sasayaki and TTS services own their Media3 player/session. Media3 manages foreground-service and notification lifecycle; controls use that session. Reader supplies presentation callbacks and explicit exit/stop. If the system stops the Sasayaki service while Reader is still attached, release the Media3 resources and pending transport work while retaining the attached controller, audio source, position and cue callbacks. The next explicit audio interaction connects to a new session. Playback and its notification start on explicit audio interaction. The Sasayaki process-local connection remains a documented refactor target. |
| Audiobook playback sliders | Delay, speed, and gain apply live as their sliders move. Delay and speed previews stay out of progress saves until the gesture ends, then use the existing playback save path. Playback starts through Media3, and the enhancement binds when Media3 reports a valid audio session. Completing the gain gesture saves the device-local gain to the book playback sidecar under the book storage lock. Progress saves and cloud reconciliation preserve that field without putting it on the sync wire. |
| Audiobook media controls | Sasayaki publishes standard previous/next commands in its Media3 player state so connected controllers retain both commands when the single-item audiobook timeline changes. The system media card uses the standard skip slots to keep their platform actions advertised. Standard skips and notification rewind/fast-forward all follow the configured Skip Action. The reader and audiobook panel display the controller's resolved `readerSkipSeconds` (null for cue navigation), including its fallback when no cues are available. |
| Media metadata | TTS and Sasayaki publish book titles, 512 px book-cover thumbnails and up to 160 characters of the current sentence. Cover source inspection and thumbnail reads run on IO, with file fingerprints, per-playback reuse and generation checks rejecting late artwork after book switches. Sasayaki resolves media sentences from audio position minus subtitle delay independently of Reader cue presentation, including paused seeks, match refreshes and detached Reader callbacks; gaps clear the sentence. Metadata-only Media3 item replacements preserve the audio source and transport state. |
| Reader presentation | `ReaderPlaybackPresentation` owns chapter/media traversal shared by Sasayaki/TTS. Reader interaction cancels pending presentation for both. During a manual page turn, a cue may update the current chapter's highlight only. The next cue can resume following. TTS presentation is a child of playback, so abandoning an image/restore resumes speech while pausing playback cancels both. Late Reader callbacks require the presentation to remain active. TTS document restoration only highlights without navigating or revealing. Playback and foreground resume may follow the sentence. Image holds require auto-scroll, including TTS background fallback. `ReaderLookupPauseState` owns lookup interruption/resume across popup replacement. |
| Paragraph audio | `ReaderParagraphPlaybackState` rejects stale page queries by request/document/restore generation and retains manual cross-chapter direction. `SasayakiPlaybackController` owns the transient `SasayakiPageRange`, independent of audition stops. Every accepted page-cue query replaces the range, including chapter jumps, restore and reflow; passive updates neither seek nor change transport. Forward turns seek/play, backward turns seek paused, and empty pages pause without seeking. As on iOS, page range only defines a stop boundary: crossing its end pauses before cue dispatch; it must never filter cue display or following by membership or current time. Resuming after a page-end stop can follow into the next page. The boundary persists in the service when Reader detaches. Disabling page advance, leaving paragraph mode, changing books, clearing matches or seeking outside the range clears it. When Sasayaki following moves to another page, Reader refreshes that page's range without seeking or changing the playing/paused state; following within the same page adds no query. |
| Transcription | `SasayakiTranscriptionCoordinator` serializes recognition, checkpoints and matching. Live matches stay in memory and take precedence over synced matches in the active reader. Completion, pause and failure finalize the latest successful match under the storage lock; only changed persisted matches notify sync. Deletion/replacement joins the task and suppresses final writes. Its work is process-bound; the reader-route VM pauses/saves on disposal. Process death retains the previous persisted match and transcript checkpoints for resumption and realignment. |
| TTS text | `TtsBookRepository` extracts full chapter source. `TtsText`/dialogue/replacement transforms preserve source offsets and original Anki text. Block boundaries delimit quote pairing; inline nodes, line breaks and images retain the current paragraph context. Paragraph-local paired outer Japanese, curly and ASCII double quotes create separate playback units alongside existing sentence/block boundaries; nested quotes and ruby spans remain intact, unmatched openers are discarded at paragraph boundaries and cannot leak dialogue roles, and Latin-word apostrophes do not close dialogue. Optional clause splitting handles commas, semicolons, ellipses and clause dashes with short-fragment protection in TTS only; Sasayaki transcription and stored matches are independent. The immutable segmentation setting travels through chapter/selection/navigation reads and chapter cache keys. All units share navigation, prefetch and sentence-pause behavior. Replacements operate per playback unit; full selections/Anki exports retain their selected text across units. Synthesis/cache is owned by `TtsAudioRepository`; distinct playback requests share a two-slot budget, identical audio identities serialize through reference-counted key locks, and cache clearing drains writers while a generation/barrier rejects obsolete work. |
| TTS transport | `TtsPlaybackController` queues ready units through `TtsPlaybackOutput` into the service-owned Media3 playlist, including ordinary chapter boundaries. Actual media transitions select the current unit; asynchronous Reader highlighting/following does not gate ordinary audio. Explicit sentence pauses and image holds remain barriers; `TtsBookRepository` retains trailing images and detects image-only intervening chapters. Queue exhaustion appends to the prepared player; manual navigation resets playback. Settings changes discard future units after reconciling the actual current token; segmentation changes capture the pending or reconciled source offset, pause, replace old position work and resolve the new cues without resuming. Reader cue preparation and WebView installation carry a generation to reject obsolete results, including a rapid switch back to identical cues; chapter extraction remains lazy until TTS starts. Other settings changes discard future units, and suspended prefetch rechecks its epoch and live queue tail before appending. Prefetch uses a bounded two-request pipeline within the configured sentence horizon, publishes results in source order without waiting for farther chapter discovery, and continues caching later units after a failed unit without skipping it in playback. |
| TTS preferences | `TtsRepository` resolves `TtsSettings` against the effective profile content language (including book activation), independent of UI locale. `TtsLanguageSettings` selects a source by ID (empty for automatic device selection). Its `TtsSourceSettings` entries own voice routing, synthesis options including custom audio format, rate, pitch, playback speed, prefetch and sentence pause. Controls capture the displayed language and source before suspension and transform the latest DataStore value without reselecting the source. Legacy preferences seed each language with the former selection and known source settings, including cloud services with only a saved connection. Only that selection inherits pitch, and older unscoped voice routes migrate to Japanese. Custom source creation selects it for the editing language. Protocol changes reset incompatible options across languages. Deletion clears that source everywhere and returns affected selections to automatic. |
| TTS providers | `TtsEngineRouter` dispatches installed, online and custom engines from that snapshot. Raw online/custom catalogs retain locale metadata and use a versioned source/connection cache; device catalogs and automatic engine selection are language-specific. Filtering matches catalog languages (Microsoft's primary locale), normalizes regional/script tags and ISO aliases including zh/cmn/yue, and uses the selected matching locale for synthesis. Microsoft secondary locales are retained as capability metadata. Microsoft catalogs prefer LocalName, DisplayName and FriendlyName in that order for display, shorten the standard Edge FriendlyName format, and use ShortName as the selection and synthesis ID. OpenAI-compatible services permit unknown/manual voices; unavailable UI placeholders cannot become VITS speakers. Previews require the active language, source and connection to match, while explicit connection tests can use unselected drafts. Language participates in synthesis identity, cancels preview/discovery and pauses playback; unsupported style/role controls are normalized per request. Voice discovery is separate from synthesis; playback speed/prefetch/delay are separate from synthesis identity. Online/custom synthesis permits two concurrent calls; device TTS retains its engine serialization. Playback synthesis retries transient network/timeout/rate-limit failures at most twice with 500/1000 ms backoff and any longer server `Retry-After`, releasing request permits during waits; cancellation and permanent errors are not retried. A fully read HTTP 200 synthesis response with zero audio bytes contributes no file across playback, preview and export; Google envelopes must parse successfully before this check. Partial nonempty audio, malformed payloads, empty authorization/catalog responses and empty responses with other status codes remain errors; Edge and device TTS retain their existing completion rules. Empty file lists use the existing silent-unit playback traversal, while all-empty preview/export fails with `EmptyText`. Background failures retain diagnostic history. Disabling TTS cancels work without deleting configuration. |
| Updates | Stable releases and manual previews have separate records/downloads. Stable checks select an exact versioned APK name in device ABI priority order. The stable manager serializes installed-APK cleanup with downloads. `UpdatePromptEvents` prepares the initial prompt key once on application IO. The prompt and update checks await that snapshot without blocking UI startup. Only the initial available release, a live automatic check or an existing downloaded APK can open the global prompt. Each automatic stable check tries the primary API and mirror fallback before deciding whether to retry. Only transient API failures get one WorkManager retry per startup job or daily run. A rate limit from any failed source ends the round when no source succeeds. Diagnostics retain the original terminal failure once per round. Manual About checks run immediately and show full error details in a dialog. Preview build identity is the full commit SHA. Only the foreground About session that confirmed a preview download may turn its stored completion result into a failure dialog or automatic installer launch, matched by download ID. Component publication is independent of APK releases. |

## Maintaining this map

Document ownership and update rules live in [AGENTS.md](../AGENTS.md#文档维护规则).
