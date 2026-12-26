import { defineConfig } from 'vitepress'

const REPO_URL = 'https://github.com/Bitlcraft/luacore'

export default defineConfig({
  base: '/luacore/',
  lastUpdated: true,
  cleanUrls: true,

  head: [
    ['link', { rel: 'icon', type: 'image/png', href: '/luacore/favicon.png' }],
    ['meta', { name: 'theme-color', content: '#000080' }],
    ['meta', { name: 'og:type', content: 'website' }],
    ['meta', { name: 'og:site_name', content: 'LuaCore Wiki' }]
  ],

  themeConfig: {
    logo: '/logo.svg',
    search: {
      provider: 'local',
      options: {
        locales: {
          ru: {
            translations: {
              button: { buttonText: 'Поиск', buttonAriaLabel: 'Поиск по документации' },
              modal: {
                noResultsText: 'Ничего не найдено по запросу',
                resetButtonTitle: 'Очистить',
                footer: { selectText: 'выбрать', navigateText: 'навигация', closeText: 'закрыть' }
              }
            }
          },
          zh: {
            translations: {
              button: { buttonText: '搜索文档', buttonAriaLabel: '搜索文档' },
              modal: {
                noResultsText: '无法找到相关结果',
                resetButtonTitle: '清除查询条件',
                footer: { selectText: '选择', navigateText: '切换', closeText: '关闭' }
              }
            }
          }
        }
      }
    },
    socialLinks: [
      { icon: 'github', link: REPO_URL }
    ]
  },

  locales: {
    root: {
      label: 'English',
      lang: 'en-US',
      title: 'LuaCore',
      description: 'High-performance Lua scripting & modpack engine for Minecraft 1.21.1 (NeoForge & Fabric) with zero-restart hot content prototyping.',
      themeConfig: {
        nav: [
          { text: 'Guide', link: '/guide/getting-started' },
          { text: 'Content & Hot-Add', link: '/content/dual-engine' },
          { text: 'Recipes & Data', link: '/data/recipes' },
          { text: 'Events', link: '/events/' },
          { text: 'Client & UI', link: '/client/ui-and-hud' },
          { text: 'Examples', link: '/examples/' }
        ],
        sidebar: [
          {
            text: 'Getting Started',
            items: [
              { text: 'Introduction & Installation', link: '/guide/getting-started' },
              { text: 'Modloader, Addons & LAN Sync (v2.0)', link: '/guide/modloader-and-addons' },
              { text: 'Folder Structure & Reloading', link: '/guide/folders-and-reloading' },
              { text: 'Core Concepts (Items, NBT, Data)', link: '/guide/core-concepts' },
              { text: 'IDE Setup & LuaLS Autocomplete', link: '/guide/ide-and-tooling' },
              { text: 'Commands & Profiler', link: '/guide/commands' },
              { text: 'Exact API & .bbmodel Schema', link: '/guide/api-reference' }
            ]
          },
          {
            text: 'Custom Content (Dual-Engine)',
            items: [
              { text: 'Zero-Restart Auto-Promotion', link: '/content/dual-engine' },
              { text: 'Items, Tools, Armor & Food', link: '/content/items' },
              { text: 'Blocks & BlockEntities', link: '/content/blocks' },
              { text: 'Custom Entities, Bosses & AI', link: '/content/entities' },
              { text: '3D Blockbench Models & Molang', link: '/content/models-3d' },
              { text: 'Curios API & Trinkets (3D)', link: '/content/curios-and-trinkets' },
              { text: 'Fluids, Portals, Tiers & Tabs', link: '/content/fluids-effects-tiers' },
              { text: 'Modifying Vanilla & Modded Content', link: '/content/modification' }
            ]
          },
          {
            text: 'Data & Gameplay',
            items: [
              { text: 'Recipes & Declarative Schemas', link: '/data/recipes' },
              { text: 'Tags', link: '/data/tags' },
              { text: 'Built-in Loot Engine', link: '/data/loot' },
              { text: 'Worldgen DSL', link: '/data/worldgen' },
              { text: 'Trades, Brewing, Compost & Stages', link: '/data/vanilla-gameplay' },
              { text: 'Chat & Custom Commands', link: '/data/chat-and-commands' }
            ]
          },
          {
            text: 'Events Reference',
            items: [
              { text: 'Event System Overview', link: '/events/' },
              { text: 'Full Event Catalog (82+)', link: '/events/catalog' }
            ]
          },
          {
            text: 'Client, UI & Branding',
            items: [
              { text: 'HUD (Painter v2), Menus & Keybinds', link: '/client/ui-and-hud' },
              { text: 'Unified Recipe Viewer (JEI/REI/EMI)', link: '/client/recipe-viewers' },
              { text: 'Tooltips, Lang & Window Branding', link: '/client/tooltips-and-branding' }
            ]
          },
          {
            text: 'Ecosystem',
            items: [
              { text: 'Examples & Mod Showcase', link: '/examples/' },
              { text: 'Migrating from KubeJS', link: '/guide/kubejs-migration' },
              { text: 'Java & Lua Plugin API', link: '/guide/plugin-api' }
            ]
          }
        ],
        editLink: {
          pattern: `${REPO_URL}/edit/main/docs/:path`,
          text: 'Edit this page on GitHub'
        },
        footer: {
          message: 'Released under the MIT License.',
          copyright: 'Copyright © 2026 Bitlcraft — LuaCore'
        }
      }
    },

    ru: {
      label: 'Русский',
      lang: 'ru-RU',
      title: 'LuaCore',
      description: 'Мощный Lua-движок для создания модов и модпаков в Minecraft 1.21.1 (NeoForge и Fabric) с добавлением предметов, блоков и GUI без перезапуска игры.',
      themeConfig: {
        nav: [
          { text: 'Старт', link: '/ru/guide/getting-started' },
          { text: 'Контент без рестарта', link: '/ru/content/dual-engine' },
          { text: 'Рецепты и данные', link: '/ru/data/recipes' },
          { text: 'События', link: '/ru/events/' },
          { text: 'Клиент и UI', link: '/ru/client/ui-and-hud' },
          { text: 'Примеры', link: '/ru/examples/' }
        ],
        sidebar: [
          {
            text: 'Начало работы',
            items: [
              { text: 'Введение и установка', link: '/ru/guide/getting-started' },
              { text: 'Модлоадер, аддоны и LAN (v2.0)', link: '/ru/guide/modloader-and-addons' },
              { text: 'Структура папок и перезагрузка', link: '/ru/guide/folders-and-reloading' },
              { text: 'Базовые концепты (ItemStack, NBT, Data)', link: '/ru/guide/core-concepts' },
              { text: 'VS Code и автодополнение LuaLS', link: '/ru/guide/ide-and-tooling' },
              { text: 'Команды и профайлер', link: '/ru/guide/commands' },
              { text: 'Точный API и схема .bbmodel', link: '/ru/guide/api-reference' }
            ]
          },
          {
            text: 'Свой контент (Dual-Engine)',
            items: [
              { text: 'Добавление без рестарта (Auto-Promotion)', link: '/ru/content/dual-engine' },
              { text: 'Предметы, инструменты, броня и еда', link: '/ru/content/items' },
              { text: 'Блоки и BlockEntities (энергия/жидкости)', link: '/ru/content/blocks' },
              { text: 'Кастомные сущности, боссы и AI', link: '/ru/content/entities' },
              { text: '3D-модели Blockbench и Molang', link: '/ru/content/models-3d' },
              { text: 'Curios API и Trinkets (3D)', link: '/ru/content/curios-and-trinkets' },
              { text: 'Жидкости, порталы, тиры и вкладки', link: '/ru/content/fluids-effects-tiers' },
              { text: 'Модификация ванили и модов', link: '/ru/content/modification' }
            ]
          },
          {
            text: 'Данные и геймплей',
            items: [
              { text: 'Рецепты и декларативные схемы', link: '/ru/data/recipes' },
              { text: 'Теги', link: '/ru/data/tags' },
              { text: 'Встроенный движок лута', link: '/ru/data/loot' },
              { text: 'Worldgen DSL (руды и биомы)', link: '/ru/data/worldgen' },
              { text: 'Торги, зельеварение, компост и стадии', link: '/ru/data/vanilla-gameplay' },
              { text: 'Чат и кастомные команды', link: '/ru/data/chat-and-commands' }
            ]
          },
          {
            text: 'Справочник событий',
            items: [
              { text: 'Как устроена шина событий', link: '/ru/events/' },
              { text: 'Полный каталог событий (82+)', link: '/ru/events/catalog' }
            ]
          },
          {
            text: 'Клиент, UI и брендинг',
            items: [
              { text: 'HUD (Painter v2), GUI-меню и кейбинды', link: '/ru/client/ui-and-hud' },
              { text: 'Единый Recipe Viewer (JEI/REI/EMI)', link: '/ru/client/recipe-viewers' },
              { text: 'Тултипы, переводы и окно игры', link: '/ru/client/tooltips-and-branding' }
            ]
          },
          {
            text: 'Экосистема',
            items: [
              { text: 'Примеры и витрина модов', link: '/ru/examples/' },
              { text: 'Переезд с KubeJS на LuaCore', link: '/ru/guide/kubejs-migration' },
              { text: 'Plugin API (Java и Lua)', link: '/ru/guide/plugin-api' }
            ]
          }
        ],
        outline: { label: 'На этой странице' },
        docFooter: { prev: 'Назад', next: 'Далее' },
        lastUpdated: { text: 'Обновлено' },
        editLink: {
          pattern: `${REPO_URL}/edit/main/docs/:path`,
          text: 'Редактировать на GitHub'
        },
        footer: {
          message: 'Распространяется под лицензией MIT.',
          copyright: '© 2026 Bitlcraft — LuaCore'
        }
      }
    },

    zh: {
      label: '简体中文',
      lang: 'zh-CN',
      title: 'LuaCore',
      description: '适用于 Minecraft 1.21.1（NeoForge & Fabric）的高性能 Lua 魔改与整合包脚本引擎，支持免重启热添加物品、方块与 GUI。',
      themeConfig: {
        nav: [
          { text: '快速开始', link: '/zh/guide/getting-started' },
          { text: '免重启内容', link: '/zh/content/dual-engine' },
          { text: '配方与数据', link: '/zh/data/recipes' },
          { text: '事件', link: '/zh/events/' },
          { text: '客户端与界面', link: '/zh/client/ui-and-hud' },
          { text: '示例', link: '/zh/examples/' }
        ],
        sidebar: [
          {
            text: '快速开始',
            items: [
              { text: '简介与安装', link: '/zh/guide/getting-started' },
              { text: '模组加载器、附属与 LAN (v2.0)', link: '/zh/guide/modloader-and-addons' },
              { text: '目录结构与热重载', link: '/zh/guide/folders-and-reloading' },
              { text: '核心概念 (物品/NBT/组件)', link: '/zh/guide/core-concepts' },
              { text: 'VS Code 与 LuaLS 自动补全', link: '/zh/guide/ide-and-tooling' },
              { text: '内置命令与性能分析器', link: '/zh/guide/commands' },
              { text: '完整 API 与 .bbmodel 规范', link: '/zh/guide/api-reference' }
            ]
          },
          {
            text: '自定义内容 (双引擎)',
            items: [
              { text: '免重启热注册 (Auto-Promotion)', link: '/zh/content/dual-engine' },
              { text: '物品、工具、盔甲与食物', link: '/zh/content/items' },
              { text: '方块与方块实体', link: '/zh/content/blocks' },
              { text: '自定义实体、Boss 与混合 AI', link: '/zh/content/entities' },
              { text: 'Blockbench 3D 模型与 Molang', link: '/zh/content/models-3d' },
              { text: 'Curios API 与 Trinkets (3D)', link: '/zh/content/curios-and-trinkets' },
              { text: '流体、传送门、材质等级与创造标签', link: '/zh/content/fluids-effects-tiers' },
              { text: '修改原版与模组内容', link: '/zh/content/modification' }
            ]
          },
          {
            text: '数据与玩法',
            items: [
              { text: '配方与声明式 Schema', link: '/zh/data/recipes' },
              { text: '标签 (Tags)', link: '/zh/data/tags' },
              { text: '内置战利品引擎', link: '/zh/data/loot' },
              { text: '世界生成 DSL', link: '/zh/data/worldgen' },
              { text: '村民交易、酿造、堆肥与阶段', link: '/zh/data/vanilla-gameplay' },
              { text: '聊天与自定义命令', link: '/zh/data/chat-and-commands' }
            ]
          },
          {
            text: '事件参考',
            items: [
              { text: '事件系统概览', link: '/zh/events/' },
              { text: '完整事件目录 (82+)', link: '/zh/events/catalog' }
            ]
          },
          {
            text: '客户端与 UI',
            items: [
              { text: 'HUD (Painter v2)、容器界面与按键绑定', link: '/zh/client/ui-and-hud' },
              { text: '统一配方查看器 (JEI/REI/EMI)', link: '/zh/client/recipe-viewers' },
              { text: '提示框、语言与窗口定制', link: '/zh/client/tooltips-and-branding' }
            ]
          },
          {
            text: '生态与进阶',
            items: [
              { text: '脚本示例与展示模组', link: '/zh/examples/' },
              { text: '从 KubeJS 迁移', link: '/zh/guide/kubejs-migration' },
              { text: 'Java & Lua 插件 API', link: '/zh/guide/plugin-api' }
            ]
          }
        ],
        outline: { label: '本页目录' },
        docFooter: { prev: '上一页', next: '下一页' },
        lastUpdated: { text: '最后更新于' },
        editLink: {
          pattern: `${REPO_URL}/edit/main/docs/:path`,
          text: '在 GitHub 上编辑此页'
        },
        footer: {
          message: '基于 MIT 协议发布。',
          copyright: '© 2026 Bitlcraft — LuaCore'
        }
      }
    }
  }
})
