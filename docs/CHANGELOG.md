# Changelog

What's new and fixed in Hoshi Reader Android.
Release notes before v1.3.0 are in [CHANGELOG_ARCHIVE.md](CHANGELOG_ARCHIVE.md).

## [Unreleased]

### Added

- In **Settings → Advanced → URL Scheme & External Lookup**, choose a profile and where results appear, copy or test the lookup link, and learn how to look up text from other apps.
- In **Diagnostics**, tap **Copy all** to copy one record and its full saved stack trace, even when the preview is shortened.
- Diagnostic details and exports show the recorded app and device versions for crashes and runtime errors when available, and the current versions for other process exits.
- Hold and drag the reader’s progress bar to preview destinations and chapter titles, including illustrated chapter openers, or hide it under **Appearance → Progress**.
- In paginated reading, choose **Curl**, **Card** or **Off** under **Appearance → Layout** for page turns within and between chapters, flick again to speed up a turn, or swipe back to reverse it. ([#91](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/91))
- In **Paragraph Mode**, turn off **Center Text** under **Appearance → Layout** to start short passages at the left in horizontal writing or at the top in vertical writing.
- Japanese lookups now recognize historical spellings (思ふ → 思う) and emphatic negatives (聞きやしない → 聞く).
- In Anki card formats, search and insert handlebars into fields and tags, replace selected text, and tap an info icon to see what a handlebar adds to the card.
- Use `{furigana}` to show readings above kanji on Anki cards, or keep `{furigana-plain}` for readings in brackets.
- In **Settings → Anki → Advanced**, choose what `{popup-selection-text}` inserts when you haven’t selected text in the lookup popup.
- Create AnkiConnect cards while the server is offline, then tap the **Send Now** row or remove individual cards in **Settings → Anki → Waiting to Send**.
- Choose **Grid**, **List**, or **Spines** in **Library view**, and swipe across spines to preview covers.
- Enable **Volume Keys Page Through Library** in **Settings → Behavior** to page through books, shelves and search results, picking up at the first row cut off at the bottom or moving one row at a time when a row is too tall to fit.
- Browse automatically grouped **Series** that follow your library sort, with recognized volume numbers shown on book spines.
- Find and name series with keyboard language hints from your profile, clear the filter with ×, edit volume labels, assign several books to a series at once, and remove series while keeping their books.
- Long-press and drag books to set a custom shelf order that syncs with Hoshi Drive, or long-press the shelf in **Books** or search results and choose **Restore library order**.
- Tap the **Completion date** row to set or edit the date for local books and cloud books with a known length, or turn on **Date unknown**.
- Remove EPUBs from your device and Hoshi Drive when marking books as read or editing a completion date, while keeping covers and reading history.
- Delete local copies of several books at once when their EPUBs are available on Hoshi Drive.
- Boost or reduce playback volume for individual audiobooks. ([#181](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/181))

### Changed

- In **Appearance → Layout**, the **Disable Swipe Page Turns** switch replaces the distance slider and keeps swipes off if you previously set the distance to zero.
- Books now uses the EPUB and cover paths saved with each book and no longer repacks unpacked EPUBs or generates missing book IDs during upgrades.
- Direct upgrades no longer import Android preferences from before v0.3.0 or move pre-v1.2.0 reading, dictionary and Anki settings into profiles.
- If your Anki settings still use the single-format layout from before v1.3.3, you’ll need to set up your card format again.
- Automatic update checks no longer inherit the automatic download setting from before v0.6.2.
- Stable update checks now offer only APKs that match the release version and a processor architecture supported by the device.
- Switch tabs from any Settings page and return to the same page when you switch back.
- Tap the active **Books**, **Statistics** or **Settings** tab to return to where you left off on its main page.
- Related settings appear in groups, with arrows for subpages and external link icons for browser links.
- In E-ink mode, each group of rows in Settings and the reader has a single rounded outline and inset dividers.
- Find **Report an Issue** under **Hoshi Reader Android** in **Settings → About**.
- In **Settings → Advanced**, **Syncing** and **Backup** appear together, with **Book Cover Lock Screen** and **Language** in separate groups.
- **Settings → Behavior** groups volume key shortcuts, reading options and app preferences separately.
- Simple edit dialogs use a filled **Save** button and a text **Cancel** button, with destructive actions in the theme’s warning color.
- Anki templates and TTS pronunciation rules open full screen on narrow screens or in a centered dialog on wider screens, with **✓** to save and **×** to close.
- In **TTS**, choose sources and voices from grouped lists, preview voices without selecting them, and tap a pronunciation rule to edit it.
- **TTS** remembers your last source for each language and restores that source’s voices, speech rate, playback speed, pitch, preloading and pauses when you switch back.
- If you close a TTS rule with unsaved edits, you can return to the form or discard the changes.
- In **TTS → Source**, edit cloud providers and self-hosted services in the same panel and return to your place in the list after saving or going back.
- Choose **Cancel** or **Delete** before removing a dictionary, a custom pronunciation rule, a reading session or a saved highlight from **Contents → Highlights**.
- In **Syncing**, account actions appear with the connection status and **Queue** appears only when there are transfers to view, including failed ones.
- **Theme** opens with your current choices, and during short waits for other Settings pages the previous page stays visible until the new one is ready.
- The main tabs use a short bottom bar with labels below or beside the icons, switching to a side rail in wide windows with enough height. The selected tab has a solid icon and the others have outlines.
- **Books**, **Statistics** and **Settings** titles start on the left and center as you scroll. In short windows or E-ink mode, they stay centered.
- When you open a shelf, a series or a book’s reading records, long titles can wrap to two lines and collapse to one as you scroll. Short windows and E-ink mode keep a single line.
- Outside E-ink mode, the main navigation highlights your selection with an animated pill while the page switches immediately.
- Controls across the app now use Material 3 Expressive motion. In E-ink mode, they update without transitions or tap ripples.
- Drop-down menus keep the highlight and right-hand check on the previous choice as they close and show the new choice when you reopen them. In E-ink mode, text and background colors switch together.
- Long lists of shelves, series, fonts and other choices scroll within a smaller panel so you can still see the surrounding page.
- In custom themes and highlight settings for audiobooks and TTS, each color shows its hex code below its name and a preview on the right.
- The color editor shows a live preview inside the hex field and fits each slider beside its label and value when space allows.
- TTS options, **Background Audio**, **Collapse Dictionaries → Mode** and **Hide Furigana** show the current choice below the setting name and open a menu when you tap anywhere on the row.
- Tap the **Skip Action** row in Audiobook or the **Icon** row in an Anki card format to open a menu with the current choice marked.
- In **Book Cover Lock Screen**, a pencil marks the **Export file** row where you can change the destination.
- Theme switches now show their state on neutral rows, and single-choice settings keep the selected button visible when disabled in E-ink mode.
- Use tabs to switch dictionary types and reading statistics ranges.
- Outside E-ink mode, an animated shape appears when a book or page takes a moment to load, and downloads, imports and transcription use wavy progress bars.
- When you first open **Statistics**, charts appear once your reading totals are ready.
- In **Statistics**, see today’s character count and reading time alongside your progress ring and tap **Daily Goal** next to **Today** to edit your target.
- Swipe the reading time chart or tap an arrow several times to move through periods, with the date, totals and books updating together when the chart stops.
- **Statistics** shows streaks and your best day in separate cards and groups reading totals below the chart.
- In wide landscape windows, **Statistics** shows your daily goal alongside reading time and books, with each column scrolling independently.
- Switching between one and two columns in **Statistics** keeps the book list expanded and remembers your scroll position in each layout.
- Open **Settings → Statistics** to edit the daily reset time and recording preferences.
- Tap a book in **Statistics** to edit reading sessions grouped by your daily reset time, with the newest days and sessions first.
- Opening a book marked as read or turning its pages no longer starts tracking automatically, but you can still start it manually.
- In **Settings → Dictionaries**, tap the floating **+** to import dictionaries.
- The floating **+** buttons in **Books**, **Dictionaries** and **Profiles** share the same size and motion, hiding as you scroll down and returning as you scroll up.
- In **Dictionaries**, find **Custom CSS** directly above **Settings**, between downloads and updates.
- The last dictionary update date and time appear below **Last Update**.
- During imports in Books and Settings, the progress overlay blocks tab switches and back navigation and dims the screen except in E-ink mode.
- Long-press a book for a scrollable menu with dividers between tasks, a submenu for manual sync and **Unread** marked as a reset action.
- Choose the top or bottom of the reader for progress that stays visible in focus mode.
- With progress set to the bottom, the reader shows book and chapter progress on separate lines below the bar.
- The reader’s larger Back and menu buttons sit above the bottom safe area, avoid camera cutouts and follow your paper and text colors, including custom palettes.
- Progress and reading statistics use larger text while the reader controls are visible.
- Tapping the reader menu button opens or closes its shortcuts one by one, and choosing a shortcut closes the menu immediately as its panel opens.
- The reader menu shows a list for **Contents**, a speaking person for text-to-speech and headphones for audiobooks.
- Playback buttons distinguish sentence jumps from timed skips, with the interval on the buttons for 5, 10 and 30 seconds.
- In E-ink mode, floating buttons use black and white, with bold outlines on the floating **+** in **Books**, **Dictionaries** and **Profiles** and solid close buttons in floating menus.
- With E-ink mode off, text behind the reader’s top and bottom controls gradually softens and fades into the paper color.
- The title at the top of the reader uses larger, bolder type and stronger contrast in the built-in palettes.
- On phones, **Appearance**, **Theme** and playback settings use the same side margins in the reader and Settings, and each **Appearance** tab ends with its last setting.
- In **Appearance → Text**, **Font**, **Variant** and **Import Font** appear together, and tapping anywhere on **Import Font** opens the file picker.
- Tap or swipe between tabs in Contents, Appearance, Audiobook and Text-to-Speech. Outside E-ink mode, tapping a neighboring tab slides to it, while farther tabs open directly.
- The reader and Settings share the same preference controls, including paper previews and full-width choices for text direction and reading mode in Appearance.
- In **Settings → Advanced → TTS**, tap or swipe between the same tabs as in the reader, with the global TTS switch above them.
- In Audiobook Resources, tap **Transcription** or **Subtitles** to switch matching methods. Swiping still moves between the main audiobook tabs.
- Audiobook and text-to-speech players emphasize play and pause between two smaller skip controls. Long text-to-speech titles wrap across the card. When narration starts, a replay button appears beside the current sentence without shifting the controls. The player card, current chapter and playback errors use distinct theme colors.
- Tap or drag anywhere on the audiobook timeline to seek. The played portion forms a wave during playback and flattens in place when you pause or drag. In E-ink mode, the wave stays still as the handle advances.
- In **Contents**, the title has its own row above the book and chapter progress, with a curved arrow beside search to jump to a word or character.
- Contents and Audiobook highlight the current chapter in shorter rows that let long titles wrap, and audiobook rows show the start time.
- On any **Contents** tab, tap the magnifying glass to search at the top of the panel, × to clear the query and results, or the back arrow to return to your previous position.
- **Contents → Gallery** shows your position as you browse and returns to the same illustration when you exit full screen. Tapping a thumbnail slides to that image outside E-ink mode.
- Full-screen illustrations have a **⋯** menu for copying, saving and sharing at the bottom right and a close button at the bottom left.
- Tap a full-screen illustration to hide or show the buttons, which also hide automatically when you zoom in.
- Double-tapping a full-screen image now animates the zoom unless E-ink mode is on.
- Drag any edge of a zoomed image toward the center to read text near a camera cutout or curved screen edge.
- In paginated reading, illustrations are now centered when they have a page to themselves.
- Tap an illustration on the reading page to open it full screen and return to the page in focus mode.
- Scroll through the current session, today’s totals and all-time totals in a single reader Statistics panel.
- Contents opens full screen with a shorter pause for long chapter lists, and Gallery previews keep their size as you drag the panel down.
- Other reader panels open fully in short windows and at half height in taller ones, keeping the same layout as you expand them.
- Sideways swipes keep the reader panel at its current height, and a long downward swipe from the top of the content can close it.
- Font and audiobook import progress stays visible even when the reader panel is only halfway open.
- Edit a reading session in a centered dialog that keeps the background undimmed in E-ink mode.
- In E-ink mode, opening **Library view** leaves the background undimmed.
- In E-ink mode, reader panel outlines follow the panel edge as it expands behind the status bar or moves down.
- Anki’s template editor now shows all handlebars by default and lets you choose whether to include dictionary names, tags and numbers when inserting definitions.
- In **Settings → Anki → Advanced**, tap a dictionary to change the category shown below its name.
- In **Settings → Anki**, tap **Fetch decks and note types** below the selected Anki app or connected AnkiConnect server.
- Open **AnkiConnect** to edit the address and API key, or use **Connect** on the Anki page to retry a failed connection.
- In continuous mode, you can scroll and select text across chapters, and the page stays still when you swipe past either end of the book. ([#110](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/110), [#185](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/185))
- Books with lots of furigana can open faster in vertical continuous reading on Android WebView 158 and later.
- In **Appearance**, **TTS** and **Audiobook**, each settings slider shows its value above the track on the right.
- Swipe across a settings slider inside a tab to switch tabs, drag its handle to adjust the value, or tap its track to set it directly.
- In **Appearance**, + and − adjust font size and margins one step at a time.
- When you tap a word in the reader, the first dictionary definition appears while the rest of the entry loads, and tapping another word while the popup is open switches to it sooner.
- With **Volume Keys Navigate Popup Terms** on, you can also jump between dictionary definitions after tapping a kanji in the reader’s lookup popup.
- In **Books**, tap the magnifying glass at the top left to search the library and see matches grouped by shelf or series in your chosen layout.
- Get a keyboard language suggestion from your profile when searching the library or inside a book, naming books or shelves, or editing custom pronunciations.
- The **Dictionary** search bar stays at the top and expands on focus in narrow windows.
- Returning from a shelf or series restores your search results without reopening the keyboard. To return to your place in **Books**, tap the back arrow inside the search field or tap the blank area of an empty search.
- **Library view** and multi-select stay at the top right as you browse books, open a shelf or series, and search.
- During multi-select, **Select all** replaces the sliders and you can keep searching.
- Tap **+** at the bottom of **Books** or in the side rail to add books or create a shelf.
- When you page through **Books** with the volume keys, the floating **+** stays hidden until you reach the top or scroll back by touch.
- If your library fits on one screen but the floating **+** covers the last row, swipe up or use the next-page volume key to hide it.
- At the end of **Books**, the last row stays in place when the selection toolbar replaces the bottom navigation bar.
- Once you select a book, a floating toolbar shows the selected count and batch actions at the bottom or opposite the side rail on wide screens, with an outlined, page-colored background in E-ink mode.
- Select books across shelves and search results to move them, set a series, mark them as read or unread, or delete them together.
- Import files or folders directly into a custom shelf with **+**, or create a destination shelf from **Move**.
- **Library view** settings apply immediately, with buttons for ascending or descending order and switches to hide the **Series** and **Completed** sections.
- **Reading** starts expanded, **Completed** expands in place, and collapsed shelf and series sections show cover previews.
- The library uses tighter rows, stacked covers for shelves and series, and three grid columns on more mid-sized screens.
- E-ink mode uses flat covers and outlined spine progress bars, and previews dragged shelves and books in their destination slots.
- Long-press a book to see its full preview and action menu even when it’s partly offscreen, with both the angled cover and spine visible in **Spines** view.
- **Dictionary** groups your last 1,000 distinct searches by day and lists older searches without dates under **Earlier**.
- Clear the Dictionary query to type again while keeping the definition, or close search to return to lookup history.
- Long-press and drag shelves, dictionaries, or word audio sources to reorder them, and swipe a dictionary to reveal **Delete**.
- Tap anywhere on **Import android.db** in Word audio to choose how to import the database.
- Word audio asks for confirmation before deleting a custom source or database copy, or unlinking the original file.
- Open **Add Source** at the top of Word audio to enter a name and URL, with a message if the URL is already in use.
- The custom pronunciation list keeps a labeled **Add replacement** button after you add your first entry.
- Tap anywhere on **Duplicate This Format** in Anki or **Copy code** during Google Drive authorization.
- In **Settings → Profiles**, tap the floating **+** to create a profile without scrolling to the end of the list.

### Fixed

- In short windows, opening **Daily Goal** in **Statistics** no longer changes the selected value on its own.
- In E-ink mode, opening a confirmation, alert or edit dialog no longer dims the screen behind it.
- You can retry a failed EPUB import without the app reporting success while the book file is still missing.
- Selecting the current sync provider again keeps transfers running and preserves upload progress.
- Anki tags and fallback choices keep working when a dictionary changes its name during an update.
- When you haven’t selected a definition, Anki cards can use audio or the book cover as the fallback for `{selected-glossary}`.
- In wide or landscape windows, all four main tabs keep content and controls clear of system buttons and camera cutouts.
- Switching tabs or opening a book or lookup during startup keeps your choice even when **Open last read book on launch** is enabled.
- Opening the library or another book no longer replaces a book’s unreadable metadata with a new identity.
- When deleting books, **Cancel** and **Delete** appear together at the bottom of the dialog when both fit on one line.
- Tap anywhere on the **Sync Now** and **Download All Books** rows in **Syncing** when the actions are available.
- Lookup history no longer jumps down when you first open **Dictionary** after starting the app.
- Switching back to **Books** could briefly freeze scrolling when dictionaries were installed.
- When you open a book, the covers stay in place until the reader appears.
- Open very large illustrations full screen from the page or gallery without crashing.
- Standalone illustrations use the available width in vertical reading without inserting an extra blank page.
- After you go back to an earlier reading position and turn a page or scroll, the reader clears the old forward history.
- A continuous scroll gesture that returns to where it started no longer triggers a tap.
- In **Paragraph Mode** with **Tap Blank Area to Advance** on, tapping a blank area outside a lookup popup closes it without turning the page.
- You can now swipe across the top of a lookup popup to close it when the word fits beside the buttons.
- Going back after a dictionary link opens another word keeps each lookup's entries with the correct word.
- The Dictionary tab reloads the latest lookup if Android stops its WebView renderer.
- Some Yomitan dictionaries showed links in the same color as body text or lost their tag backgrounds and borders.
- Hoshi Drive setup recognizes empty shelves as library data and protects a newly connected library from old local deletion records during automatic setup.
- The library stays visible while you import, export or delete books, and shelf edits, downloads and local-copy removals update in place.
- EPUB imports prefer creators tagged as authors, and older local books recover missing authors where possible.
- EPUB tables of contents omit furigana readings and their fallback parentheses from chapter titles.
- Read-aloud skips EPUB 2 contents pages even when the book’s metadata starts with extra whitespace.
- Reimporting a TTU book can recover a local copy left incomplete by an earlier import.
- Android sync preserves completion dates recorded on other devices.
- Hoshi Drive downloads restore your reading position in the corresponding chapter.
- After an EPUB is removed and reimported on another device, Android opens the replacement even if it missed the removal.
- The previous and next buttons on Bluetooth headsets and car controls now follow your audiobook **Skip Action** setting. ([#186](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/186))
- About now shows a dialog when a manual update check fails and no longer repeats old preview download errors when you return.
- With **Split into short clauses** enabled, text-to-speech also splits at ellipses and long dashes.
- When a word has multiple pronunciations, local audio lookup prefers recordings that match the dictionary reading and still honors the priority of sources that list only spellings.
- If Android stops audiobook playback in the background, you can resume in the open book with sentence underlining and automatic page turns working again.
- The current audiobook sentence stays highlighted when you change the font size, margins or writing direction, even while playback is paused.
- Audiobook transcription could skip early passages when the narrator repeated the opening lines later in the book.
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
