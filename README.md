<p align="center">
  <img src="docs/assets/banner.svg" alt="Pipes — Your music, in motion." width="100%" />
</p>

<p align="center">
  <a href="https://github.com/brimzy/pipes/releases/latest"><img src="https://img.shields.io/github/v/release/brimzy/pipes?style=flat-square&amp;label=release&amp;color=04d1f9&amp;labelColor=111111" alt="Latest release" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-04d1f9?style=flat-square&amp;labelColor=111111" alt="Android 8.0 or newer" />
  <img src="https://img.shields.io/badge/Kotlin-Jetpack_Compose-04d1f9?style=flat-square&amp;labelColor=111111" alt="Built with Kotlin and Jetpack Compose" />
</p>

<p align="center">
  <strong>Pipes 5.4.8 — a music player with artwork discovery, song radio, and local audio.</strong><br />
  Monochrome charcoal surfaces. An artwork atmosphere that follows your music. Neutral text and small color accents for active controls. Your library, queue, and playback in one place.
</p>

<p align="center">
  <a href="https://github.com/brimzy/pipes/releases/latest/download/app-release.apk"><strong>Download APK</strong></a>
  &nbsp; · &nbsp;
  <a href="https://github.com/brimzy/pipes/releases">All releases</a>
  &nbsp; · &nbsp;
  <a href="#build">Build from source</a>
  &nbsp; · &nbsp;
  <a href="https://github.com/brimzy/pipes/issues">Report an issue</a>
</p>

---

## Get started

1. Download **app-release.apk** from the [latest release](https://github.com/brimzy/pipes/releases/latest).
2. Open the APK and allow installation from your browser or file manager if Android asks.
3. Open Pipes and choose **Start tutorial** for seven short lessons with silent practice controls. You can choose **Later**, pause at any lesson, or resume from **Settings → Learn Pipes**.
4. Search for a song or artist, paste a YouTube or Spotify link into **Search**, or use the top-bar folder button to play a local file. Tap a song to open the full player.

**Upgrading from 5.2 or earlier?** Download the APK directly and install over your existing official app to preserve your library. Earlier updaters do not recognize 5.4 tags. See [the Android release notes](docs/releases/5.4.md).

Requires **Android 8.0 or newer**. Install new releases over the existing app to keep your library and settings.

## Learn Pipes

The tutorial is offered once when you first open 5.1.55, including after an upgrade. It works offline and remembers your lesson across restarts. Use **Save & close** to pause, **Back** or **Next lesson** to move at your pace, and **Finish** on the last lesson. Settings lets you resume or replay it.

| Lesson | What you learn |
| :--- | :--- |
| **Find music** | Try the navigation tabs; learn Home, Search, Explore, local files, and what Spotify imports actually provide. |
| **Player** | Practice the real waveform silently; understand seeking, minimizing, pausing, stopping, shuffle, repeat, and artist browsing. |
| **Queue & radio** | Choose Play next or Add to queue, understand swipe directions, and start radio from an online song. |
| **Collections** | Save likes, select multiple songs, create or edit playlists and custom albums, and remove songs. |
| **Cover artwork** | Pick an image or animated GIF, change it, or restore the default cover. |
| **Offline music** | Distinguish saved library entries from downloaded files, use categories, and choose the right place for a link. |
| **Settings** | Tune recommendations, install updates, and return to the tutorial. |

Each lesson has a **Try…** button that opens the relevant part of the real app. A small **Continue tutorial** bar brings you back to the lesson; its close button pauses the guide. If a player or queue lesson needs a song first, Pipes opens Search and explains what to do. Practice controls inside the guide are silent; actions after **Try…** use your actual library and player. Online music still needs a connection.

## Tutorial preview

<p align="center">
  <img src="docs/assets/tutorial-find.png" alt="Pipes 5.1.55 tutorial with interactive navigation practice" width="280" />
  &nbsp;&nbsp;&nbsp;
  <img src="docs/assets/tutorial-player.png" alt="Pipes 5.1.55 tutorial with silent waveform and player practice" width="280" />
</p>

## What it does

Open **Settings → My Pipes** for the sleep timer, queue saving, session bookmarks, audio details, Flow, Replay and searchable listening history. Replay counts song starts locally from 5.4 onward. Use History to clear those statistics.

| Feature | How it works |
| :--- | :--- |
| **Android Auto** | Browse saved likes, playlists, completed downloads, and search your saved library from a compatible car host. |
| **Explore** | Browse moods and genres with playable artwork previews, session caching, refresh and retry. |
| **Discover** | Recommendations from recent listening, likes, and saved playlists, with related recordings and genre context. |
| **Song radio** | Start radio from a recording without resetting its playback position. |
| **Playback** | Background audio, shuffle, repeat, a live queue, and a waveform that lights up as you seek. |
| **Learn Pipes** | Seven resumable lessons, silent navigation and waveform practice, and shortcuts into the actual app. |
| **Your library** | Save liked songs, create and edit named playlists or custom albums, bulk-add music, and revisit recent searches. |
| **Spotify playlist sync** | Imported public playlists refresh when Pipes is open or resumed, with a manual Refresh now action. New songs also appear in Search. |
| **Search links** | Paste YouTube videos, playlists and radio mixes, or Spotify songs, albums and public playlists directly into search. |
| **Local audio** | Open files including FLAC and WAV in their original format. |
| **Offline downloads** | Download songs, whole playlists or albums, direct HTTPS audio files, or accessible public Instagram videos; organize downloads into categories. |

Swipe a song card or row left to add it to the queue, farther left to play it next, or right to remove it from the upcoming queue. In a collection, use the visible remove button or bulk **Remove** to remove saved songs. Cross the threshold and release to commit; hold a song to select it, then tap more songs and choose **Add to…** to save them together. Use the three-dot menu for Play next, radio, playlist, like, download, and queue actions. Play next moves an upcoming song forward or inserts a new one immediately after the current song, including during shuffle. Screen readers expose the same actions.

## Design & gestures

Pipes uses a charcoal canvas and rounded, borderless music cards with neutral typography, a restrained cyan accent, Libron regular and bold typography, and a four-point spacing grid. Home combines a featured recording with an artwork grid that refreshes around the selected song. Radio keeps source relevance within a bounded selection window while varying artists and excluding duplicate recordings. It reads additional source pages and adds up to 30 upcoming songs per batch, continuously refilling after single songs and online playlists. Playlist queues expose every selected track immediately; audio URLs resolve when loaded. Up next follows the actual shuffle order.

A compact floating navigation dock expands the active destination, with custom line icons and a single moving cyan marker. Its translucent ink surface shares the player’s subtle edge lighting and soft shadows. Spring feedback makes selection and presses responsive.

Home and Explore share the same card layout and spacing. Library opens directly into collection actions, downloads, playlists and liked songs, without duplicate featured recordings. The player presents the original artwork. Its waveform previews time immediately while dragging, grows and glows around the preview point, and commits the seek on release.

Playback opens in the full player, with the original waveform seek design. Swipe the full player’s lower controls or the mini-player song row left for next or right for previous. Tap **Refresh** on Home for new recommendations. Tap the featured cover to play or reopen the current song. Minimize the full player to keep a compact player with a slim seek bar and elapsed/total time above navigation. The close button stops playback, clears the queue, and dismisses the player; the down arrow minimizes while music continues. Hold a song row or discovery card to select songs in bulk; the three-dot menu opens song actions. Use **+** in the player to choose or create a playlist or custom album. Open a collection to rename it, remove songs, delete it, or add all of its songs to another collection. Artist releases have **Add whole release** for saving an album at once. A short message confirms each addition. Open a playlist or custom album and choose **Choose artwork** to use your own image or animated GIF. Covers appear in Library and the collection picker, stay saved when the original file is moved, and can be changed or reset with **Use default artwork**.

## Updates & settings

Open the **gear icon** in the top bar on Home, Search, Explore, or Library to find Settings. Minimize the full player first.

- **Learn Pipes:** Resume the tutorial or replay it after finishing.
- **App updates:** Pipes checks GitHub for newer releases. Choose **Download** to get an update, then confirm installation through Android.
- **Later:** Dismiss an update to postpone reminders for **five days**, including across restarts.
- **Check for updates:** Check manually at any time, even during the reminder pause.
- **Automatic checks:** Turn them on or off. Automatic prompts appear only when an update is available.
- **Recommendation region:** Follow the current song automatically or choose a country for new recommendations.

Updates preserve your saved data. APKs are checked against the release checksum and installed signing key before installation.

## Audio & sources

Pipes checks saved audio before going online. If YouTube Music fails, Pipes can search Audius for a public stream with matching artist, title and duration. Spotify links supply metadata for matching. Audius tracks are streaming only. Some songs have no available match.

Fallback requests send artist and title or search terms to Audius. Previously analyzed downloads can be matched locally using identical decoded audio hashes. These hashes stay on your device.

Public Spotify playlists imported into Pipes keep their source link. Pipes checks them about once a minute while open and checks again when you return, subject to the same interval. Choose **Refresh now** in the playlist for an immediate check. Spotify additions, removals and order are mirrored; your Pipes collection name, artwork and separately added songs stay saved. Refresh failures keep the last saved list for offline browsing. Saved playlist songs appear in Search alongside online results. Playlists imported before 5.1.58 need their Spotify link pasted into Search once more to enable sync; matching old imports are reconnected by name. Keep the original name for that first reconnect.

YouTube audio is compressed. Local FLAC and WAV files retain their original format. Open a playlist or custom album and choose **Download all**, or use **Download album** on an artist release. Completed downloads play from the original song entries in your library, queues, and Android Auto. **Downloaded only** in a collection filters to local songs; sort by saved order, title, artist, or duration, and **Play all** follows that order. Library also sorts likes, downloads, and collection names by title. Sort choices survive restarts. Status icons distinguish queued, saved, and unavailable downloads. Missing files can be downloaded again.

The player’s **Download** button saves the best available progressive audio for the playing song into a chosen offline category. It recognizes local files and already queued or completed downloads. The link downloader also accepts **direct HTTPS audio-file URLs** and **public Instagram Reel/video post links**. Instagram videos are saved as MP4; Pipes plays their audio. It does not extract lossless audio from video, download Spotify streams, or accept YouTube watch links in the manual link form. To download a YouTube Music recording, use the player or song-menu Download action; availability depends on the source.

Spotify playlist import depends on an undocumented guest endpoint. Source changes can affect importing or playback. The main waveform keeps its original silhouette while bass, midrange and treble frequencies animate its bars. Stereo FFT analysis provides fast attacks and smooth decay; pause, silence and scrubbing restore the exact original seek pattern.

## Instagram downloads

Open **Library → Download link**, paste an `https://www.instagram.com/reel/.../` or `/p/.../` link, optionally enter a title and category, then select **Download**. Only save media you own or have permission to download.

Resolution happens directly on your device against Instagram. Pipes strips tracking parameters from the post URL and accepts extracted media only from Instagram/Meta CDN hosts over HTTPS. It does not request your password, import cookies, or use third-party downloader services. Private posts, Stories, photos, and carousels are unsupported. Public posts also fail if Instagram requires login, blocks requests, or omits video metadata; this is best-effort support, not guaranteed access. Downloads remain compressed MP4 video files, including their video data.

## Privacy & security

These protections describe the **Android 5.1.60 app**; the iOS app has a separate implementation.

- Library, likes, playlists, recent listening, search history, tutorial progress, settings, and download records are stored on your device. Pipes includes no analytics or crash-reporting SDK and operates no collection server.
- Android backup and device-transfer rules exclude app data. Uninstalling or clearing app storage removes local settings and library data. Device manufacturers can differ in how they implement transfer restrictions.
- Downloads use app-specific storage, without broad storage permissions. Android's system download service manages transfers and may retain download metadata and display titles in notifications. These files are not encrypted by Pipes.
- Unrecognized media controllers are rejected. Controllers trusted by Android receive limited playback controls; validated car hosts can browse and play saved library entries; only the app's own UID receives Pipes-specific queue/radio commands and arbitrary queue insertion. Android may trust notification listeners you explicitly enable, which can see media metadata.
- Cleartext network traffic is disabled and playback cannot follow HTTPS-to-HTTP redirects. Direct download inputs reject embedded credentials, custom ports, literal IP addresses, and localhost names. This is input hardening, not a network firewall: direct-link hosts and redirects are still handled by Android's download service. Use sources you trust.
- Updates still require the official repository asset URL, release checksum, matching app identity/signing certificate, and Android installation confirmation. Release signing secrets stay outside the source tree.

Online features necessarily send requests to their providers: searches, playback, recommendations and artwork contact YouTube/Google; Spotify imports contact Spotify; Instagram downloads contact Instagram/Meta; update checks contact GitHub; direct downloads contact the chosen host. Those services receive your IP address and request information and apply their own privacy policies. Pipes cannot promise anonymous networking, zero data processing, protection on a rooted/compromised device, or absolute security. Offline files can be played without a network connection.

To report a vulnerability, use the repository's private security reporting feature if available; avoid posting credentials or personal files in public issues.

## Build

**Requirements:** JDK 17+, Gradle 8.14.4, Android SDK 36, and Android Build Tools 36.0.0. Configure `ANDROID_HOME` or `sdk.dir` in `local.properties` for your SDK. Android builds also use NDK 28.2.13676358 and Rust with `cargo-ndk` 4.1.2 for the spectrum analyzer. The release uses Rust 1.100.0.

```sh
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
cargo install cargo-ndk --version 4.1.2 --locked
```

```bash
git clone https://github.com/brimzy/pipes.git
cd pipes
gradle :app:assembleDebug
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk` (installs alongside the signed app).

Run the device playback regression on a connected Android device with `gradle :app:connectedDebugAndroidTest`. It exercises a 120-song queue, shuffle toggles, Play next, background audio, and audio focus. Add `-Pandroid.testInstrumentationRunnerArguments.live_source=1` to also check a single online song's autoplay queue and natural transition.

Run the project checks:

```bash
gradle :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

<details>
<summary><strong>Optional live source tests</strong></summary>

These tests make network requests and depend on the upstream services being available.

```bash
PIPES_LIVE_AUDIUS_TEST=1 gradle :app:testDebugUnitTest --tests "*AudiusTest"
PIPES_LIVE_SOURCE_TEST=1 gradle :app:testDebugUnitTest
PIPES_LIVE_SPOTIFY_TEST=1 gradle :app:testDebugUnitTest
PIPES_LIVE_DISCOGRAPHY_TEST=1 gradle :app:testDebugUnitTest
```

</details>

Signed releases are built and published by [GitHub Actions](https://github.com/brimzy/pipes/actions/workflows/release.yml) after the build, unit tests, and lint pass. Debug builds install as `com.nazcarbon.music.debug` alongside the signed release, keeping testing separate from your music library.

---

Found a bug? [Open an issue](https://github.com/brimzy/pipes/issues) with your Android version, Pipes version, and steps to reproduce it.

## iPhone / iPad

The native SwiftUI app now adapts **Pipes 5.2.0** for **iOS 17+**. Download `Pipes-iOS.ipa` from the newest `ios-v5.2.*` entry on the [release page](https://github.com/brimzy/pipes/releases?q=ios-v5.2). The IPA requires signing with a sideloading tool or installation from Xcode; it cannot install directly from Safari.

This version includes Home and Explore, song radio, waveform seeking, editable playlists and albums, custom image/GIF covers, bulk selection, direct audio downloads, and the seven-lesson tutorial. See the [iOS guide](ios/README.md) for feature differences and build instructions.
