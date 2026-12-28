<p align="center">
  <img src="https://bitlcraft.github.io/luacore/showcase/banner.png" alt="LuaCore Banner" />
</p>

<h2 align="center">Write Full Minecraft Content Mods &amp; Modpack Scripts in Clean Lua</h2>

<p align="center">
  <strong>LuaCore</strong> pairs a fast, sandboxed Lua scripting runtime with a complete <strong>in-game Lua Modloader</strong>.<br />
  Create custom items, 3D Blockbench mobs, animated multiblock machines, GUIs, recipes, worldgen, and cross-mod addons — live while Minecraft is running.
</p>

<p align="center">
  <img src="https://bitlcraft.github.io/luacore/showcase/showcase_architecture.png" alt="LuaCore Architecture Overview" />
</p>

<hr />

<h3>For Modpack Creators</h3>
<ul>
  <li><strong>Zero-Restart Prototyping:</strong> Add items, tools, armor, blocks, machines, and interactive menus on the fly with <code>/luacore reload</code>; everything automatically promotes to native Minecraft registries on next boot.</li>
  <li><strong>Complete Pack Toolkit:</strong> Recipes with live <code>modify_result</code> preview (preserve FE/NBT across upgrades), Declarative Recipe Schemas, Tags, Loot Tables, Worldgen DSL (ores, structures, custom dimensions), Villager Trades, Brewing, Fuels, Stages, and unified <strong>JEI / REI / EMI</strong> integration.</li>
  <li><strong>Universal Mod Addons:</strong> Bridge into any installed Java mod or LuaCore mod via <code>luacore.java</code>, <code>luacore.registries</code>, <code>get_capability</code>, <code>get_component</code>/<code>set_component</code>, and <code>luacore.api</code>.</li>
</ul>

<h3>For Lua Mod Developers</h3>
<ul>
  <li><strong>Built-In Lua Modloader (<code>luacore/mods/</code>):</strong> Ship unpacked folders or single-file <code>.luamod</code> / <code>.zip</code> packages with a <code>luacore.mod.lua</code> manifest, dependency checks, auto-generated Config UI, and one-click in-game packaging.</li>
  <li><strong>Native 3D Blockbench &amp; Molang:</strong> Drop in <code>.bbmodel</code>, Bedrock <code>.geo.json</code>/<code>.animation.json</code>, or Java <code>.json</code> models for animated mobs, bosses, projectiles, 3D items, wearable humanoid armor, animated BlockEntities, and Curios/Trinkets accessories — plus inline Base64 PNG and ASCII pixel-art textures.</li>
  <li><strong>32-Bit Synced Tech &amp; HUD:</strong> Build FE, Fluid, and Inventory machines with automatic hover tooltips on GUI bars, plus custom Keybinds, Shimmering HUD overlays, and Title/Pause Screen customization.</li>
</ul>

<h3>For Servers &amp; Co-Op Worlds</h3>
<ul>
  <li><strong>Per-World Mod Selection:</strong> Choose which LuaCore mods are enabled for each world directly inside the <strong>Create New World</strong> screen.</li>
  <li><strong>Automatic LAN &amp; Server Sync:</strong> Friends joining a LAN world or dedicated server automatically receive missing LuaCore mods and virtual resource packs with SHA-256 verification and live reload broadcasts.</li>
  <li><strong>Multilingual In-Game UI:</strong> Built-in <strong>English</strong>, <strong>Russian</strong>, and <strong>Chinese</strong> UI translations matching Minecraft's language setting.</li>
</ul>

<hr />

<h3>Flagship Example: Mini-Tech (100% Lua)</h3>

<p align="center">
  <img src="https://bitlcraft.github.io/luacore/showcase/showcase_reactor.png" alt="Mini-Tech 3D Tri-Core Multiblock Reactor" />
</p>

<p>
  Try <code>mini-tech.luamod</code> from our <a href="https://bitlcraft.github.io/luacore/examples/">Examples Gallery</a> to see what a single LuaCore package can do:
</p>
<ol>
  <li><strong>Tri-Core 3-in-1 Animated 3D Multiblock Reactor</strong> — 3×3×3 assembly with solid 3×3×3 hitboxes combining Solar, Carnotite Nuclear, and Lava/Magma Thermo generation.</li>
  <li><strong>5-Tier Portable Batteries</strong> — custom Curios/Trinkets <code>battery</code> slot with 100% energy-preserving crafting upgrades and a left-edge shimmering FE HUD.</li>
  <li><strong>3D Energy Armor, 3D Plasma Paxel &amp; 3D Charging Dock</strong> — wearable Blockbench armor, wireless walk-on charging pad, and custom machine GUI.</li>
  <li><strong>Carnotite Ore &amp; 3D Irradiated Zombie</strong> — custom underground ore generation and animated 3D mob drops.</li>
</ol>

<hr />

<h3>First-Class IDE Autocomplete</h3>

<p align="center">
  <img src="https://bitlcraft.github.io/luacore/showcase/showcase_ide.png" alt="LuaCore VS Code LuaLS Autocomplete" />
</p>

<p>
  Run <code>/luacore dump</code> in-game and open your <code>luacore/</code> folder in VS Code (with the <strong>Lua</strong> extension) to get full hover documentation, parameter types, and autocomplete for every loaded item, block, entity, event, and method — or run <code>/luacore docs</code> for a searchable offline HTML reference.
</p>

<hr />

<h3>Quick Start</h3>
<ol>
  <li>Drop the <strong>LuaCore</strong> JAR into your Minecraft <code>mods/</code> folder.</li>
  <li>Place any <code>.luamod</code> / <code>.zip</code> package or unpacked mod folder inside <code>luacore/mods/</code>.</li>
  <li>Start Minecraft and click the <strong>LuaCore</strong> button in the bottom-left corner of the Title Screen to manage mods and settings.</li>
  <li>Edit Lua scripts live and run <code>/luacore reload</code> in-game to apply changes immediately without restarting.</li>
</ol>
