# Live verification, 2026-12-29

The working tree was tested with Java 21, Paper 1.21.11 build 133 and Mineflayer 4.39.1 on loopback. The commands are in [BUILDING.md](BUILDING.md). All five server checks exited successfully. The clients issued player commands and sent actual movement, inventory, block placement and melee packets.

| Check | Observed result |
| --- | --- |
| Gradle | 426 tests passed, none skipped, including eight PostgreSQL storage tests. |
| Paper smoke | Plugin enabled and server shut down cleanly. |
| Multiplayer on SQLite and PostgreSQL 16 | Four clients created two arenas and two kits, reloaded the registries and completed the same scenario against each database. |
| Message reload on both databases | A partial file changed the prefix, duel invitation, accept label, queue feedback and reload confirmation. A bad placeholder kept the last working text. Restoring defaults preserved the pending request and the players finished the duel. |
| Duel and spectator | Sword kill, request notification, accept, deny, cancel, rematch, countdown restrictions, spectate, exit and forfeit passed. Original locations, apples, armor removal and potion cleanup were checked after combat. |
| Concurrent queues | Two arenas hosted a ranked and an unranked fight at once. The ranked winner went from 1000 to 1016, the loser to 984. The unranked winner stayed at 1000. |
| Player data and operations | Stats, opponent history, cross-player lookup, repeated record import, export, disconnect and reconnect, reload refusal, season rollover and switch back, audit, metrics and integration diagnostics passed. |
| Events | Team invites, queue cancellation, leader restrictions, 2v2 friendly fire protection, forfeit, sword elimination, promotion and disband passed. A staff-run four-player bracket advanced through two withdrawals and a contested final. |
| Crash recovery on SQLite | Verified denied and allowed stone placements and normal rollback. Flushed the world, then killed the disposable process with a modified arena, two fighters, a spectator and a ranked ticket. After restart the block was gone, the spectator was restored and the queued player could leave. Both fighters received kits again, the arena was reserved once, and settlement and teardown completed. |
| Timers | An expired request could not be accepted. An idle duel ended as a timeout draw. |
| Database inspection | SQLite integrity checks returned `ok` for play, recovery and the 16-client load run. History contained 5, 4 and 24 solo rows respectively. Each database had zero runtime matches, queue tickets, player sessions and pending restorations after shutdown. |

## Load observations

The profiled run used four visible processors in the Paper JVM, a 1.5 GiB heap ceiling, local SQLite with WAL and full synchronization, 16 fighters, one referee and eight arenas. Three waves each started eight ranked matches, waited through countdown, and used one forfeit per pair. The test verified all equipment, arena counts, lobby returns and 24 completions and teardowns. Java Flight Recorder captured 42 seconds including startup.

| Wave | All kits received | All players restored | Paper 5 s average tick | Paper 5 s maximum tick |
| --- | ---: | ---: | ---: | ---: |
| 1 | 289 ms | 284 ms | 8.0 ms | 190.6 ms |
| 2 | 231 ms | 282 ms | 7.4 ms | 117.7 ms |
| 3 | 353 ms | 280 ms | 6.5 ms | 112.3 ms |

These client timings include command pacing and network polling. Paper's tick figures cover the entire server. There were spikes above the 50 ms tick budget. The test does not establish a production player limit or isolate the cause of individual spikes. For comparison, two earlier 12-fighter runs used the same command sequence. The first took 451–532 ms to equip all fighters and 381–635 ms to restore them. After enabling WAL, those ranges were 233–333 ms and 230–281 ms. Repeat on the intended hardware before sizing a server.

## Coverage limits

These are automated clients on a disposable flat world with shorter timers. Long-running public-server traffic, other Paper versions, network outages, external plugin interoperability and arbitrary physics or redstone edits were outside the run. Optional plugin presence probes were exercised without external plugins installed. The Bukkit event bridge and hunger and regeneration policy have automated Java tests. See [PLAYING.md](PLAYING.md) for operating limits.
