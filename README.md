# CarDeck

A customisable launcher deck for the Jaecoo J7 head unit (Android Automotive 11): real apps in cards, your own layouts, six
themes, climate and quick commands always at hand. Early development.

- [Architecture](docs/ARCHITECTURE.md)
- [Design prototype](design/renders)
- [How changes are made](CLAUDE.md)

```bash
./gradlew app:testDebugUnitTest app:lintDebug app:assembleDebug   # simulated car, for the emulator
./gradlew app:assembleRelease -Pdeck.mock=false                   # head unit
```
