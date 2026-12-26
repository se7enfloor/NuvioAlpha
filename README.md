# Nuvio Alpha

> [!IMPORTANT]
> **Nuvio Alpha is an unofficial fork of [NuvioTV](https://github.com/NuvioMedia/NuvioTV).** It is not made or supported by the Nuvio team. Please report problems with this build here, not to the official project.

Nuvio Alpha is a media app for Android TV and Google TV. It builds on NuvioTV with a more customizable interface, built-in live TV and smarter source selection. You bring your own sources.

It installs as a separate app (`com.nuvio.tv.alpha`), so it can sit next to the official Nuvio TV. The in-app updater checks this repository's releases.

## Features

### Live TV
- Add your own Xtream Codes accounts, with phone entry by QR code
- Full-screen channel guide, categories, favourites, search and catch-up where your provider supports it
- Movies and series from your provider appear in the normal source list
- Back up and restore your live TV setup from a phone on the same network

### Source selection
- A **Recommended** source chosen for your screen's resolution and HDR support, your measured connection speed and the release quality
- Auto-play starts early when a good enough source has already arrived
- A **Last used** card in the source list
- Sources that recently failed to open move to the end of the recommendations for 6 hours

### Home and collections
- Accent colour and background light that follow the focused poster
- Row styles you can set per row: Top 10/25, timeline, expanding poster, spotlight and more
- Collection views including grid, mosaic, timeline, decades and ranking
- A **status island** next to the clock: resume the title you just left, and see when the app is offline, syncing or updating live TV
- **Light mode** also turns off loading animations and soft transitions, for slower boxes

### Details
- Cinema, digital and streaming release dates for movies (US dates)
- Choose your own background and logo for a title
- Progress on season tabs and a tick on finished seasons

### Player
- Info panel: press Down while the controls are visible
- Side panels for subtitles and audio
- Options to start with embedded subtitles, or without subtitles when the audio is already in your language
- Seek preview thumbnails (off by default)

## Screenshots

<table>
<tr>
<td width="50%"><img src="assets/screenshots/01-home.jpg" alt="Home screen with accent colour following the focused poster"></td>
<td width="50%"><img src="assets/screenshots/02-continue-watching.jpg" alt="Continue Watching cards with episodes left and time left"></td>
</tr>
<tr>
<td width="50%"><img src="assets/screenshots/03-trending.jpg" alt="Trending row in spotlight style"></td>
<td width="50%"><img src="assets/screenshots/04-expanding-poster.jpg" alt="Expanding poster row"></td>
</tr>
<tr>
<td width="50%"><img src="assets/screenshots/05-timeline.jpg" alt="Upcoming series on a timeline"></td>
<td width="50%"><img src="assets/screenshots/06-movie-details.jpg" alt="Movie details with release date"></td>
</tr>
<tr>
<td width="50%"><img src="assets/screenshots/07-series-details.jpg" alt="Season posters and episode list"></td>
<td width="50%"><img src="assets/screenshots/08-appearance.jpg" alt="Appearance settings with colour themes"></td>
</tr>
<tr>
<td width="50%"><img src="assets/screenshots/10-poster-menu.jpg" alt="Long-press menu on a poster"></td>
<td width="50%"><img src="assets/screenshots/11-row-style.jpg" alt="Row style picker"></td>
</tr>
<tr>
<td width="50%"><img src="assets/screenshots/12-player.jpg" alt="Player controls with title logo and quality badges"></td>
<td width="50%"><img src="assets/screenshots/13-player-info.jpg" alt="Player info panel"></td>
</tr>
<tr>
<td width="50%"><img src="assets/screenshots/14-quick-resume.jpg" alt="Status island with the last played title"></td>
<td width="50%"><img src="assets/screenshots/09-collection-views.jpg" alt="Collection view picker"></td>
</tr>
</table>

The posters with badges in these screenshots come from [Better Posters](https://btttr.cc), a separate service. They are not built into Nuvio Alpha: to get them, add a poster URL under **Settings > Layout > Custom Poster Source**. Streaming service logos are blurred.

## Install

**Downloader code:** `7645638` (armeabi-v7a)

Download an APK from [Releases](https://github.com/se7enfloor/NuvioAlpha/releases):

| Download | For |
| --- | --- |
| `NuvioAlpha-armeabi-v7a.apk` | Most Android TV and Google TV boxes, sticks and TVs (32-bit) |
| `NuvioAlpha-arm64-v8a.apk` | Devices running 64-bit Android TV |
| `NuvioAlpha-x86_64.apk` | 64-bit Intel/AMD devices and emulators |
| `NuvioAlpha-x86.apk` | 32-bit Intel/AMD devices and emulators |
| `NuvioAlpha-universal.apk` | Any of the above; larger, use it if you are unsure |

> [!NOTE]
> Only the **`armeabi-v7a`** APK has been tested. The `arm64-v8a`, `x86_64`, `x86` and `universal` APKs are built from the same code but have not been tested. If you try one of them, please [open an issue](https://github.com/se7enfloor/NuvioAlpha/issues) and let me know how it went.

Made for Android TV and Google TV, not for phones or tablets. Requires Android 7.0 or later. Allow installs from unknown sources on your device, then open the APK with a file manager.

### Add your TMDB key
Nuvio Alpha does not include a TMDB key. Without one, release dates, cast, some logos and translated texts are missing.
1. Create a free account at [themoviedb.org](https://www.themoviedb.org) and copy the 32-character **API Key** from Settings > API (not the long access token).
2. On the TV, open the TMDB settings and choose **Personal API key**. You can type it, or scan the QR code and send it from your phone.

If you already saved a key in the Nuvio mobile app, it syncs when you sign in with the same account.

## Known limitations
- Premiumize sign-in is not set up in this build.
- Trailers sometimes fail to load when YouTube blocks the connection.
- The new features are most complete in English and Turkish. Other languages may show some English text.

## Build from source

```bash
git clone https://github.com/se7enfloor/NuvioAlpha.git
cd NuvioAlpha
./gradlew :app:assembleFullDebug
```

You need a JDK and the Android SDK. Service settings such as the Nuvio account server are read from `local.properties` and are not included; see `local.example.properties`.

## Privacy
Nuvio Alpha has no server of its own and this build sends no analytics or crash reports.

When you sign in to Trakt, Simkl or MDBList with a device code, the access token is stored on your device and is sent only to that service, to sync your watch history and library. It stays on your device until you sign out of that service in the app's settings, and signing out removes it. For Trakt and MDBList, signing out also asks the service to revoke the token. If the TV is offline at that moment, the token is still removed from the device but stays valid at Trakt for up to 7 days.

To have the data a service holds about you deleted, use that service's own account settings. Each service's privacy policy applies to that data.

## Content
Nuvio Alpha does not include or host any channels, movies or series. You add your own sources and are responsible for having the right to use them.

Nuvio Alpha is not affiliated with any streaming service or studio. Names, logos and artwork belong to their owners.

## Credits
Thanks to [NuvioTV](https://github.com/NuvioMedia/NuvioTV) and its contributors, [NuvioPlusIPTV](https://github.com/homelessbrian/NuvioPlusIPTV) (live TV), [Nuvio One](https://github.com/zoga2o3-ops/Nuvio-One) (Xtream support) and [Nuvio Legacy](https://github.com/obadevyh/nuvio-native-legacy), whose features and design inspired many parts of the home screen, collections and player.

This product uses the TMDB API but is not endorsed or certified by TMDB.

Nuvio Alpha uses Trakt but is not endorsed or certified by Trakt.

Nuvio Alpha uses Simkl and MDBList but is not endorsed or certified by them.

## License

[GNU General Public License v3.0](./LICENSE), the same as NuvioTV.
