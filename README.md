# RevPrac

RevPrac is a Minecraft practice plugin for Paper 1.21.11 and Java 21. Players can duel, spectate, rematch, queue for ranked or casual fights, and enter team matches and single-elimination tournaments.

Server operators can configure arenas and kits, manage seasons, inspect match history and transfer player records. SQLite is the default database. PostgreSQL is optional.

## Getting started

Run `./gradlew jar` and install the JAR from `build/libs/`. Follow the [server guide](docs/PLAYING.md) to create an arena, save a kit and run your first fight. [Customize chat, buttons and countdowns](docs/PLAYING.md#customizing-messages) in `plugins/RevPrac/messages.yml` and apply edits with `/revprac reload messages`.

## Verification

```bash
./gradlew spotlessCheck test jacocoTestReport jar
./scripts/smoke-run-paper.sh
```

The [build guide](docs/BUILDING.md) also covers live multiplayer, crash recovery, load tests and profiling. See the [project docs](docs/README.md) and [roadmap](ROADMAP.md) for architecture and scope.

## License

[MIT](LICENSE)
