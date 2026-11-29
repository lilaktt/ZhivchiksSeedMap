# Zhivchik's SeedMap

An exact seed map for Minecraft **1.21–1.21.11 and 26.1–26.3** (Fabric and NeoForge, client-side only). Biomes and structures are computed by
**Minecraft's own world generator**, so they match the game one to one. Navigation HUD, automatic advance to the next
structure, loot detection and Xaero's Minimap waypoints.

![Seed map](images/map.png)

| Navigation HUD | Shared marks |
|---|---|
| ![Navigation HUD](images/hud.jpg) | ![Shared marks window](images/shared.png) |

![Illustrated Firebase guide](images/guide.png)

## Features

- **Exact seed map.** Biomes and every vanilla structure in all three dimensions: villages, outposts, mansions,
  monuments, temples, igloos, witch huts, ruins, shipwrecks, treasure, portals, mineshafts, ancient cities,
  trial chambers, strongholds, nether fortresses, bastions, fossils and end cities. In singleplayer datapacks and the
  world type are taken into account. On a server you only need the seed (`/seed` or `/seedmap seed <seed>`).
- **Smooth map.** Smooth zoom with the mouse wheel and buttons; the "find me" button flies to your position.
  When zoomed far out, nearby markers are grouped into numbered clusters instead of disappearing — click a cluster
  to zoom into it.
- **End cities with elytra listed separately.** "City with elytra" and "City without ship" are two categories.
  Navigation leads straight to the ship, not to the city entrance.
- **Stronghold → portal room.** The target coordinates are the portal room itself.
- **Navigation.** Left-click a structure or `➜` in the list for a HUD with an arrow and distance. On arrival the
  target is marked visited and the mod leads to the nearest unvisited structure of the same type.
- **Loot detection.** The mod reacts to what you do instantly: open a structure chest and take the loot, break it
  or hit the elytra item frame — the status becomes **"LOOTED BY YOU"** right away. An already empty chest,
  chests broken by someone else, missing elytra or a dismantled structure (control blocks are compared with the
  original template) — **"LOOTED"**, and navigation moves on.
- **Xaero's Minimap.** A temporary waypoint on the current target (visible on the minimap and the world map);
  after arrival it moves to the next structure.
- **Barrier.** A rectangle (world border, wall) navigation will not lead past.
- **Commands:** `/seedmap` (map), `/seedmap seed <seed>`, `/seedmap find <type>`, `/seedmap next`,
  `/seedmap looted` (mark looted and move on), `/seedmap stop`, `/seedmap realm <name|auto>`, `/seedmap dbrules`.
- **Several anarchies with one seed.** If a network runs several anarchies behind one address, the mod tells them
  apart (join command such as `/an3`, proxy messages, scoreboard and tab list) and keeps separate marks for each.
  You can also set it by hand in the "World" tab or with `/seedmap realm`.
- **Shared marks (optional).** Players with the same database see where others have been and what is looted — on
  servers and in singleplayer worlds. Any Firebase Realtime Database works (everything is encrypted with
  AES-256-GCM: the database shows no coordinates, server or seed), or your own server from `sync-server/`.
  Everything is set up with the **"Shared…"** button on the "World" tab: paste the database address, generate a
  secret, copy the database rules, copy the address and secret for friends, reconnect, and a step-by-step
  guide with real screenshots of the Firebase console and the mod on getting a free Firebase database.
- 12 languages: English, Ukrainian, Russian, German, French, Spanish, Italian, Portuguese (BR), Polish, Japanese,
  Korean, Chinese.

## Controls

| | |
|---|---|
| `M` | open the map |
| `N` | next target |
| Drag LMB / wheel | move / zoom |
| LMB on a structure | navigate to it |
| LMB on a cluster | zoom into it |
| RMB on a structure | menu: navigate, looted by you, looted by others, visited, clear marks, copy, only this type |
| RMB on empty map | waypoint here, copy coordinates |
| RMB on a type in the list | show only this type (again — show all) |
| MMB | copy coordinates |
| Space | fly to the player |

Sidebar tabs: **Structures** (filters, `➜` — nearest), **Target** (card, auto-advance, arrival radius, "Looted",
upcoming queue), **World** (seed, world type, biome height, barrier, HUD position, toggles, shared marks).

## Requirements

Client-side only, nothing is needed on the server. Optional: Xaero's Minimap.

**Fabric** (Fabric Loader + Fabric API):

| Jar | Minecraft | Java |
|---|---|---|
| `mc1.21-1.21.1` | 1.21, 1.21.1 | 21 |
| `mc1.21.4` | 1.21.4 | 21 |
| `mc1.21.6-1.21.8` | 1.21.6, 1.21.7, 1.21.8 | 21 |
| `mc1.21.9-1.21.10` | 1.21.9, 1.21.10 | 21 |
| `mc1.21.11` | 1.21.11 | 21 |
| `mc26.1-26.1.2` | 26.1, 26.1.1, 26.1.2 | 25 |
| `mc26.2` | 26.2 | 25 |
| `mc26.3` | 26.3 | 25 |

**NeoForge**:

| Jar | Minecraft | NeoForge | Java |
|---|---|---|---|
| `neoforge-1.21.1` | 1.21.1 | 21.1 | 21 |
| `neoforge-1.21.4` | 1.21.4 | 21.4 | 21 |
| `neoforge-1.21.8` | 1.21.8 | 21.8 | 21 |
| `neoforge-1.21.10` | 1.21.10 | 21.10 | 21 |
| `neoforge-1.21.11` | 1.21.11 | 21.11 | 21 |
| `neoforge-26.1.2` | 26.1.2 | 26.1.2 | 25 |
| `neoforge-26.2` | 26.2 | 26.2 | 25 |
| `neoforge-26.3` | 26.3 | 26.3 | 25 |

## Accuracy and limits

- The mod runs the vanilla generation code of the running Minecraft version: placement, frequency, weighted selection, biome and height
  checks, jigsaw start templates. Game tests compare the prediction with what the server really generated in
  chunks, for every structure set in all three dimensions and for 9000 biome samples.
- On servers with modified generation (datapacks, Paper/Spigot with custom `structure seeds`) the map shows the
  vanilla world for that seed.
- Loot detection only sees what the client sees: chest contents when you open them, broken containers, the
  elytra frame and blocks around you. A chest someone opened and closed without breaking looks untouched until you
  open it yourself.
- On Paper/Spigot item frames are visible from about 30 blocks, so elytra are checked once you fly up to the ship.

## Building

One source tree for every version and both loaders: `src/` with `//#if MC >= x` and `//#if FABRIC` / `//#if NEOFORGE`
directives that `gradle/mod.gradle` resolves per target.
`./gradlew :mc-26.1:build` builds one Fabric target (modules: `mc-1.21`, `mc-1.21.4`, `mc-1.21.6`, `mc-1.21.9`,
`mc-1.21.11`, `mc-26.1`, `mc-26.2`, `mc-26.3`), `-Pmc=<version>` picks another version the module covers.
`./gradlew :neo-26.1.2:build` builds one NeoForge target (modules: `neo-1.21.1`, `neo-1.21.4`, `neo-1.21.8`,
`neo-1.21.10`, `neo-1.21.11`, `neo-26.1.2`, `neo-26.2`, `neo-26.3`).
`./gradlew :mc-<target>:runClientGameTest` / `:neo-<target>:runClientGameTest` runs the game test.

## Config

`config/zhivchiks_seedmap.json` (everything can also be changed in game). Sync server: `sync-server/README.md`.

## License

Apache License 2.0 — see `LICENSE` and `NOTICE`. Author: lilaktt.
