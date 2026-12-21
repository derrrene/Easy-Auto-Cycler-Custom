<div align="center">

<img src="https://cdn.modrinth.com/data/L1k78Y2G/acbdefb8d3bfcf4ee747142da8c7d20bead9f34c.png" width="112" alt="Easy Auto Cycler icon">

# Easy Auto Cycler (Custom AI-Modified Fork)

**Pick the trade you want. Press <kbd>Y</kbd>. Let the villager do the work.**

</div>

> [!IMPORTANT]
> **AI-Generated / AI-Made Disclaimer:** All modifications in this fork (`3.1.3-custom.12` and earlier `custom` builds) were created with AI assistance based on Uncraftbar's open-source, MIT-licensed [Easy-Auto-Cycler](https://github.com/Uncraftbar/Easy-Auto-Cycler). This fork is an independent community modification and is not affiliated with, maintained by, or endorsed by Uncraftbar.

## What's Added in This Custom Build (`3.1.3-custom.12`)

- **Possible Trades & Lowest Prices Tab (No Cycling Required):** Built directly into **Configure Auto Cycler** as a second tab (or press <kbd>V</kbd> to jump straight to it). Inspects all possible trades across levels 1–5 for any vanilla or modded villager profession (plus Wandering Traders and Easy Villagers trader blocks) without rolling the villager in-world, showing exact/probed emerald price ranges and highlighting the lowest possible price.
  - **Random Enchants on Tools, Weapons & Armor:** Hover any enchanted tool, weapon, or armor trade in **Possible Trades** to see all rollable random enchantments, achievable level ranges, and minimum emerald costs (and search directly by enchantment name like `fortune` or `protection`).
  - **`Books: All` / `Books: Max Only` Toggle:** Hides low-level multi-tier enchanted books (such as *Efficiency I–IV* or *Bane of Arthropods I–IV*) while keeping max-level books (*Efficiency V*, *Mending*, *Silk Touch*, etc.).
  - **One-Click Filter Creation:** Click **`+ Min`** to add a filter at the trade's exact lowest price, or **`Edit`** to customize it before saving.
- **Profession-Scoped Filters & Smart Warnings:**
  - Opening **Configure Auto Cycler** from a villager shows **only that villager's settings and trades** on the **Filters & Settings** tab (e.g., Mason only shows Mason filters and hides irrelevant Enchantment fields in the filter editor, while Librarian shows Librarian filters and enchanted books).
  - Autocomplete IDs in the filter editor are scoped to items, payments, and enchantments that profession actually trades.
  - Shows a live non-blocking warning in the filter editor, filter list (`⚠`), and chat if your `Max Payment Cost` is set below the villager's base minimum price (or if the profession doesn't offer that trade/level).
  - Automatically reconciles mismatched filters (e.g., older flat-list filters migrated into Librarian) into the profession that actually offers them.
- **JEI Overlay & Drag-and-Drop Integration (Optional):** When JEI is installed, the **Configure Auto Cycler** and **Edit Filter** screens reserve space so JEI renders on the right side, and you can drag-and-drop items or enchanted books directly from JEI into the filter editor inputs.
- **All Villager Types & Dual Mod Support:** Supports all professions, buy/sell emerald trades (including an **Any Payment Item** option), and automatically falls back between **Easy Villagers** and **Trade Cycling**.
- **Configurable Cycling Speed, Quit Timer & Max Cycles:** Set **`Delay (ticks)`** (`0` = max speed), **`Quit (sec, 0=off)`**, and **`Max Cycles (0=off)`** inside **Configure Auto Cycler** (saved in `config/easyautocycler-client.json`), with a live status bar on the trading screen while running.
- **UI Rendering & Performance Improvements (`3.1.3-custom.6` – `3.1.3-custom.12`):**
  - Keeps trade cycling running continuously while you open and edit **Configure Auto Cycler** or **Edit Filter**, displays a live cycling status HUD pill in those screens, applies lowered cycle delays and updated filters/quit limits immediately, and allows toggling cycling with <kbd>Y</kbd> when no text box is focused (`custom.12`).
  - Adds **Gear** filtering (`All`, `Armor`, `Helmet`, `Chest`, `Legs`, `Boots`, `Sword`, `Pick`, `Axe`, `Shovel`, `Hoe`, `Bow/Xbow`, `Trident/Mace`, `Tools`), **`Sort: Gear`** grouping, and searchable gear keywords for both traded items and enchanted books (`custom.12`).
  - Unwraps mod-wrapped Librarian book listings and expands analytical emerald ranges so random book trades show exact `Lowest: X em (min-max)` ranges instead of single-sample fixed prices (`custom.11`).
  - Fixes scrolled-page tooltip/hover detection in `ScrollableContainer` (`custom.10`), improves probed Enchanted Book display names and hover hitboxes (`custom.9`), and fixes a `FilterEditorScreen` init NPE (`custom.8`).
  - Renders JEI cleanly beside the config & filter editor panels without an overlay film dimming JEI.
  - Session-cached villager trade analysis, fast-pathed deterministic trade probing, precomputed random-enchant lookup tables, mtime-cached config reads, and cached GUI/HUD rendering to eliminate per-frame allocations.
  - Guards against cycling locked villagers, prevents `Y`/`V` keybinds from firing while typing in JEI search, fixes stale villager context matching, preserves drafts on window resize, clips long labels/banners, and fixes upward-opening dropdown clicks and scroll clipping.

---

### Upstream Project Overview & Links

<div align="center">

<a href="https://modrinth.com/mod/easy-auto-cycler"><img alt="Get it on Modrinth" height="48" src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/available/modrinth_vector.svg"></a>
<a href="https://www.curseforge.com/minecraft/mc-mods/easy-auto-cycler"><img alt="Get it on CurseForge" height="48" src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/available/curseforge_vector.svg"></a>
<a href="https://github.com/Uncraftbar/Easy-Auto-Cycler/releases/latest"><img alt="Get it on GitHub" height="48" src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/cozy/available/github_vector.svg"></a>

<img alt="NeoForge" height="32" src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3/assets/compact/supported/neoforge_vector.svg">

[![Modrinth downloads](https://img.shields.io/modrinth/dt/easy-auto-cycler?logo=modrinth&label=Modrinth&color=00AF5C)](https://modrinth.com/mod/easy-auto-cycler)
[![CurseForge downloads](https://img.shields.io/curseforge/dt/1242344?logo=curseforge&label=CurseForge&color=F16436)](https://www.curseforge.com/minecraft/mc-mods/easy-auto-cycler)
[![Latest release](https://img.shields.io/github/v/release/Uncraftbar/Easy-Auto-Cycler?label=latest&color=7C5CFF)](https://github.com/Uncraftbar/Easy-Auto-Cycler/releases/latest)
[![MIT license](https://img.shields.io/github/license/Uncraftbar/Easy-Auto-Cycler?color=lightgrey)](LICENSE)

</div>

> [!NOTE]
> **You're on `neoforge-1.21.1`:** Minecraft 1.21.1 · [NeoForge](https://neoforged.net) · Java 21 · works with [Easy Villagers](https://modrinth.com/mod/easy-villagers) or [Trade Cycling](https://modrinth.com/mod/trade-cycling).
> Grab this exact build from [Modrinth](https://modrinth.com/mod/easy-auto-cycler/versions?g=1.21.1&l=neoforge), [CurseForge](https://www.curseforge.com/minecraft/mc-mods/easy-auto-cycler/files/all) or [GitHub Releases](https://github.com/Uncraftbar/Easy-Auto-Cycler/releases/latest).
>
> This build also loads on 1.21, untested. Please just update to 1.21.1, it fixes a pile of vanilla bugs.

Librarians are slot machines. You want Mending, they offer Bane of Arthropods for 38 emeralds, and you click the reroll button until your finger files a complaint.

Easy Auto Cycler clicks it for you. Write a shopping list of trades, press <kbd>Y</kbd> in the trading screen, and it rerolls until something on the list shows up. Then it stops with a note-block *pling*, so you can go do literally anything else in the meantime.

## What you need

| Mod | Install it on |
| :-- | :-- |
| **Easy Auto Cycler** (this mod) | Your game only |
| **[Easy Villagers](https://modrinth.com/mod/easy-villagers)** *or* **[Trade Cycling](https://modrinth.com/mod/trade-cycling)** | Your game **and** the server |

> [!IMPORTANT]
> Easy Auto Cycler doesn't reroll anything on its own. It presses the cycle button that Easy Villagers or Trade Cycling adds, and that button only works when the server runs one of them. On a vanilla, Paper or Spigot server it will sit there doing nothing. In singleplayer, having the base mod in your mods folder is enough.

## How it works

1. Open a villager's trading screen. Two small buttons appear next to the trades: ⚙ and ▶.
2. Hit ⚙ (or <kbd>C</kbd>) and add a filter, like "Mending, any level, 20 emeralds tops".
3. Hit ▶ (or <kbd>Y</kbd>). The mod rerolls the trades again and again.
4. The moment a trade matches, it stops. Buy your book. Feel smug.

```mermaid
flowchart LR
    A([Open the trades]) --> B{Anything on your list?}
    B -- nope --> C[Reroll] --> B
    B -- yes! --> D([Stop. Pling!])
```

<table>
<tr>
<td width="33%"><img src="https://cdn.modrinth.com/data/L1k78Y2G/images/ba542a81c690a5f40c1316bc10c14485acf63c3f.png" alt="The trading screen with the cycler buttons"></td>
<td width="33%"><img src="https://cdn.modrinth.com/data/L1k78Y2G/images/e89da18ba53b6bf7ee50c9d2fd5fef3a6ac3c744.png" alt="The filter list"></td>
<td width="33%"><img src="https://cdn.modrinth.com/data/L1k78Y2G/images/ed619150e3ee6e7d833c6e4dd07a39f7b1f924f8.png" alt="The filter editor"></td>
</tr>
<tr>
<td align="center"><sub>The trading screen</sub></td>
<td align="center"><sub>Your filters</sub></td>
<td align="center"><sub>Editing a filter</sub></td>
</tr>
</table>

## Filters

Each filter can check any mix of these:

| Field | What it checks | Example |
| :-- | :-- | :-- |
| Enchantment | The enchantment you're after, at this level or higher | `minecraft:mending`, level 1 |
| Item | The item on sale, with a minimum stack size | `minecraft:iron_sword` |
| Payment item | What you pay with. Leave it empty for emeralds | `minecraft:book` |
| Max price | The most you'll pay | `20` |

Stack as many filters as you like and decide whether **any** of them or **all** of them have to match. Switch filters off without deleting them. They're saved to `config/easyautocycler-filters.json`, so they survive restarts.

The ID boxes autocomplete as you type. Modded enchantments work too, including Apotheosis-style levels above vanilla.

## Controls

| Key | What it does |
| :-: | :-- |
| <kbd>Y</kbd> | Start or stop cycling |
| <kbd>C</kbd> | Open the filter screen |

Rebind both under **Options → Controls**. Coming from an older version? Your old toggle key (<kbd>R</kbd>) sticks around until you press **Reset** next to it. The default moved to <kbd>Y</kbd> because Minecraft 26.4 took <kbd>R</kbd> for its Repeat Trade key.

Buttons in the way? `config/easyautocycler-client.json` moves them (`TOP_LEFT`, `TOP_RIGHT`) or hides them (`NONE`), with `buttonOffsetX` and `buttonOffsetY` for pixel nudging. The keys keep working either way.

## Versions

Every Minecraft version lives on its own branch:

| Minecraft | Fabric | NeoForge | Forge |
| :-- | :-: | :-: | :-: |
| **26.4** | [`fabric-26.4`](https://github.com/Uncraftbar/Easy-Auto-Cycler/tree/fabric-26.4) | [`neoforge-26.4`](https://github.com/Uncraftbar/Easy-Auto-Cycler/tree/neoforge-26.4) | · |
| **26.3** | [`fabric-26.3`](https://github.com/Uncraftbar/Easy-Auto-Cycler/tree/fabric-26.3) | [`neoforge-26.3`](https://github.com/Uncraftbar/Easy-Auto-Cycler/tree/neoforge-26.3) | · |
| **26.2** | [`fabric-26.2`](https://github.com/Uncraftbar/Easy-Auto-Cycler/tree/fabric-26.2) | [`neoforge-26.2`](https://github.com/Uncraftbar/Easy-Auto-Cycler/tree/neoforge-26.2) | · |
| **26.1.2** | [`fabric-26.1.2`](https://github.com/Uncraftbar/Easy-Auto-Cycler/tree/fabric-26.1.2) | [`neoforge-26.1.2`](https://github.com/Uncraftbar/Easy-Auto-Cycler/tree/neoforge-26.1.2) | · |
| **1.21.11** | [`fabric-1.21.11`](https://github.com/Uncraftbar/Easy-Auto-Cycler/tree/fabric-1.21.11) | [`neoforge-1.21.11`](https://github.com/Uncraftbar/Easy-Auto-Cycler/tree/neoforge-1.21.11) | · |
| **1.21.1** | [`fabric-1.21.1`](https://github.com/Uncraftbar/Easy-Auto-Cycler/tree/fabric-1.21.1) | **`neoforge-1.21.1`** ◀ you are here | · |
| **1.20.1** | [`fabric-1.20.1`](https://github.com/Uncraftbar/Easy-Auto-Cycler/tree/fabric-1.20.1) | · | [`forge-1.20.1`](https://github.com/Uncraftbar/Easy-Auto-Cycler/tree/forge-1.20.1) |

Fabric builds work with Trade Cycling. NeoForge and Forge builds work with Easy Villagers or Trade Cycling. Downloads for all of them are on [Modrinth](https://modrinth.com/mod/easy-auto-cycler/versions), [CurseForge](https://www.curseforge.com/minecraft/mc-mods/easy-auto-cycler/files/all) and [GitHub Releases](https://github.com/Uncraftbar/Easy-Auto-Cycler/releases).

## FAQ

<details>
<summary><b>It does nothing on my server.</b></summary>

The server needs Easy Villagers or Trade Cycling, ideally the same version you have. Easy Auto Cycler only presses their reroll button, so without them there's no button to press. Vanilla, Paper and Spigot servers can't run them.
</details>

<details>
<summary><b>Can it find Expert or Master trades?</b></summary>

No. It only sees what a villager offers right now, and higher-level trades stay hidden until the villager levels up. Mods that reveal locked trades aren't supported yet.
</details>

<details>
<summary><b>Does it work with modded enchantments?</b></summary>

Yes. Anything a villager can sell is fair game, including levels above vanilla.
</details>

<details>
<summary><b>How long does it keep going?</b></summary>

Until a filter matches, you press <kbd>Y</kbd>, or you close the trading screen. There's no cycle cap since 3.1.3, so rare finds like a cheap level-5 book don't get cut off halfway.
</details>

<details>
<summary><b>Can I put it in my modpack?</b></summary>

Please do. It's MIT licensed and already ships in over a hundred packs.
</details>

## Building

```sh
./gradlew build
```

You'll need Java 21. The jar ends up in `build/libs/`.

## Thanks

- [henkelmax](https://github.com/henkelmax) for Easy Villagers and Trade Cycling, which do the actual rerolling. Easy Auto Cycler is an independent project and isn't affiliated with or endorsed by either mod.
- Everyone who opened an issue. Most of the features above started as one.

<div align="center">
<sub>MIT licensed · made by <a href="https://github.com/Uncraftbar">Uncraftbar</a> · <a href="https://github.com/Uncraftbar/Easy-Auto-Cycler/issues">report a bug or ask for a feature</a></sub>
</div>
