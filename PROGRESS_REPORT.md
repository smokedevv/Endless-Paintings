# Endless Paintings — PROGRESS_REPORT.md

> Живий звіт прогресу проєкту. Оновлюється після кожних воріт.

## Поточний стан
- **Активна фаза:** Фаза 5 — Клієнт + перехід на 2-блочний 3D-мольберт із виправленою задньою опорою (**Ворота 4 закомічено**).
- **Маркери `// UNVERIFIED` у коді:** 0.
- **Зовнішні залежності (крім Fabric API):** 0 (JUnit 5 лише в `testImplementation`).
- **Кількість Mixin-ів / Access Widener-ів:** 0 / 0.

---

## Матриця фаз і воріт

| Фаза | Назва | Статус | Коміт | Примітки |
|---|---|---|---|---|
| **Фаза 0** | Проєктування (`DESIGN.md`, `THREAT_MODEL.md`, чек-лист) | ✅ Пройдено | `3a5b92b` | Метадані, 8 розмірів, 3 рецепти, flow control, негативний кеш, T-18, іконки |
| **Фаза 1** | Каркас (Loom `1.17.21`, Gradle `9.8.2`, Java 21, MC `1.21.1`) | ✅ Пройдено | `c28c63f` | Найновіша стабільна JDK-21 пара (`Loom 1.17.21` + `Gradle 9.8.2`) |
| **Фаза 2** | Ядро (реєстри, блок, BE, меню, сутність, команди, конфіг, прототип пінінгу IP) | ✅ Пройдено | `03bafb1` | 13/13 тестів, `runServer` (save/reload + T-18), `runClient` 0 помилок |
| **Фаза 3** | Конвеєр зображень + атакуючі JUnit-тести + арт v2 | ✅ Пройдено | `54fe012` | 35/35 JUnit тестів, живий HTTPS smoke, дроп вмісту й блок воронок на `runServer` |
| **Фаза 4** | Мережа, чанки, flow control, токени, rate-limit, тести пакетів | ✅ Пройдено | `a33f8f6` | 44/44 JUnit тестів, `runServer` OK (exit 0) |
| **Фаза 5** | Клієнт (GUI, піксель-арт, рендер, кеш, 2-блочний мольберт, скриншоти) | 🟡 Очікує Воріт 5 | *(перевірка в грі)* | 48/48 JUnit тестів, `runServer` OK, `runClient` запущено |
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

### Чекпоінт 2 (2026-12-04) — Умови Воріт 1 + Фаза 2: Ядро (ВОРОТА 2 ПРОЙДЕНО)
- **Оновлення стеку під JDK 21:** перевірено `.module` метадані на `maven.fabricmc.net` — `Loom 1.18+` вимагає JVM 25, найновіша стабільна JDK-21 пара: **Fabric Loom `1.17.21` + Gradle `9.8.2`**. Підтверджено `build`, `runServer` і `runClient`.
- **Прототип пінінгу IP (`PinnedHttpsClient` + `IpAddressValidator` + `LocalTestHttpsServer`):** доведено 6 JUnit 5 тестами (`SSLSocket` поверх raw `Socket(pinnedIp, port)` + `SSLParameters.setEndpointIdentificationAlgorithm("HTTPS")` + `SNIHostName`; редирект з повторним DNS/IP/SNI; блок редиректу в приватну мережу; DNS rebinding; неправильний hostname).
- **Перевірка `javap` по MC 1.21.1 / Fabric API:** `HangingEntity` / `BlockAttachedEntity` мають усі потрібні члени `protected`/`public` (0 Access Widener, 0 Mixin); `ExtendedScreenHandlerType<EaselMenu, BlockPos>` з `BlockPos.STREAM_CODEC`.
- **Реалізовано ядро (2a + 2b):** `PaintingSize`, `FitMode`, `PaintingData`, `ModDataComponents`, `ModBlocks`, `ModItems`, `ModBlockEntities`, `ModEntities`, `ModMenus`, `ModCreativeTabs`, `EaselBlock` (1×1×1, waterlogged, `PushReaction.DESTROY`, drop вмісту у `onRemove`), `EaselBlockEntity` (`WorldlyContainer` блокує воронки, атомарний `applyPaintingResult`), `EaselMenu`, `BlankCanvasItem`, `CustomPaintingItem`, `CustomPaintingEntity` + `PaintingNbtSanitizer` (T-18), `WorldImageStorage`, `EndlessPaintingsCommand`, lang (`en_us`/`uk_ua`), моделі, blockstate, loot table, 3 рецепти, advancements, текстури через `tools/make_assets.py`.
- **Верифікація:** `gradlew build` (13/13 JUnit 5 тестів OK), `runServer` (2 сесії поспіль: збереження/перезавантаження `EaselBlockEntity` і 2× `CustomPaintingEntity`, живий T-18 WARN без краша, `/endlesspaintings list|reload`, ламання блоку, `/give`, 0 помилок парсингу даних і 0 `NoClassDefFoundError`), `runClient` (`errors=0`).

### Чекпоінт 3 (2026-12-04) — Умови Воріт 2 + Фаза 3: Конвеєр зображень (ВОРОТА 3 ПРОЙДЕНО)
- **Арт v2 (`tools/make_assets.py`):** перероблено `custom_painting.png` (пейзаж у рамці), `easel_wood.png` (вертикальні волокна дуба у 3 тонах), `easel_shelf.png` (органічні асиметричні мазки), `icon.png` (симетричніші товщі ноги, без зайвих пікселів); оновлено артефакт `icon_review.md`.
- **Реалізовано конвеєр:**
  - `PinnedHttpsClient` (доменний allowlist/blocklist на кожному кроці, CRLF-захист, ліміти заголовків 64 / 4096 B / 32 KiB, chunked-бомба ≤ 4096 чанків, відхилення `Content-Encoding` крім `identity`, multi-DNS блок, `Connection: close` і зупинка після 1-ї відповіді).
  - `ImageValidatorAndEncoder` (magic bytes PNG/JPEG/GIF, відмова WebP, pre-decode `ImageReader` розмір/бомба, чистий Java EXIF Orientation парсер + поворот до зняття метаданих, композитинг прозорості на `#E8DFCE`, 1-й кадр анімованого GIF, watchdog-декодування, 16-біт/палітровий PNG, ресайз, чистий PNG + мініатюра ≤ 128px + SHA-256).
  - `ImagePipelineService` (bounded executor, bounded queue → `error.server_busy`, per-player cooldown).
- **Верифікація:**
  - `.\gradlew.bat test --no-daemon --rerun-tasks`: **35/35 JUnit 5 тестів PASSED (0 failures)**, включно з живим smoke-тестом на 2 публічних HTTPS-хостах (`www.google.com` 272×92, `github.githubassets.com` 32×32).
  - `runServer`: підтверджено дроп мольберта разом із `blank_canvas`×3 і `custom_painting`×1; підтверджено повне блокування воронок зверху (вкладання: 5→5) і знизу (витягування: 0) протягом ~50 тіків.
