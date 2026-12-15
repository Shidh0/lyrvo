# Lyrvo

An Android music player for the songs on your phone, with synced lyrics from several online sources or stored locally.
Lyrics scroll in time with the music and highlight word by word when a source provides that timing.

Made by [Shidh0](https://github.com/Shidh0).
## Screenshots
* *Taken in Version 1.6*
<img width="720" height="1564" alt="Screenshot_20261215-131501" src="https://github.com/user-attachments/assets/925e708a-fdb8-4970-8155-5bc7f8dd77f8" />
<img width="720" height="1564" alt="Screenshot_20261215-131506" src="https://github.com/user-attachments/assets/c5aa1dbe-b263-447b-b7b4-1c9ead28c425" />
<img width="720" height="1569" alt="Screenshot_20261215-130135" src="https://github.com/user-attachments/assets/e9edb778-4714-4a46-bb23-50fde946b4e8" />
<img width="720" height="1571" alt="Screenshot_20261215-130120" src="https://github.com/user-attachments/assets/6179973e-500a-47dc-8d0f-662baff6d41a" />

## Features

- Plays local music files, with background playback, notification and lock-screen controls
- Album art in the song list, the mini player and the player, which sits on a blurred, colourful backdrop made from the art
- Songs, Albums and Playlists tabs along the bottom: browse by album, open an album and play it
- Always dark: pure black (AMOLED), Dark or Midnight backgrounds and eight accent colours to choose from (Settings > Appearance)
- A sleep timer (5 to 60 minutes, or when the song ends) that fades the music out; the moon button is in the player's top bar
- Settings sorted into categories
- Album art in the notification and on the lock screen, a seekable bar on the mini player, a thin seek bar with a small thumb in the player, and a dot under shuffle and repeat when they are on
- Settings to turn the album-art backdrop, the shrink-and-fade and the blur of lyric lines off
- Favourites and playlists: a heart button in the player and a ⋮ menu on every song; make, rename and delete playlists (saved on the phone)
- A Resume button appears when you scroll the lyrics away; romanization and translation are icons at the bottom right of the lyrics, next to small minus and plus buttons for the lyrics timing; the Google Translate switch is in the lyrics info panel
- Background vocals of a song (a second voice) are shown smaller under the main line; the lyrics timing can be moved by any amount
- Animated lyrics: the line being sung is full size and bright, nearby lines fade, shrink and (on Android 12 and newer) blur
- Lyrics glow softly as each word is sung, long words ripple, the next line comes into focus just before it is sung
- Searches the library by title, artist or album, and lets you hide or show folders
- Gets lyrics from **LRCLIB**, **Unison**, **AMLL TTML DB** and the **Better Lyrics API** (and, if you turn them on, its KuGou and QQ Music routes), asking all enabled sources
  at once and keeping the best result (word by word first, then line by line, then plain text)
- Word-by-word highlighting where a source has word timing
- Careful matching of your tags: cleans messy titles, and when nothing is found tries other spellings, the first of several artists and a title-only lookup (which also finds songs with no artist tag)
- Romanization: shown when the source has it, otherwise created on the phone
  (Japanese with an offline dictionary, plus Korean, Cyrillic and other scripts)
- Translation: shown when the source has it, otherwise optional Google Translate (asks first, sends the lyric text to Google)
- Manual search by title, with the artist optional (LRCLIB only without an artist), and a choice to save the result for next time
- Per-song timing offset
- Lyrics sources screen: turn each source on or off and set their order; sources that relay other services are off until you turn them on
- Download lyrics for the whole library in one go (it remembers the songs it could not find), and keep your lyrics in a folder with backups
- Shuffle and repeat, and Lyrvo picks up where you left off with the last song
- Editable rules for cleaning messy song titles, with a preview
- Info sheet for each song: source, sync level, what each source answered, and credit to the lyric authors
- Saved lyrics on the phone, with a button to clear them (keeping your manual picks if you want)
- Export lyrics as `.lrc`, with your timing offset included

## Lyric sources and credit

| Source | What it gives |
|---|---|
| [LRCLIB](https://lrclib.net) | Plain, line-synced and word-synced lyrics |
| [Unison](https://unison.betterlyrics.org) | Community lyrics, including word-by-word |
| [AMLL TTML DB](https://github.com/amll-dev/amll-ttml-db) | Public-domain (CC0) word-by-word lyrics made by a community, mostly Japanese, Chinese and game music plus some pop. Your song is matched on your phone against a small index, so nothing about it is sent (on by default) |
| [Better Lyrics API](https://docs.betterlyrics.org) | Word-by-word lyrics for songs already cached by Better Lyrics users (on by default) |
| Better Lyrics API, KuGou route | Line-by-line lyrics from KuGou Music, relayed by Better Lyrics (off by default) |
| Better Lyrics API, QQ Music route | Word-by-word lyrics from QQ Music, relayed by Better Lyrics (off by default) |

Every lyric shows where it came from. Unison lyrics also credit the person who submitted them, as Unison requires. The KuGou and QQ Music routes are not official
services of those companies: they are relayed by the Better Lyrics API, and they stay off until you choose to turn them on. The Better Lyrics API limits requests per
address, so Lyrvo rests for a minute after a "too many requests" answer.
Lyrvo does not include any lyrics itself.

## Privacy

Full details: [PRIVACY.md](PRIVACY.md).

- Lyrvo has no account and no analytics.
- To find lyrics it sends the song title, artist and length to the enabled sources.
- If you turn on machine translation, the lyric text is sent to Google Translate.
- Saved lyrics, timing offsets and settings stay on your phone.

## Install

Download the APK from the [Releases page](https://github.com/Shidh0/lyrvo/releases) and open it.
Android may ask you to allow installing apps from your browser or file manager.
Needs Android 8.0 (API 26) or newer. Romanization of Chinese and other scripts needs Android 10 or newer.

## Build it yourself

You need Java 17 and the Android SDK (compile SDK 35). The Gradle wrapper is included.

```bash
./gradlew assembleRelease
```

The release build is signed with a key read from the environment variables `KEYSTORE_PATH`,
`KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. The GitHub workflow takes them from repository secrets.
Without them, for example in a fork, the APK is signed with the debug key and still builds and installs.
Never commit a keystore.

Pushing a tag such as `v1.19` (or running `./release.sh`) makes the workflow build the app and publish a GitHub Release
with the APK. To publish a pre-release instead, add a file named `PRERELEASE` to the repository.

## Built with

Kotlin, Jetpack Compose and Media3 (ExoPlayer).
Japanese readings use [Kuromoji](https://github.com/atilika/kuromoji) (Apache License 2.0).

## Status and upcoming plans and fixes

* More lyric sources
* More settings

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). Third-party libraries are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## License

Lyrvo is free software under the [GNU General Public License v3.0](LICENSE) (GPL-3.0). You can use, study,
change and share it, and anyone who shares a changed version must also share its source under the same license.
Third-party libraries keep their own licenses.
