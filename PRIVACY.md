# Privacy

Lyrvo has no account, no analytics, no ads and no tracking. It does not upload your music.

## What leaves your phone

| When | What is sent | To whom |
|---|---|---|
| A song has no saved lyrics | Title, artist, album and length of the song | The lyric sources that are switched on: [LRCLIB](https://lrclib.net), [Unison](https://unison.betterlyrics.org) and the [Better Lyrics API](https://api.betterlyrics.org). The KuGou and QQ routes of the Better Lyrics API pass the request on to those Chinese services. They are off by default |
| A song has no saved lyrics, and AMLL TTML DB is switched on | A download of the public AMLL index (about 1.7 MB, at most once a day), then, only if your song is in it, one lyric file. The song is matched on your phone: its title and artist are **not** sent | GitHub (`raw.githubusercontent.com`), which sees your IP address and the file name |
| You turn on machine translation and open a song with no translation | The lyric text | Google Translate (an unofficial web endpoint). Lyrvo asks first |
| You download the Japanese dictionary | A normal download request | Maven Central (`repo1.maven.org`) |

Those services see your IP address and may keep logs under their own policies. You can switch each lyric source off in
Settings. Lyrvo shows where every lyric came from.

## What stays on your phone

Saved lyrics, translations, timing offsets, your settings, the last played song and the downloaded dictionary.
If you use the lyrics folder backup, files are written only to the folder you choose.
Clearing the app's data removes everything. Settings has buttons to clear saved lyrics and translations.

## Permissions

Reading your audio files (to list and play them), notifications (playback controls), and a foreground service for
background playback. Internet access is used only for the things in the table above.
