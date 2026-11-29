# Changelog

## 1.0.2

- NeoForge support: Minecraft 1.21.1, 1.21.4, 1.21.8, 1.21.10, 1.21.11, 26.1.2, 26.2 and 26.3, same features as on
  Fabric (map, navigation HUD, loot detection, shared marks, `/seedmap` commands, Xaero's Minimap waypoints).
- Fixed a crash on Minecraft 26.3 when entering a world (the unbound "Toggle HUD" key used an invalid key code).
- The numpad minus key zooms the map out on 26.3 again.

## 1.0.1

- The shared marks guide now uses real screenshots of the Firebase console and the mod (English) instead of drawings.
- Guide step 3 follows the current Firebase console menu: Databases & Storage → Realtime Database.
- Real screenshots in the README.

## 1.0.0 — first public release

- Minecraft 1.21–1.21.1, 1.21.4, 1.21.6–1.21.8, 1.21.9–1.21.10, 1.21.11, 26.1–26.1.2, 26.2 and 26.3 (Fabric).
- Exact biome and structure map from the seed (vanilla generator of the running version), three dimensions.
- Smooth map: smooth zoom (wheel, buttons, keys) and a smooth flight to the player with the "find me" button.
- Marker clusters when zoomed far out (can be turned off with "Group markers" on the "World" tab); hover for a
  breakdown by type, click to zoom in.
- Navigation HUD, automatic advance to the next unvisited structure, arrival radius.
- End cities: "with elytra" (target is the ship) and "without ship" separately. Stronghold target is the portal room.
- Loot detection that reacts instantly to opening, emptying or breaking structure chests and to hitting the elytra
  frame; status **"LOOTED BY YOU"** vs **"LOOTED"**; control blocks are compared with the template to detect
  dismantled structures.
- "LOOTED" banner under the crosshair and a "Nearby" panel with the status of nearby structures.
- Right-click menu on map markers: navigate, looted by you, looted by others, visited, clear marks, copy
  coordinates, only this type. Right-click a type in the list to show only that type.
- Xaero's Minimap waypoints on the current target.
- Navigation barrier, draggable HUD, client commands `/seedmap`.
- Telling apart anarchies (sub-servers) with one seed: separate marks for each, automatic + `/seedmap realm`.
- Optional shared marks: Firebase Realtime Database (encrypted, change stream) or your own `sync-server/`; works on
  servers and in singleplayer. Settings window with paste, secret generator, rules, "copy for friends", reconnect
  and an illustrated step-by-step Firebase guide; automatic reconnect when the database stops responding.
- 12 languages.
