import fs from 'node:fs'
import path from 'node:path'

const docsRoot = path.resolve(import.meta.dirname, '..')
const publicDir = path.join(docsRoot, 'public')
fs.mkdirSync(publicDir, { recursive: true })

const orderedPaths = [
  'guide/getting-started.md',
  'guide/modloader-and-addons.md',
  'guide/folders-and-reloading.md',
  'guide/core-concepts.md',
  'guide/ide-and-tooling.md',
  'guide/commands.md',
  'guide/api-reference.md',
  'content/dual-engine.md',
  'content/items.md',
  'content/blocks.md',
  'content/entities.md',
  'content/models-3d.md',
  'content/curios-and-trinkets.md',
  'content/fluids-effects-tiers.md',
  'content/modification.md',
  'data/recipes.md',
  'data/tags.md',
  'data/loot.md',
  'data/worldgen.md',
  'data/vanilla-gameplay.md',
  'data/chat-and-commands.md',
  'events/index.md',
  'events/catalog.md',
  'client/ui-and-hud.md',
  'client/recipe-viewers.md',
  'client/tooltips-and-branding.md',
  'examples/index.md',
  'guide/kubejs-migration.md',
  'guide/plugin-api.md'
]

function stripFrontmatter(md) {
  return md.replace(/^\uFEFF?---\r?\n[\s\S]*?\r?\n---\r?\n?/, '').trim()
}

const sections = [
  '# LuaCore — Complete Single-File Wiki & API Reference (MC 1.21.1 NeoForge & Fabric)',
  '',
  '> Auto-generated from the official LuaCore VitePress documentation for offline reading and AI-assisted modpack development.',
  ''
]

for (const rel of orderedPaths) {
  const full = path.join(docsRoot, rel)
  if (!fs.existsSync(full)) continue
  const raw = fs.readFileSync(full, 'utf8')
  sections.push(`\n---\n<!-- source: ${rel} -->\n\n${stripFrontmatter(raw)}\n`)
}

fs.writeFileSync(path.join(publicDir, 'llms-full.txt'), sections.join('\n'), 'utf8')
console.log(`[luacore-docs] Generated public/llms-full.txt (${orderedPaths.length} max sections scanned)`)
