# Endless Paintings — PROGRESS_REPORT.md

> Живий звіт прогресу проєкту. Оновлюється після кожних воріт.

## Поточний стан
- **Активна фаза:** Фаза 1 завершена (**Ворота 1 ПРОЙДЕНО**); готовий до переходу у **Фазу 2 (Ядро)**.
- **Маркери `// UNVERIFIED` у коді:** 0.
- **Зовнішні залежності (крім Fabric API):** 0 (Mod Menu не додається).
- **Кількість Mixin-ів:** 0.

---

## Матриця фаз і воріт

| Фаза | Назва | Статус | Коміт | Примітки |
|---|---|---|---|---|
| **Фаза 0** | Проєктування (`DESIGN.md`, `THREAT_MODEL.md`, чек-лист) | ✅ Пройдено | `3a5b92b` | Метадані (`endless_paintings`, `ua.smokedev1`, `smokedev1`, `MIT`) та всі 3 умови + вимоги до іконок внесено |
| **Фаза 1** | Каркас (Loom, Java 21, MC 1.21.1, Mojang+Parchment) | ✅ Пройдено | *(коміт Gate 1)* | `build` OK, `runServer` OK, `runClient` OK; `endless_paintings 0.1.0` у списку |
| **Фаза 2** | Ядро (реєстри, блок, BE, меню, сутність, команди, конфіг) | ⬜ Наступна | — | — |
| **Фаза 3** | Конвеєр зображень + атакуючі JUnit-тести | ⬜ Не розпочато | — | — |
| **Фаза 4** | Мережа, чанки, токени, rate-limit, тести пакетів | ⬜ Не розпочато | — | — |
| **Фаза 5** | Клієнт (GUI, піксель-арт, рендер, кеш, скриншоти) | ⬜ Не розпочато | — | — |
| **Фаза 6** | Верифікація (QA, soak-тест 30+ хв, інтерактивний тест) | ⬜ Не розпочато | — | — |
| **Фаза 7** | Реліз (аудит, README, CHANGELOG, фінальний jar) | ⬜ Не розпочато | — | — |

---

## Журнал чекпоінтів

### Чекпоінт 0 (2026-12-04) — Фаза 0: Проєктування
- **Створені файли:**
  - `DESIGN.md` — повна специфікація механік, кодеків (`DataComponentType`, `StreamCodec`, NBT), протоколу пакетів, конфігів, клієнтської архітектури, UI арт-напрямку та ASCII-вайрфреймів усіх станів.
  - `THREAT_MODEL.md` — модель загроз, архітектура безпечного HTTPS-завантаження з пінінгом IP (без зовнішніх бібліотек), матриця «Загроза : Захист : Тест» (T-01..T-17), коди помилок.
  - `MECHANICS_CHECKLIST.md` — повний чек-лист верифікації для Фази 6.
  - `PROGRESS_REPORT.md` — цей журнал.
- **Перевірено фактами (джерела 1.21.1):**
  - Підтверджено реальні ванільні ліміти custom payload у MC 1.21.1: `ServerboundCustomPayloadPacket` (C2S) = `32 767` байтів, `ClientboundCustomPayloadPacket` (S2C) = `1 048 576` байтів → обрано розмір чанка `24 KiB` (24 576 B) і ліміт мініатюри `64 KiB`.
  - Підтверджено API 1.21.1 (Mojang mappings + Fabric API): `DataComponentType.builder().persistent(...).networkSynchronized(...)`, `StreamCodec`, `PayloadTypeRegistry.playC2S()/playS2C()`, `ServerPlayNetworking`, `ClientPlayNetworking`.
- **Відкриті питання до людини (Ворота 0):**
  1. `mod_id` (`endless_paintings`?), Java `group` / пакет, ім'я автора, ліцензія (`MIT`?).
  2. Підтвердження списку 8 розмірів (`1x1, 2x1, 1x2, 2x2, 3x2, 4x3, 3x3, 4x4`) та 3 рецептів (Пуста картина, Мольберт, Стирання).
  3. Чи потрібна опціональна підтримка Mod Menu (тільки `compileOnly`/інтеграція екрана клієнтського конфігу), чи залишаємо строго тільки Fabric API без жодних додаткових бібліотек.

### Чекпоінт 1 (2026-12-04) — Фаза 1: Каркас (ВОРОТА 1 ПРОЙДЕНО)
- **Версії (перевірені напряму з `meta.fabricmc.net` та `maven.fabricmc.net`):**
  - Minecraft `1.21.1`, Parchment `2024.11.17`, Fabric Loader `0.20.1`, Fabric API `0.116.19+1.21.1`, Fabric Loom `1.10.5`, Gradle `8.14.2`, Java `21` (`temurin-21.0.12`).
- **Створені файли:** `settings.gradle`, `gradle.properties`, `build.gradle`, `gradlew`, `gradlew.bat`, `gradle/wrapper/*`, `LICENSE`, `fabric.mod.json`, `EndlessPaintingsMod.java`, `ServerConfig.java`, `EndlessPaintingsClient.java`, `ClientConfig.java`, `tools/make_assets.py`, `assets/endless_paintings/icon.png` (128×128).
- **Верифікація:**
  - `.\gradlew.bat build --no-daemon` → `BUILD SUCCESSFUL` (exit 0).
  - `runServer` → `- endless_paintings 0.1.0`, `Endless Paintings initialized (...)`, `Done (1.280s)!`, чистий `stop` (exit 0).
  - `runClient` → `- endless_paintings 0.1.0`, `Endless Paintings initialized (...)`, `Endless Paintings client initialized (...)`, `Reloading ResourceManager: ..., endless_paintings, ...`, `Created: 1024x512x4 minecraft:textures/atlas/blocks.png-atlas` (без помилок).
