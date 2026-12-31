# Changelog

## Unreleased

## 2026.53.15 - 2026-12-31

- Fewer ways for the app to close by itself: an unexpected error now says so and leaves it open, and a headset pulled out while being read, a damaged cache or a screen the phone refuses to open are handled.
- Opening a playlist that holds the same song twice no longer closes the app.

## 2026.53.14 - 2026-12-31

- Pull a list down to refresh it, on the YT Music, audiobooks and headset pages; the Refresh menu entries are gone.
- Headset: press and hold a file to start selecting; there are no tick boxes before that.
- Headset: adding MP3 files is a round “+” button, which becomes the rename, move and delete actions when files are selected.
- Audiobooks are picked like songs: “+” adds one, a tick marks it.
- The song lists have a sort button with its own icon, in a clearer menu.
- The Songs and Playlists tabs of the search take the whole width.
- The YouTube engine now updates itself each time the app is opened; its button in the settings is gone.
- Songs no longer fail with “the download produced no file” after an interrupted engine update: it repairs itself.
- Two audiobooks with the same name, or names too long to tell apart, no longer end up in one folder when sent together.
- Updates, the guided tour, what's new and support are now directly on the first page of the settings.

## 2026.53.13 - 2026-12-31

- The logo at the top left of the pages is gone, leaving more room for their names.

- Redesigned settings: grouped glass cards with icons, and each switch explained on its own row.

- The app icon no longer shows a round outline inside rounded-square icons, as on Samsung One UI.

## 2026.53.12 - 2026-12-31

- New app icon: the real headset, on light liquid glass.

## 2026.53.11 - 2026-12-31

- Swipe from one page to the next: past “My playlists” you carry on to Audiobookshelf, the headset and the transfers, and back.
- New app icon: the headset itself, in glass.
- The project moved to a new address. Versions up to 2026.53.10 cannot install this update by themselves: download it once from GitHub and install it.

## 2026.53.10 - 2026-12-30

- The mini-player stays slim when audio starts, and the YouTube Music home tabs take up less height.

## 2026.53.9 - 2026-12-30

- The original source code is now available under MIT. The combined APK is distributed under GPL-3.0.

## 2026.53.8 - 2026-12-30

- Pages now slide along with the bottom navigation when you switch between them, passing behind its glass.
- Pulling the bottom navigation's highlight and letting go carries on from your finger instead of jumping back first.
- Rows now pass whole between the bars at the top, bend and blur under their glass, and only dissolve behind the status bar and under the bottom bar.
- The tabs of the YT Music page move like the bottom navigation: the highlight springs to the tab you pick and can be pulled there.
- In Android's media controls, Stop now comes after Pause, as in the app.
- The Headset page no longer asks for an instant to choose a headset that is already set.

## 2026.53.7 - 2026-12-30

- On the YT Music page, the tabs under the title slide away while you scroll down a list and come back as soon as you scroll up.
- The update window is tidier: its buttons sit together, the download shows its progress across the full width, and nothing shows through it.
- Switching pages no longer flashes the list over the title bar for an instant.
- Lists fade into the colours actually behind them at the top and bottom of the page, without a visible band on tablets and in landscape.

## 2026.53.6 - 2026-12-30

- What you listen to now appears in Android's media controls, with its cover: pause, seek or stop from the notification, the lock screen or your headphones. It keeps playing when you leave the app, pauses during calls and stops being played aloud when headphones are unplugged.
- Pages sit on soft lights of colour that the glass picks up, and lists fade out under the bars at the top and bottom instead of showing through them.
- Glass has a lit edge and a soft shadow, and swells slightly under your finger.
- Long page titles such as "Audiobookshelf" are no longer cut off, including with large text.
- Going back from a playlist, a search, the settings or another page returns to the tab and the place in the list you left.
- The bottom navigation, mini-player and send controls take up less space.
- On Android 13 and later, the bottom navigation subtly refracts the content underneath it.
- The bottom navigation stays fully visible while scrolling.
- The compact YouTube Music tab selector shows all three tabs, with labels that wrap on narrow screens.

## 2026.53.4 - 2026-12-29

- Scrolling uses lightweight translucent glass with cached highlights. Live background refraction was removed to reduce graphics work, including while the player is open.
- Cover thumbnails are decoded close to their display size to reduce memory use and scrolling work.

## 2026.53.3 - 2026-12-29

- New glass look: the title, actions, tabs, player, send button and navigation float above the lists, which scroll underneath. Refraction needs a recent Android; older phones show a simpler veil.
- Cover art is shown for songs, YouTube Music playlists, audiobooks and in the player.
- New application icon.
- The glass moves: the lens slides between tabs and pages (drag it along the navigation), surfaces swell under your finger, and the navigation folds into a bubble while you scroll down.
- Menus, dialogs, the send window and the guided tour are made of glass too.

## 2026.53.2 - 2026-12-29

- Transfers stay in the history after the app closes. The Transfers menu can clear finished entries.
- The interface follows the phone's language and supports English, French, Dutch, German, and Spanish. Settings include short descriptions.
- **Same sound on both sides** mixes the channels with headroom and exports stereo MP3s for YouTube Music, Audiobookshelf, and local files.
- Audiobookshelf renews expired access tokens automatically. Sign in once after updating to enable renewal, then use **Test connection** in Audiobookshelf settings to check the saved session.

- The project now has a website with screenshots, in five languages, and a fuller guide.

## 2026.53.1 - 2026-12-28

- First version of Shokz Filler for Android, with the features of the desktop application: Top 100 charts, song and playlist search, your YouTube Music playlists, send list with playback order, listening before sending, Audiobookshelf export with offline Piper announcements, headset file management, local audio import, resumable copies and a guided tour.
- The application updates itself from GitHub releases, after checking the downloaded file.
- Tablet layout: navigation on the side, centred lists and forms, and settings in two columns.
