<p align="center">
  <img src="docs/logo.png" alt="Endless Paintings" width="600"/>
</p>

<div align="center">

[![Minecraft 1.21.1](https://img.shields.io/badge/Minecraft-1.21.1-52A535?style=flat)](https://www.minecraft.net/) [![Fabric](https://img.shields.io/badge/Loader-Fabric-DBD0B4?style=flat)](https://fabricmc.net/) [![Version](https://img.shields.io/badge/Version-0.1.0-C99A49?style=flat)](#) [![Languages](https://img.shields.io/badge/Languages-EN%20%7C%20UA-326799?style=flat)](#english) [![Author](https://img.shields.io/badge/Author-smokedev1-6B4C8C?style=flat)](https://github.com/smokedevv) [![License](https://img.shields.io/badge/License-MIT-blue?style=flat)](LICENSE)

[English](#english) | [Українська](#українська)

</div>

---

## English

A Fabric mod for Minecraft 1.21.1 that lets players paint custom pixel-art paintings in-game on a 3D Easel, frame them in 3D picture frames, and hang them on walls.

### Features
- **Paint Studio in the Easel:** brush (1–8 px), eraser, fill bucket, eyedropper, line, rectangle, oval, spray, lighten/darken (`Shift`), HSV picker + 16 swatches, flip H/V, rotate 90°, smooth, zoom/pan, and undo/redo (`Ctrl+Z` / `Ctrl+Y`).
- **12 canvas sizes:** `1×1` up to `4×4` (`32×32` – `128×128`), including panoramas (`4×2`) and tall portraits (`2×3`, `2×4`), scaled proportionally on the 3D Easel.
- **Unfinished Paintings:** taking a canvas off the Easel saves your work into an Unfinished Painting item so you can continue later on any Easel.
- **6 craftable 3D frames:** oak, dark oak, iron, gold, copper, and netherite. Right-click a hung painting to apply; breaking drops both the painting and the frame.
- **Easel privacy:** Private (owner only), Trusted (up to 3 players), or Public. Private art is hidden on the 3D Easel from unauthorized players.
- **Tooltip preview:** hovering a painting in your inventory shows a preview of the artwork.
- **Admin Gallery (`/endlesspaintings`):** in-game GUI for operators to browse paintings by author/hash, preview them, ban/unban, delete, or take a copy.

### Installation
Requires **Minecraft 1.21.1**, **Fabric Loader**, **Fabric API**, and **Java 21**.
Place the `.jar` into `mods/` on both client and server.

### Commands (OP)
- `/endlesspaintings` or `/endlesspaintings gui` — open the Admin Gallery GUI
- `/endlesspaintings list [page]` — list paintings in chat
- `/endlesspaintings author <name> [page]` — filter by author
- `/endlesspaintings info|ban|unban <hash>` — inspect or moderate a painting
- `/endlesspaintings reload` — reload `config/endless_paintings-server.json`

### Build
```bash
./gradlew clean build
```

**Author:** [smokedev1](https://github.com/smokedevv) • **License:** [MIT](LICENSE)

---

## Українська

Fabric-мод для Minecraft 1.21.1, який дозволяє малювати власні картини прямо в грі на 3D-мольберті, додавати об'ємні 3D-рамки та вішати їх на стіни.

### Можливості
- **Редактор у мольберті:** пензель (1–8 px), гумка, заливка, піпетка, лінія, прямокутник, овал, аерограф, світліше/темніше (`Shift`), HSV-палітра + 16 кольорів, віддзеркалення, поворот на 90°, згладжування, зум/перетягування та Undo/Redo (`Ctrl+Z` / `Ctrl+Y`).
- **12 розмірів полотен:** від `1×1` до `4×4` (`32×32` – `128×128`), включно з панорамами (`4×2`) і портретами (`2×3`, `2×4`), з реальним масштабом на 3D-мольберті.
- **Незавершена картина:** якщо забрати полотно з мольберта, малюнок зберігається у предметі — можна продовжити пізніше на будь-якому мольберті.
- **6 об'ємних 3D-рамок:** дубова, темна дубова, залізна, золота, мідна та незеритова. ПКМ по картині на стіні — застосувати; при ламанні випадають і картина, і рамка.
- **Приватність мольберта:** Приватний (лише власник), Довірені (до 3 гравців) або Публічний. Сторонні не бачать приватний малюнок на 3D-мольберті.
- **Передогляд в описі:** при наведенні на картину в інвентарі видно її мініатюру.
- **Адмін-галерея (`/endlesspaintings`):** GUI для операторів із передоглядом, пошуком по автору/хешу, баном/розбаном, видаленням і видачею копії.

### Встановлення
Потрібні **Minecraft 1.21.1**, **Fabric Loader**, **Fabric API** та **Java 21**.
Покладіть `.jar` у папку `mods/` на клієнті та сервері.

### Команди (OP)
- `/endlesspaintings` або `/endlesspaintings gui` — відкрити Адмін-галерею
- `/endlesspaintings list [сторінка]` — список картин у чаті
- `/endlesspaintings author <нік> [сторінка]` — фільтр за автором
- `/endlesspaintings info|ban|unban <хеш>` — інформація або бан/розбан картини
- `/endlesspaintings reload` — перезавантажити `config/endless_paintings-server.json`

### Збірка
```bash
./gradlew clean build
```

**Розробник:** [smokedev1](https://github.com/smokedevv) • **Ліцензія:** [MIT](LICENSE)
