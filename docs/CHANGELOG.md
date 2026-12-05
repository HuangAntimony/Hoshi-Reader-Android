# Changelog

What's new and fixed in Hoshi Reader Android.
Release notes before v1.3.0 are in [CHANGELOG_ARCHIVE.md](CHANGELOG_ARCHIVE.md).

## [Unreleased]

### Added

- Expand **Series** on the Books home to browse books by recurring titles or subtitles, including unnumbered books and separately numbered spin-offs that share a subtitle. Series cards follow the library sort, using the latest time a volume was opened or imported for **Recent**. Spine bookmarks show recognized volume numbers, inferred first volumes, or part labels such as 上 and 下.
- Choose **Edit series** from a book’s menu to change its series or volume, or select several books to add them to an existing or new series. Long-press the series card to rename it for current and future volumes or to remove it while keeping its books. Empty series disappear from the picker. Saving a book’s volume updates both the number in the editor and its position in the series.
- Long-press and drag a book in a custom shelf to preview the new order. In Spines view the cover folds back as you drag, and neighboring spines wrap across rows according to their widths. Release to save the order for Hoshi Drive sync, or choose **Reset order** from **⋯** to use the library’s sort setting.
- Choose or edit a completion date, including “Date unknown,” for local books and cloud books with a known length.
- When marking books as read or editing a completion date, you can remove their EPUB files from the device and from Hoshi Drive on sync while keeping covers and reading history.
- Select several books to delete their local copies when the corresponding EPUBs are available on Hoshi Drive.
- In **Spines** view, books share a height that scales with the shelf width, grow thicker with book length up to 250,000 characters, and leave room for two columns of title text even on thin books.
- Spines use cover colors and matching volume ribbons on standard displays, with monochrome artwork in E-ink mode. Two fine lines run across the top of each spine beneath any volume ribbon. Both modes use the same book sizes, enlarge short titles, and show a short progress bar above the reading percentage. E-ink mode uses a thicker, outlined progress bar so small amounts of progress stay visible.
- Even in the collapsed Reading row, tap a spine to open or select the book, swipe from a book or empty space to preview covers across rows, or hold a spine to keep its cover out while its menu opens.
- Boost or reduce playback volume for individual audiobooks. ([#181](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/181))

### Changed

- With recent sorting, the Completed shelf shows dated books first and follows the selected sort direction for them.
- In continuous mode, you can scroll and select text across chapters, and the page stays still when you swipe past either end of the book. ([#110](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/110), [#185](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/185))
- Drag a slider to set the font size or page margins, or use + and − to adjust them one step at a time.
- When you tap a word in the reader, the first dictionary definition appears while the rest of the entry loads, and tapping another word while the popup is open switches to it sooner.
- Long-press and drag an online or local database source in audio settings to change its playback priority.
- Tap **+** on the Books home to create a shelf or import books, or tap **+** inside a custom shelf to import files or a folder directly into it.
- From home or inside a shelf, tap **⋯** to select books or open **Library view**, where choices apply immediately, including reversing automatic sort order while keeping manually ordered books in place. A contrasting fill marks the selected layout, sort and cover option in E-ink mode. **Series Shelf** is on by default and keeps books on a series shelf out of **Unshelved** while enabled.
- Search your whole library from the Books home, where the field scrolls with your books and stays at the top while you browse matches grouped by shelf in your chosen layout.
- In Dictionary’s compact search field, tap the inner **×** to type another word while keeping the current definition, or the outer **×** to close the keyboard and return to lookup history.
- When selecting across shelves and search results, unselected books dim, the title shows your total, **Select all** adds the books in the open custom shelf or series, and **⋯** lets you move, mark, or delete the whole selection.
- Moving or deleting the last book in an open shelf returns you to the Books home, where you can reopen the empty shelf to import more books.
- Open **Move** to choose or create a shelf for one or more books. If the destination disappears before the move is saved, the books keep their current shelves.
- Long-press a book to change its profile or reading status directly from its menu.
- Under smaller section headings, shelves stay in a cover grid and compact book rows show a title, a lighter author name, and a reading percentage that becomes a check circle during selection. Grid covers show a completion checkmark for books marked read.
- Book, shelf, and series names use slightly smaller text, and rows of shelf or series cards grow only when a name wraps to a second line.
- Library rows sit closer together in every layout, and grid view uses smaller percentages with less space around the progress bar.
- Grid view fits three books per row on more mid-sized screens with side navigation.
- Books use flat covers in E-ink mode and show page edges and binding on standard displays, including in shelf stacks. Expanded shelf and series stacks use full-size cover images for all three books.
- In grid, list and spine views, covers show a plain background while loading, and books without cover art show their title and author on a cover the same color as their spine.
- Reading starts expanded on a cold launch, and you can tap the Reading or Completed heading to toggle its books in place.
- Reading, Shelves, Series, and Google Drive show previews when collapsed, and you can expand Shelves or Series by tapping the preview row or expand Reading by tapping a thumbnail in grid or list view.
- Long-press a shelf to drag it into place, or hold still for a menu that offers Rename and Delete, leaves the library at normal brightness, and closes when you drag.
- Long-press a dictionary to start reordering it, and swipe it sideways to reveal its delete action.

### Fixed

- A library with only empty shelves now asks how to combine with an existing Hoshi Drive library. When setup can proceed without asking, old local deletion records no longer remove books or shelf data from the new library.
- New, renamed, and deleted shelves update in place after saving, even in a large library.
- Imported EPUBs show the tagged author when an illustrator or another creator is listed first.
- Books imported before Android recorded authors now show the author from the local EPUB when available.
- Syncing from Android preserves completion dates recorded on another device.
- Downloading a Hoshi Drive book restores its reading position to the corresponding chapter, whether you download it in advance or open it directly.
- When a book’s EPUB is removed and reimported on one device, other devices open the replacement even if they missed the removal.
- Open a Hoshi Drive book once its download finishes, and see book and local-copy deletions update in place.
- Dragging a dictionary to the edge of the list scrolls to offscreen entries, and releasing it places the card in the highlighted slot.
- The previous and next buttons on Bluetooth headsets and car controls now follow your audiobook **Skip Action** setting. ([#186](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/186))
- About now shows a dialog when a manual update check fails and no longer repeats old preview download errors when you return.
- With **Split into short clauses** enabled, text-to-speech also splits at ellipses and long dashes.
- When a word has multiple pronunciations, local audio lookup prefers recordings that match the dictionary reading and still honors the priority of sources that list only spellings.
- If Android stops audiobook playback in the background, you can resume in the open book with sentence underlining and automatic page turns working again.
- Transcription can start on M4B audiobooks with a damaged first audio frame, keeping subtitles in sync with the narration. ([#183](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/183))

## [v1.5.0] - 2026-11-10

### Added

- Read books aloud using device, online, or self-hosted text-to-speech with voice previews, separate narration and dialogue voices, custom pronunciation per book or across your library, and sentence audio export to Anki via `{sentence-audio}`.
- Sync your library and reading activity with Hoshi on iOS through Google Drive and download books on demand, even on devices without Google Play Services.
- Show reading progress in pages for the current chapter and the whole book.
- Use dedicated Chinese and Korean profiles with automatic profile switching by book language, pinyin grouping for Chinese, and lookup of inflected Korean words.
- App language switching now works on Android 8–12.
- Mark books as read from the bookshelf, or choose **Mark Unread** to reset a book’s reading position and statistics.
- Use kuma3 Anki to create cards.
- Enable **Exit Reader on First Back** to leave the reader with one Back action.
- Revisit or delete up to 100 recent dictionary searches, including lookups from other apps.
- Use a local word-audio database from its original location to save storage.
- View and export recent errors and crash reports from Diagnostics.

### Changed

- Replace Visual Novel Mode with Paragraph Mode, which centers text and offers animated text reveal, sentence limits, and tap-to-advance.
- Use an optional sentence replay button and see the current sentence and book cover in system media controls for audiobook and text-to-speech playback.
- Improve Japanese audiobook transcription with more accurate matching for repeated passages and resumable model downloads.
- Browse Statistics with previous and next buttons and see the current period update automatically as the date changes.
- Edit individual reading sessions in Statistics and count reading time on the correct day when a session crosses your daily reset.
- Reimport a dictionary ZIP to replace the installed dictionary with the same title and type.
- Preserve more of the original EPUB layout, including blank space and image margins.
- Recommend LINE Seed JP and replace BIZ UDPGothic with BIZ UDGothic.
- Find updates more easily in About, including the option to install the latest development preview.

### Fixed

- Play local word audio for capitalized terms when the recording uses the lowercase spelling ([#177](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/177)).
- Keep the line you tap in the Custom CSS editor visible when the keyboard opens ([#126](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/126)).
- Open books with long chapters or large tables of contents faster and keep page turns responsive.
- Refresh progress and recent reading order promptly when you return to the bookshelf.
- Prevent duplicate shelf names from disrupting book assignments.
- Restore missing illustrations and covers in more EPUBs.
- Hide the status bar when viewing an illustration fullscreen.
- Fix clipped text and position drift in continuous reading.
- Keep selection controls usable across paragraphs and fix highlighting around furigana.
- Keep lookup buttons visible and audio menus inside the popup.
- Recognize more Japanese inflections and keep names with middle dots intact in lookups.
- Avoid repeated error messages when automatic update checks fail.

## [v1.4.0] - 2026-09-24

### Added

- Transcribe Japanese audiobooks on-device, with downloadable models, performance presets, pause/resume and subtitle matching while reading.
- Import multiline subtitles and export partial or complete matches as SRT.
- Configure lookup frequency sorting per profile.
- Preserve furigana in highlights; select an exact highlight to recolor or remove it.
- Choose global light/dark palettes, custom reading colors, interface accents and app-wide E-ink optimization.
- Archive deleted-book statistics, restore them on reimport and edit daily records.
- Browse calendar and all-time statistics with comparisons, averages and goal history.
- Use Anki tag placeholders such as `{document-title}` and `{expression}`.
- Long-press a lookup audio button to choose a recording for playback and Anki.
- Tap source text above Dictionary or shared lookup results while retaining sentence context for Anki.
- Choose Off, Dimmed, Toggle or Hidden furigana display.
- Show, blur or hide book covers, and optionally hide collapsed-shelf thumbnails.
- Add dictionary categories, category-aware Anki fields, Kanji lookup, stroke-order fonts and more complete pitch accents.
- Download Japanese reader fonts with family, variant and weight choices.
- Navigate popup terms with volume keys and open lookups through `hoshi://search?text=...` links.
- Explain when AnkiDroid can be used directly without AnkiConnect.

### Changed

- Keep display settings global across profiles and use consistent theme colors and clearer E-ink selections throughout the app.
- Simplify Statistics around daily goals, reading time, heatmaps and period charts; move its settings into the always-visible Stats tab.
- Clearing Dictionary search now opens the keyboard while preserving results and history.
- Use JapanesePod101, LanguagePod101 and Jisho as independently configurable default word-audio sources.
- Always export dictionary images to Anki as media files and translate the selected-glossary fallback label into Chinese.
- Make book search literal, show full sentence context, return up to 100 results and mark the selected result.
- Align reader line spacing more closely with iOS and include surrounding Japanese punctuation in Sasayaki highlights.
- Highlight the current audiobook chapter in Contents and apply Recent/Title sorting to Google Drive books.
- Use low-memory dictionary imports for automatic updates.

### Fixed

- Keep Sasayaki paused while switching between lookup words and preserve Dictionary history across tab switches.
- Prevent Unicode-equivalent AnkiDroid duplicates and restore duplicate-note search with AnkiDroid 2.25.
- Continue dictionary import batches after errors and identify each failed file.
- Show recoverable errors for unreadable books and restore Reader after a renderer crash.
- Keep cached Google Drive books visible during temporary automatic-refresh failures.
- Count Korean consistently in progress, search and subtitle matching while excluding furigana fallback text.
- Confirm before resetting dictionary CSS and keep large lookup popups and compact labels usable.
- Preserve text and images in unusually formatted EPUBs, including inline character images and their fallback text.
- Restore iOS backup files despite filename variations and import long, non-Latin book titles.
- Match subtitles immediately after SRT selection and fix transcription setup for some M4B and Ogg Opus audiobooks.
- Open EPUBs that previously stayed on the loading screen and keep pitch accents aligned when entries wrap.

## [v1.3.3] - 2026-08-13

### Added

- Center the current chapter when opening Contents or the Sasayaki chapter list.
- Enable or disable individual local audio sources while preserving their order.
- Import Ogg Opus audiobooks with metadata and chapters, and show audiobook duration before playback.
- Adjust the paginated/VN swipe threshold, including disabling swipe page turns.
- Create up to three Anki formats with independent icons, decks, fields, tags and duplicate states, with copy and confirmed-delete actions.
- Find existing Anki notes from per-format lookup buttons.
- Add precise cloze fields, numeric pitch graphs and advanced glossary mapping options.

### Changed

- Increase the default popup size to 500 × 500 dp and maximum configurable height to 1000 dp.
- Align Lapis, Kiku and Senren field presets with iOS.

### Fixed

- Import supported files with `#` or `?` in their names.
- Keep reduced-motion popup scrolling within the visible screen area.
- Restore Contents and fragment jumps for EPUBs with nested navigation documents.
- Prevent staggered multi-touch taps from turning pages.
- Support large book IDs in Google Drive sync and TTU backups.
- Keep lookup available on Sasayaki-highlighted VN text.

## [v1.3.2] - 2026-08-04

### Added

- Create a shelf while moving selected books.
- Add a reader image gallery and chapter-based progress in Reader and Statistics.
- Configure the daily statistics reset time and pause tracking while sheets or fullscreen images are open.
- Publish the current cover to the lock screen, a PNG file or supported iReader screen savers, with Fit, Fill and Stretch modes.

### Changed

- Expand Sasayaki delay to ±4 seconds and playback speed to 0.5–3×.
- Rename Go to as Contents, order its tabs as Chapters/Highlights/Gallery/Search, and remove overscroll deformation.

### Fixed

- Preserve progress and lookup offsets around numeric HTML entities.
- Refresh manual bookshelf sync in place and improve repeated cover scrolling.
- Remember Contents and Sasayaki tabs during the reader session.
- Keep VN lookups and Anki sentences complete across screen boundaries.
- Prevent exported Anki media from overwriting different files.
- Preserve dictionary order when merging inflected lookup results.
- Avoid incorrect statistics when Sasayaki jumps to the previous chapter with image holds enabled.

## [v1.3.1] - 2026-07-11

### Added

- Configure Reader's top safe area height.

### Changed

- Improve lookup ranking and normalization of iteration marks, full-width numbers and emphatic text.
- Raise daily goal limits to 200,000 characters and 12 hours.

### Fixed

- Keep Statistics visible after enabling it and refresh book covers when changing date ranges.
- Keep lookup highlights within the selected word near ruby.
- Prevent VN vertical text from jumping columns after ruby.
- Keep long-pressed volume keys paging or seeking instead of changing system volume.

## [v1.3.0] - 2026-07-01

### Added

- Add full-library Statistics with habit summaries, calendar ranges, per-book totals, daily/weekly goals and an Advanced visibility switch.

### Changed

- Open Go to on Chapters, followed by Highlights and Search, and focus the search field when selected.

### Fixed

- Prefer exact expression-and-reading local audio matches.
- Read M4B metadata when Android's metadata reader returns empty.
- Improve VN media, highlights, vertical layout, punctuation and lookup alignment.
- Respect vertical padding in VN and continuous modes.
- Prevent lookup crashes on supplementary-plane kanji such as 𠮟.
- Preserve Sasayaki image holds during fullscreen viewing and avoid repeated holds in continuous mode.
