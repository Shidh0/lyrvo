# Contributing

Thanks for looking. Lyrvo is an early project made by one person, so please open an issue before a big change.

- **Bugs:** say the Lyrvo version (Settings, About), your Android version and what you expected. For missing lyrics,
  include the song title and artist and what the info sheet says each source answered.
- **New lyric sources:** one class per source in `app/src/main/java/com/lyrvo/app/lyrics/`. The source's API and terms
  must allow this use. Please link the official documentation in the pull request and include a sample response.
- **Code:** Kotlin and Jetpack Compose. Build with `./gradlew assembleRelease` (Java 17). Without the maintainer's
  signing key the APK is signed with the debug key. Keep changes small and say what you tested on a real phone.
- **Licence:** by contributing you agree that your work is released under GPL-3.0, like the rest of the project.
- **Do not** add lyrics, keystores, passwords or API keys to the repository.
