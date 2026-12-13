# Lyrvo

An Android music player for the songs on your phone, with synced lyrics from several online sources.
Lyrics scroll in time with the music and highlight word by word when a source provides that timing.

Made by [Shidh0](https://github.com/Shidh0). Early development.

## Features

- Plays local music files, with background playback, notification and lock-screen controls
- Album art everywhere: in the song list, the mini player and the player, which sits on a blurred, colourful backdrop made from the art
- Songs and Albums tabs: browse by album, open an album and play it
- Album art in the notification and on the lock screen, a seekable bar on the mini player, and a launcher icon
- Settings to turn the album-art backdrop, the shrink-and-fade and the blur of lyric lines off
- Favourites and playlists: a heart button in the player and a ⋮ menu on every song; make, rename and delete playlists (saved on the phone)
- Animated lyrics: the line being sung is full size and bright, nearby lines fade, shrink and (on Android 12 and newer) blur
- Lyrics glow softly as each word is sung, long words ripple, the next line comes into focus just before it is sung, and the second singer of a duet is shown on the right
- Three dots in silent parts of a song (instrumentals, long pauses) that fill up while it lasts; the minimum length is set in Settings; the dots only appear when that part is playing
- Searches the library by title, artist or album, and lets you hide or show folders
- Gets lyrics from **LRCLIB** and **Unison (Better Lyrics)**, asking all enabled sources at once and keeping the best result
  (word by word first, then line by line, then plain text)
- Word-by-word highlighting where a source has word timing
- Careful matching of your tags: cleans messy titles, and when nothing is found tries other spellings, the first of several artists and a title-only lookup (which also finds songs with no artist tag)
- Romanization: shown when the source has it, otherwise created on the phone
  (Japanese with an offline dictionary, plus Korean, Cyrillic and other scripts)
- Translation: shown when the source has it, otherwise optional Google Translate (asks first, sends the lyric text to Google)
- Manual search by title, with the artist optional (LRCLIB only without an artist), and a choice to save the result for next time
- Per-song timing offset
- Lyrics sources screen: turn each source on or off and set their order
- Info sheet for each song: source, sync level, what each source answered, and credit to the lyric authors
- Saved lyrics on the phone, with a button to clear them (keeping your manual picks if you want)
- Export lyrics as `.lrc`, with your timing offset included

## Lyric sources and credit

| Source | What it gives |
|---|---|
| [LRCLIB](https://lrclib.net) | Plain, line-synced and word-synced lyrics |
| [Unison](https://unison.betterlyrics.org) | Community lyrics, including word-by-word |

Every lyric shows where it came from. Unison lyrics also credit the person who submitted them, as Unison requires.
Lyrvo does not include any lyrics itself.

## Privacy

- Lyrvo has no account and no analytics.
- To find lyrics it sends the song title, artist and length to the enabled sources.
- If you turn on machine translation, the lyric text is sent to Google Translate.
- Saved lyrics, timing offsets and settings stay on your phone.

## Install

Download the APK from the [Releases page](https://github.com/Shidh0/lyrvo/releases) and open it.
Android may ask you to allow installing apps from your browser or file manager.
Needs Android 8.0 (API 26) or newer. Romanization of Chinese and other scripts needs Android 10 or newer.

## Build it yourself

You need Java 17, Gradle 8.9 and the Android SDK (compile SDK 35).

```bash
gradle assembleRelease
```

The release build is signed with a key read from the environment variables `KEYSTORE_PATH`,
`KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. The GitHub workflow takes them from repository secrets,
so on a fork without those secrets the signing step fails. Never commit a keystore.

## Built with

Kotlin, Jetpack Compose and Media3 (ExoPlayer).
Japanese readings use [Kuromoji](https://github.com/atilika/kuromoji) (Apache License 2.0).

## Status and plans

Planned: more lyric sources, more settings, and a Gradle wrapper.

## License

Lyrvo is free software under the [GNU General Public License v3.0](LICENSE) (GPL-3.0). You can use, study,
change and share it, and anyone who shares a changed version must also share its source under the same license.
Third-party libraries keep their own licenses (for example Kuromoji, Apache 2.0).
