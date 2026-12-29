# Running a practice server

Build with Java 21 and `./gradlew jar`. Copy the plugin JAR from `build/libs/` to a Paper 1.21.11 server's `plugins/` directory and start it. Paper downloads the runtime libraries on first boot. Confirm `RevPrac enabled` in the log and use `/revprac status`. SQLite is the default. For PostgreSQL, stop the server, set `storage.backend` to `postgresql` and fill in the JDBC URL, credentials and optional schema in `plugins/RevPrac/config.yml`. Back up the data folder and database before upgrades. Stop the server before copying SQLite files.

## Set up a match

1. As an operator, build a flat, unobstructed practice area away from the lobby. Stand at the first spawn facing the opponent. Run `/revprac arena create pit 12`. The cuboid extends 12 blocks horizontally from the center block and eight blocks vertically in each direction. The second spawn defaults to two blocks east, or one for radius one.
2. Stand at each desired spawn and face the other side. Run `/revprac arena setspawn pit 1` and `/revprac arena setspawn pit 2`. Both points must lie inside the cuboid. Check the floor, headroom and separation. Use separate, non-overlapping arenas for concurrent fights.
3. Equip your weapon, armor, hotbar, offhand and desired potion effects. Run `/revprac kit save blade ranked no-regen`. Use a fresh ID for each kit. The optional flags are `ranked`, `build`, `hunger` and `no-regen`. Defaults allow natural regeneration, disable hunger loss and building, and permit unranked play.
4. Return to the lobby. Have one player send `/duel Fern pit blade` and the other run `/duel accept Rook`, substituting the actual usernames. Combat unlocks after the countdown. Use `/duel request <player> <arena> <kit>` for names that collide with subcommands. The recipient can deny and the sender can cancel.
5. Review `/stats summary blade`, `/stats history [page]` and `/revprac status`. After teardown, each player should have their original location and inventory and the arena should be available again.

Registry changes persist to `arenas.yml` and `kits.yml`. Edit these files while idle and use `/revprac reload registries` to validate and reload them. Restart for timing and database changes.

## Using chat in Minecraft

Open chat with **T** (the default key). Hover over a bracketed button to see the command, then click to run it. Clicking a command in a help message fills the chat box so you can finish typing before you send it.

- A duel invitation shows the challenger, time window, kit and arena. Choose **Accept** or **Decline**. The sender can choose **Cancel**. Party invites and open tournaments offer **Join**.
- Watch the countdown above your hotbar. **Fight!** marks the start of combat. Use **Leave** on your queue or spectator message to return to the lobby.
- After a solo match, check the result and any rating change. Choose **Stats** for that kit or **Rematch** to challenge an online opponent again. Rematches still require a recent match and an available opponent.
- In `/stats history`, hover over a match for the finish time in UTC and how it ended. Use **Previous** and **Next** to turn pages. Staff can do the same in `/records history`.

## Customizing messages

RevPrac creates `plugins/RevPrac/messages.yml` on first startup. Edit the generated file as UTF-8 and run `/revprac reload messages` with `revprac.admin`. The next message uses the new settings, even during a duel. Old chat lines stay unchanged. You can keep just the keys you want to override. Missing keys use the [bundled defaults](../src/main/resources/messages.yml).

For example, these settings give a server a purple prefix, a shorter duel invitation and a different accept button.

```yaml
theme:
  accent: '#B596FF'
shared:
  prefix: '<accent><bold>Arena</bold></accent> › '
duel:
  invite: |-
    {prefix}<light>{player} challenged you!</light>
      {kit} on {arena} • {seconds}s
      {accept}  {decline}
button:
  accept: '<good><bold>[Play]</bold></good>'
match:
  countdown: '<highlight>Ready in {seconds}s</highlight>'
```

- Use quoted strings or `|-` for multiple lines. Set a standalone chat message such as `match.start` to `''` to hide it.
- Theme colors use `#RRGGBB`. Templates support matching MiniMessage color and decoration tags, gradients, rainbow and `<newline>`. Close formatting tags in reverse order. The six theme names also work as tags.
- The keys under `shared` are reusable tokens such as `{prefix}` and `{dot}`. Shared values contain formatted text only. Other placeholders come from each entry in the bundled file. Move, repeat or remove them within that entry. Player names and other live values are inserted literally.
- Keep action tokens such as `{accept}` to retain clickable buttons. Edit `button` for labels and hover text. The server controls which commands run and which help entries fill in chat. An edited command example under `usage` changes its appearance only.
- Change `error.fallback` to hide or reword unexpected service details. Startup and diagnostic logs stay in English. Paper may hide commands from players without permission before RevPrac can send a reply.

If validation fails, check the console, fix the file and reload again. The last working messages stay active. On a fresh boot with a broken file, RevPrac uses its bundled defaults and leaves the file untouched. To regenerate the full file, rename your copy before reloading.

## Player commands

- `/duel rematch <player>` reuses the latest mutual match in the active season within the configured request window. `/duel forfeit` concedes. `/duel spectate <player>` joins an active solo fight. `/duel leave` exits spectating.
- `/queue join ranked blade` and `/queue join unranked blade` match players automatically. Use `/queue status` and `/queue leave`. Only decisive ranked results change Elo.
- `/party create`, `/party invite <player>`, `/party join <leader>`, `/party status`, `/party leave` and `/party disband` manage membership. A departing leader passes leadership to the earliest remaining member.
- Leaders use `/party queue <kit>` or `/party dequeue`. Two parties with the same size and kit fight together, starting at two players per side. Teammates share their side's spawn. Friendly melee and projectile damage is blocked. Death, disconnect or `/party forfeit` eliminates one player. The last team standing wins.
- Staff open one bracket with `/tournament create Cup blade 8`. Players use `/tournament join`, `/tournament status` and `/tournament leave`. Staff use `/tournament start` or `/tournament cancel`. Capacity is 2–128. Registration order seeds the bracket, an odd entrant gets a bye, and draws replay. One pairing runs at a time.

Party and tournament fights are unranked and separate from solo history, ratings and solo lifecycle metrics. Party membership, brackets, invitations and team queues are in memory. After a crash, event players recover their lobby snapshots. Solo matches restart with a fresh countdown if both players return, are free and the arena and kit remain available. Spectators return to the lobby. Queued solo players resume with a fresh search clock.

## Staff tools and limits

- `/revprac status`, `metrics`, `audit [limit]` and `integrations` show current activity, solo lifecycle counters, recent audit records and optional plugin presence. Presence checks do not install or configure third-party plugins.
- `/revprac season list`, `create <id>` and `activate <id>` manage logical seasons. Finish active gameplay and outstanding requests before switching seasons.
- `/records summary <player> <kit>`, `/records history <player> [page]` and `/records export <player>` accept a UUID or unambiguous exact name. Exports go under `exports/player-records/`. Copy a trusted bundle to `imports/player-records/` and run `/records import <file.yml>`. Import replaces that player's current-season ratings and aggregates. Profiles remain global.
- Staff setup and bracket administration require `revprac.admin`. Cross-player commands require `revprac.records` and its `lookup` or `transfer` permission. Player command permissions default to everyone. See [plugin.yml](../src/main/resources/plugin.yml).
- Use simple blocks such as stone for build kits. The plugin journals direct block edits and restores their original block data on release or startup. It restricts multi-block placements, containers, gravity blocks, buckets and several destructive items. It does not snapshot whole worlds, physics cascades, entities or changes by other plugins. Use dedicated protected arenas and keep world backups.
