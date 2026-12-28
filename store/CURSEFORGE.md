<p align="center">
  <img src="https://bitlcraft.github.io/luacore/showcase/banner.png" alt="LuaCore" />
</p>

<h2 align="center">Build Complete Minecraft Mods &amp; Modpack Scripts in Clean Lua</h2>

<p align="center">
  <strong>LuaCore</strong> pairs a fast sandboxed Lua scripting runtime with a full <strong>in-game Lua Modloader</strong>.<br />
  Prototype custom items, 3D Blockbench mobs, animated multiblock machines, GUIs, recipes, worldgen, and cross-mod addons live while Minecraft is running.
</p>

<p align="center">
  <img src="https://bitlcraft.github.io/luacore/showcase/showcase_reactor.gif" alt="Tri-Core 3D Animated Multiblock Reactor built 100% in Lua" />
</p>

<p align="center">
  <em>100% Lua showcase from <a href="https://bitlcraft.github.io/luacore/examples/">mini-tech.luamod</a> — animated Blockbench <code>.bbmodel</code> multiblock reactor with Molang animations, solid 3×3×3 hitboxes, and FE generation.</em>
</p>

<hr />

<h3>For Modpack Creators</h3>
<ul>
  <li><strong>Zero-Restart Prototyping:</strong> Register items, tools, armor, blocks, machines, and interactive menus live via <code>/luacore reload</code>; everything auto-promotes to native Minecraft registries on next boot.</li>
  <li><strong>Complete Pack Toolkit:</strong> Recipes with live <code>modify_result</code> crafting preview (preserve FE/NBT across tier upgrades), Recipe Schemas, Tags, Loot Engine, Worldgen DSL (ores, structures, dimensions), Trades, Brewing, Fuels, Stages, and unified <strong>JEI / REI / EMI</strong> support.</li>
  <li><strong>Universal Mod Addons:</strong> Interact with any installed Java mod or LuaCore mod through <code>luacore.java</code>, <code>luacore.registries</code>, <code>get_capability</code>, <code>get_component</code>/<code>set_component</code>, and <code>luacore.api</code>.</li>
</ul>

<h3>For Lua Mod Developers</h3>
<ul>
  <li><strong>Native 3D Blockbench &amp; Molang:</strong> Load <code>.bbmodel</code>, Bedrock <code>.geo.json</code>/<code>.animation.json</code>, and Java <code>.json</code> directly for mobs, bosses, projectiles, 3D items, wearable humanoid armor, animated BlockEntities, and Curios/Trinkets accessories.</li>
  <li><strong>32-Bit Synced Tech &amp; HUD:</strong> Build FE, Fluid, and Inventory machines with automatic hover tooltips on GUI bars, custom Keybinds, Shimmering HUD overlays, and Title/Pause Screen customization.</li>
  <li><strong>Built-In Lua Modloader (<code>luacore/mods/</code>):</strong> Ship folders or single-file <code>.luamod</code> / <code>.zip</code> packages with a <code>luacore.mod.lua</code> manifest, dependency checks, auto-generated Config UI, and one-click in-game packaging.</li>
</ul>

<p align="center">
  <img src="https://bitlcraft.github.io/luacore/showcase/showcase_modloader.png" alt="LuaCore In-Game Modloader UI" />
</p>

<h3>For Co-Op Worlds &amp; Servers</h3>
<ul>
  <li><strong>Per-World Mod Selection:</strong> Enable or disable LuaCore mods per world directly on the <strong>Create New World</strong> screen.</li>
  <li><strong>Automatic LAN &amp; Server Sync:</strong> Friends joining a LAN world or dedicated server automatically download missing LuaCore mods and virtual resource packs with SHA-256 verification.</li>
  <li><strong>Multilingual UI:</strong> Built-in <strong>English</strong>, <strong>Russian</strong>, and <strong>Chinese</strong> translations matching Minecraft's language.</li>
</ul>

<hr />

<h3>Real IDE Autocomplete Out of the Box</h3>

<p align="center">
  <img src="https://bitlcraft.github.io/luacore/showcase/showcase_ide.png" alt="Live LuaLS Autocomplete in Zed" />
</p>

<p>
  Run <code>/luacore dump</code> in-game and open your <code>luacore/</code> folder in <strong>Zed</strong>, <strong>VS Code</strong>, <strong>Neovim</strong>, or <strong>IntelliJ</strong> (with LuaLS) for typed completion, hover documentation, and literal registry IDs — or run <code>/luacore docs</code> for a searchable offline HTML reference.
</p>

<hr />

<h3>Quick Start</h3>
<ol>
  <li>Drop the <strong>LuaCore</strong> JAR into your Minecraft <code>mods/</code> folder.</li>
  <li>Place any <code>.luamod</code> / <code>.zip</code> archive or unpacked mod folder inside <code>luacore/mods/</code>.</li>
  <li>Start Minecraft and click the <strong>LuaCore</strong> button in the bottom-left corner of the Title Screen to manage mods and settings.</li>
  <li>Edit Lua scripts live and run <code>/luacore reload</code> in-game — no restart needed.</li>
</ol>
