# Modrinth & CurseForge Upload Metadata Cheat-Sheet (`1.0.0-beta.1`)

Use these values in the platform's own sidebar / version upload forms (so the description body stays clean and uncluttered):

## Project Info
- **Name:** `LuaCore`
- **Summary / Tagline:** `Full Lua Modloader & zero-restart modpack scripting engine with native 3D Blockbench, GUIs, HUD, LAN mod sync, and LuaLS IDE autocomplete.`
- **Version:** `1.0.0-beta.1` (Release Channel: **Beta**)
- **Minecraft:** `1.21.1`
- **Loaders:** `NeoForge` (`luacore-neoforge-1.21.1-1.0.0-beta.1.jar`) and `Fabric` (`luacore-fabric-1.21.1-1.0.0-beta.1.jar`)
- **Environment:** Both Client & Server (`required` on both; optional server-plugin streaming for Lua mods)
- **License:** `MIT` (note Cobalt Lua VM `BSD-3-Clause` in third-party credits / `META-INF/THIRD_PARTY_LICENSES.txt`)
- **Categories:** `Library`, `Utility`, `Optimization` / `API and Library`, `Modpack Tools`

## Sidebar Links
- **Wiki / Documentation:** `https://bitlcraft.github.io/luacore/`
- **Source Code:** `https://github.com/Bitlcraft/luacore`
- **Issue Tracker:** `https://github.com/Bitlcraft/luacore/issues`

## Platform File Dependencies (Set on Each Uploaded JAR!)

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
1. `store/gallery/banner.png` — Project Hero Banner (1280×360)
2. `store/gallery/showcase_architecture.png` — 4-Pillar Feature Overview (1280×620)
3. `store/gallery/showcase_reactor.png` — Mini-Tech 3D Tri-Core Multiblock Reactor (1280×720)
4. `store/gallery/showcase_ide.png` — VS Code + LuaLS `/luacore dump` Autocomplete (1280×720)
*(Tip: Also drop 1–2 live screenshots of the Title Screen LuaCore button, the LuaCore Mods screen, and Create World Mods screen into the platform Gallery tab!)*
