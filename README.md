<p align="center">
  <img src="docs/logo.png" alt="Endless Paintings" width="600"/>
</p>

<div align="center">

[![Minecraft 1.21.1](https://img.shields.io/badge/Minecraft-1.21.1-52A535?style=flat)](https://www.minecraft.net/) [![Fabric](https://img.shields.io/badge/Loader-Fabric-DBD0B4?style=flat)](https://fabricmc.net/) [![Version](https://img.shields.io/badge/Version-0.4.1-C99A49?style=flat)](#) [![Languages](https://img.shields.io/badge/Languages-EN%20%7C%20UA-326799?style=flat)](#english) [![Author](https://img.shields.io/badge/Author-smokedev1-6B4C8C?style=flat)](https://github.com/smokedevv) [![License](https://img.shields.io/badge/License-MIT-blue?style=flat)](LICENSE)

[English](#english) | [Українська](#українська)

</div>

---

## English

A Fabric mod for Minecraft 1.21.1 that lets players paint custom pixel-art paintings in-game on a 3D Atelier Easel, frame them in 24 handcrafted 3D picture frames, collect them in Artist's Albums, and build full galleries with Velvet Rope Stanchions, Desk Frames, and Gallery Lamps.

### Features
- **Paint Studio 2.0 (3D Atelier Easel):** brush (1–8 px), eraser, fill bucket, eyedropper, line, rectangle, oval, spray, lighten/darken (`Shift`), 3 layers (`L1–L3`), symmetry modes, HSV + hex color picker, flip H/V, rotate 90°, smooth, zoom/pan, and undo/redo (`Ctrl+Z` / `Ctrl+Y`).
- **Artist's Palette:** save, load, and carry custom color palettes as an item (dynamically displays stored colors, and lets you sample palettes straight from hung paintings).
- **Flexible Canvas Sizes:** `1×1` up to `4×4` blocks (`32×32` – `128×128`), including panoramas, tall portraits, and custom pixel dimensions, rendered proportionally on the 3D Easel.
- **Unfinished Paintings & Copy Table:** taking a canvas off the Easel saves WIP artwork (with paid-pixel credit) into an Unfinished Painting; the 3D Copy Table duplicates originals onto Blank Canvases using Paint Bucket charges.
- **24 Craftable 3D Frames:**
  - *10 Wood Variants:* oak, spruce, birch, jungle, acacia, dark oak, mangrove, cherry, bamboo, warped.
  - *Classic & Precious:* gold, copper, iron, amethyst, ivory, netherite.
  - *Dimensional & Holiday:* crimson, soul fire (animated), end chorus, end crystal, prismarine, sculk, frost ice, and festive garland (4-frame animated).
  - Right-click a hung painting to apply; shears remove the frame; normal breaking drops both painting and frame (`Shift`-break keeps the frame attached).
- **Artist's Album:** openable, signable, and sealable book holding up to 16 paintings with bundle-style insertion.
- **Velvet Rope Stanchions:** brass posts with player-pulled 3D catenary ropes (up to 5 blocks, diagonal & sloped), 16 dye colors, shears-only cutting with split physics, and Adventure Mode lock.
- **Desk Frame & Gallery Lamp:** display small paintings on tables/desks and illuminate wall paintings.
- **Easel Privacy & Server Safety:** Private / Trusted (up to 3 players) / Public modes hide private art and drafts from unauthorized viewers; includes per-player storage quotas, draft retention pruning, and persistent bans.
- **Admin Gallery (`/endlesspaintings`):** in-game GUI for operators to browse paintings by author/hash, preview, ban/unban, delete, or take a copy.

### Installation
Requires **Minecraft 1.21.1**, **Fabric Loader**, **Fabric API**, and **Java 21**.
Place the `.jar` into `mods/` on both client and server.

### Commands (OP)
- `/endlesspaintings` or `/endlesspaintings gui` — open the Admin Gallery GUI
- `/endlesspaintings list [page]` — list paintings in chat
- `/endlesspaintings author <name> [page]` — filter by author
- `/endlesspaintings info|ban|unban <hash>` — inspect or moderate a painting
- `/endlesspaintings prune-drafts <days>` — delete unused draft files older than `<days>`
- `/endlesspaintings reload` — reload `config/endless_paintings-server.json`

### Build
```bash
./gradlew clean build
```

**Author:** [smokedev1](https://github.com/smokedevv) • **License:** [MIT](LICENSE)

---

## Українська

Fabric-мод для Minecraft 1.21.1, який дозволяє малювати власні картини на 3D-мольберті, оформлювати їх у 24 об'ємні 3D-рамки, збирати в Альбоми художника та облаштовувати повноцінні галереї з оксамитовими стовпчиками, настільними рамками й галерейними лампами.

### Можливості
- **Студія малювання 2.0 (3D-мольберт):** пензель (1–8 px), гумка, заливка, піпетка, лінія, прямокутник, овал, аерограф, світліше/темніше (`Shift`), 3 шари (`L1–L3`), симетрія, HSV та hex-палітра, віддзеркалення, поворот на 90°, згладжування, зум/перетягування та Undo/Redo (`Ctrl+Z` / `Ctrl+Y`).
- **Палітра художника:** зберігайте та переносьте власні набори кольорів у предметі (динамічно показує наповнені фарби й дозволяє копіювати палітру з картини на стіні).
- **Гнучкі розміри полотен:** від `1×1` до `4×4` блоків (`32×32` – `128×128`), включно з панорамами, портретами та довільними пропорціями, які точно відображаються на 3D-мольберті.
- **Незавершені картини та Копіювальний стіл:** незакінчений малюнок зберігається у предметі разом із оплаченими пікселями, а 3D Копіювальний стіл дозволяє дублювати оригінали на чисті полотна за фарбу з відра.
- **24 об'ємні 3D-рамки:**
  - *10 порід дерева:* дуб, смерека, береза, тропічне дерево, акація, темний дуб, мангрове дерево, сакура, бамбук, химерне дерево.
  - *Класичні й коштовні:* золото, мідь, залізо, аметист, слонова кістка, незерит.
  - *Вимірні та святкові:* багряна, вогню душ (анімована), енд-хорус, енд-кристал, призмарин, скалк, морозна крига та святкова гірлянда (4-кадрова анімація).
  - ПКМ по картині на стіні — встановити; ножиці — зняти рамку; звичайне ламання скидає картину й рамку окремо (`Shift`-ламання залишає рамку на картині).
- **Альбом художника:** книжка на 16 картин із перегортанням сторінок, підписом, запечатуванням і вкладанням картин прямо в інвентарі.
- **Оксамитові стовпчики з канатом:** латунні стійки з 3D-канатом, який гравець натягує між стовпчиками (до 5 блоків, по діагоналі та під нахилом), 16 кольорів барвників, перерізання ножицями з фізикою розриву та захист у Adventure Mode.
- **Настільна рамка та Галерейна лампа:** ставте невеликі картини на столи та підсвічуйте полотна на стінах.
- **Приватність і захист сервера:** режими Приватний / Довірені (до 3 гравців) / Публічний приховують приватні роботи й чернетки від сторонніх; є квоти сховища на гравця, очищення старих чернеток і постійні бани зображень.
- **Адмін-галерея (`/endlesspaintings`):** GUI для операторів із передоглядом, пошуком по автору/хешу, баном/розбаном, видаленням і видачею копії.

### Встановлення
Потрібні **Minecraft 1.21.1**, **Fabric Loader**, **Fabric API** та **Java 21**.
Покладіть `.jar` у папку `mods/` на клієнті та сервері.

### Команди (OP)
- `/endlesspaintings` або `/endlesspaintings gui` — відкрити Адмін-галерею
- `/endlesspaintings list [сторінка]` — список картин у чаті
- `/endlesspaintings author <нік> [сторінка]` — фільтр за автором
- `/endlesspaintings info|ban|unban <хеш>` — інформація або бан/розбан картини
- `/endlesspaintings prune-drafts <дні>` — видалити старі невикористані чернетки
- `/endlesspaintings reload` — перезавантажити `config/endless_paintings-server.json`

### Збірка
```bash
./gradlew clean build
```

**Розробник:** [smokedev1](https://github.com/smokedevv) • **Ліцензія:** [MIT](LICENSE)
