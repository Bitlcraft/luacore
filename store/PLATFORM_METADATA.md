# Modrinth & CurseForge Upload Metadata Cheat-Sheet (`1.0.0-beta.1`)

Use these values in the platform's own sidebar / version upload forms so the description body stays clean and uncluttered.

## Project Info
- **Name:** `LuaCore`
- **Summary / Tagline:** `In-game Lua Modloader & zero-restart modpack scripting engine with native 3D Blockbench, GUIs, HUD, LAN mod sync, and LuaLS IDE autocomplete.`
- **Version:** `1.0.0-beta.1` (Release Channel: **Beta**)
- **Minecraft:** `1.21.1`
- **Loaders:** `NeoForge` (`luacore-neoforge-1.21.1-1.0.0-beta.1.jar`) and `Fabric` (`luacore-fabric-1.21.1-1.0.0-beta.1.jar`)
- **Environment:** Both Client & Server (`required` on both; optional server-plugin streaming for Lua mods)
- **License:** `MIT` (note Cobalt Lua VM `BSD-3-Clause` in third-party credits / `META-INF/THIRD_PARTY_LICENSES.txt`)
- **Categories:** `Library`, `Utility` / `API and Library`, `Modpack Tools`

## Sidebar Links
- **Wiki / Documentation:** `https://bitlcraft.github.io/luacore/`
- **Source Code:** `https://github.com/Bitlcraft/luacore`
- **Issue Tracker:** `https://github.com/Bitlcraft/luacore/issues`

## Platform File Dependencies (Set on Each Uploaded JAR)

### NeoForge JAR (`luacore-neoforge-1.21.1-1.0.0-beta.1.jar`)
- **Required:** *(none — standalone!)*
- **Optional Integrations:**
  - **JEI (Just Enough Items)** — Modrinth: `jei` | CurseForge: `jei`
  - **Curios API** — Modrinth: `curios` | CurseForge: `curios`
  - **REI (Roughly Enough Items)** — Modrinth: `rei` | CurseForge: `roughly-enough-items`
  - **EMI** — Modrinth: `emi` | CurseForge: `emi`
  - **GuideME** — Modrinth: `guideme` | CurseForge: `guideme`

### Fabric JAR (`luacore-fabric-1.21.1-1.0.0-beta.1.jar`)
- **Required:**
  - **Fabric API** — Modrinth: `fabric-api` | CurseForge: `fabric-api`
- **Optional Integrations:**
  - **JEI (Just Enough Items)** — Modrinth: `jei` | CurseForge: `jei`
  - **Trinkets** — Modrinth: `trinkets` | CurseForge: `trinkets`
  - **REI (Roughly Enough Items)** — Modrinth: `rei` | CurseForge: `roughly-enough-items`
  - **EMI** — Modrinth: `emi` | CurseForge: `emi`
  - **GuideME** — Modrinth: `guideme` | CurseForge: `guideme`

## Ready-to-Upload Gallery Images (`store/gallery/`)

> **Important Modrinth Gallery Rule:** Modrinth crops Gallery cards to **16:9** (`954×536`). Do **not** upload `banner.png` (`1200×280`) to the Gallery tab — it belongs strictly at the top of Description! Upload only the pure 16:9 captures below:

1. `store/gallery/showcase_reactor.png` (`1280×720`, 16:9) — **Title:** `3D Animated Blockbench Multiblock Reactor (100% Lua)`
2. `store/gallery/showcase_modloader.png` (`1280×720`, 16:9) — **Title:** `Built-In LuaCore Modloader UI`
3. `store/gallery/showcase_ide.png` (`1440×810`, 16:9) — **Title:** `Live LuaLS IDE Autocomplete (/luacore dump in Zed)`

*(Also in `store/gallery/` and hosted live on GitHub Pages for Description embeds: `banner.png` 1200×280 Swiss-grid hero header and `showcase_reactor.gif` 960×540 seamless 20 FPS animated reactor loop.)*
