# Third-party software

Lyrvo is GPL-3.0. It uses these libraries, each under its own licence (the licence files are in each project):

| Library | Licence |
|---|---|
| AndroidX (Core, Activity), Jetpack Compose and Material 3 | Apache License 2.0 |
| Media3 (ExoPlayer, Session) | Apache License 2.0 |
| Kotlin and kotlinx.coroutines | Apache License 2.0 |
| [Kuromoji](https://github.com/atilika/kuromoji) (ipadic edition), Japanese romanization | Apache License 2.0 |

The Japanese dictionary data (IPADIC) is not part of the app. If you choose to download it, it comes from the Kuromoji
ipadic jar on Maven Central, which carries the dictionary's own licence files. These have not been re-read for this notice.

Lyrics are never bundled. They come from the sources shown in the app, and each lyric shows its source.

[AMLL TTML DB](https://github.com/amll-dev/amll-ttml-db) is released under CC0 1.0 (public domain dedication, as stated in its repository). Lyrvo downloads
its index and single lyric files at your request and keeps them only in the app's own storage; the lyric shows the author's GitHub name.
