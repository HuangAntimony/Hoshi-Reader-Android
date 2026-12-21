# Changelog

What's new and fixed in Hoshi Reader Android.
Release notes for v1.4.0 and earlier are in [CHANGELOG_ARCHIVE.md](CHANGELOG_ARCHIVE.md).

## [Unreleased]

## [v1.6.0] - 2026-12-21

### Added

- Scroll through the entire book and select text across chapters in continuous mode ([#110](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/110), [#185](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/185)).
- Choose **Curl** or **Card** page turns in paginated mode, or turn animations off ([#91](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/91)).
- Drag the progress bar to preview chapters and jump to a new reading position.
- Turn off text centering in **Paragraph Mode**.
- Swipe across book spines to preview covers, or browse your library in a grid or list.
- Search your library by title, author, shelf or series.
- Browse automatically grouped series and edit series names and volume numbers.
- Drag books to reorder them on a shelf and sync the order across devices.
- Select books across shelves and search results to move, delete or mark them as read or unread in bulk.
- Set or edit the date you finished a book, or leave it unknown.
- When marking a book as read, you can remove its EPUB from your device and Google Drive while keeping the cover and reading history.
- Remove several local copies at once while keeping the books on Google Drive.
- Use the volume keys to page through your library and search results.
- Adjust the volume separately for each audiobook ([#181](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/181)).
- Create and test lookup links for other apps and choose which dictionary profile to use.
- Create AnkiConnect cards offline and send them when you reconnect.
- Search for Anki template placeholders, choose a definition style and show readings above kanji.

### Changed

- Switch tabs without losing your place in **Settings**.
- E-ink mode skips button animations and leaves the background undimmed behind dialogs.
- **Disable Swipe Page Turns** replaces the swipe distance slider.
- Search the book from any **Contents** tab and return to where you left off.
- Swipe through illustrations in **Gallery** and keep your place after viewing one full screen.
- **Dictionary** keeps your last 1,000 distinct searches, up from 100, and groups them by day.
- Japanese lookups recognize older spellings like 思ふ and emphatic negatives like 聞きやしない.
- Text-to-speech remembers your preferred source for each language and your voice and speed settings for each source.
- **Statistics** shows today’s reading time and character count alongside your daily goal.
- For books marked as read, tracking starts only when you turn it on manually.
- If you upgrade directly from a version earlier than v1.3.3, you may need to reimport books and set up your preferences and Anki card formats again.

### Fixed

- Retrying a failed EPUB import no longer reports success when the book is still missing.
- Books downloaded from Google Drive now reopen in the correct chapter.
- Opening a very large illustration full screen no longer crashes the app.
- In **Paragraph Mode**, tapping a blank area closes the dictionary popup without advancing the page.
- Local word audio now favors recordings that match the dictionary reading.
- Bluetooth headset and car controls now follow your audiobook **Skip Action** setting ([#186](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/186)).
- Audiobook transcription no longer skips opening lines when the narrator repeats them later.
- Transcription can now start on M4B audiobooks with damaged audio at the very beginning ([#183](https://github.com/HuangAntimony/Hoshi-Reader-Android/issues/183)).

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
