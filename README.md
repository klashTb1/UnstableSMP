# Unstable SMP (Paper 1.21.11)

Build: `mvn package` (Java 21) -> `target/UnstableSMP.jar` -> drop into `plugins/`.

## Quick start
1. `/unstable lobby build` (stand where you want the lobby) - builds a platform, sets spawn and the PLAY pad.
2. Set `play.world` in config.yml, then `/unstable reload`.
3. `/unstable menu`, `/f menu`, `/null`, `/stasis build`, `/unstable bot spawn boss`.
4. Register buildings: `/unstable building set <id> <weapon|none> <radius> <name...>`
   (build or paste a schematic yourself; walking in = discovery + reward).

## Controls
- Shift+F = main menu. F while holding the Unstable nether star = settings. Right-click star = main menu.
- The I and H keys cannot be read by a server plugin. To bind them you need a client mod (e.g. a keybind-to-command mod)
  bound to `/unstable menu` and `/unstable settings`.

## Commands
/unstable (menu, settings, play, lobby set|build, give, points, spoke give|take, bot, building, reload, save)
/faction (create, invite, accept, kick, promote, demote, leader, claim, unclaim, sethome, home, ally, war, peace, info, top, kit ...)
/null (use <ability>, core)   /spoke (transform|beam|ultimate)   /stasis (enter, set, build, put, release)   /play

Faction kits: put the items (with enchantments) in your inventory, then `/f kit create <name> <minRank> <cooldownSeconds>`.

## Known limits
- Bots are armored Zombies with AI; vanilla mobs cannot wear custom skins. Skins need Mannequin entities or Citizens.
- Buildings are registered locations, not auto-generated structures (only the lobby and stasis chamber generate).
- Not compiled or tested yet - expect to fix small API mismatches on first build.
