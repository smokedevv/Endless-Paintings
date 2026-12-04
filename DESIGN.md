# Endless Paintings — DESIGN.md

> **Статус:** Затверджено (**ВОРОТА 0 ПРОЙДЕНО** з внесеними умовами).  
> **Цільова платформа:** Minecraft 1.21.1, Fabric Loader, Java 21, мапінги Mojang + Parchment.  
> **Принципи:** 1) Стабільність dedicated server за будь-яких вхідних даних; 2) Відсутність багів; 3) Ремісничий ванільний GUI та піксель-арт без «ШІ-вигляду».  
> **Залежності:** **ТІЛЬКИ Fabric API**. Mod Menu та інші бібліотеки не додаються.

---

## 1. Затверджені параметри проєкту (ВОРОТА 0)

### 1.1. Ідентифікація проєкту
| Параметр | Затверджене значення |
|---|---|
| `mod_id` | `endless_paintings` |
| `maven_group` / базовий пакет | `ua.smokedev1` (`ua.smokedev1.endlesspaintings`) |
| Назва моду | `Endless Paintings` |
| Автор | `smokedev1` |
| Ліцензія | `MIT` |
| Іконка моду | `assets/endless_paintings/icon.png` (128×128 піксель-арт, без тексту, вказана в `fabric.mod.json`) |

### 1.2. Список розмірів картин (ЗАТВЕРДЖЕНО — 8 розмірів)
Пропонований фінальний набір (8 розмірів):

| Розмір | Співвідношення | Обґрунтування |
|---|---|---|
| `1x1` | 1:1 | Портрети, іконки, компактний декор |
| `2x1` | 2:1 | Панорами, банери над дверима |
| `1x2` | 1:2 | Вертикальні постери, прапори, портрети в повний зріст |
| `2x2` | 1:1 | Середній квадрат — класичний настінний формат |
| `3x2` | 3:2 | Класична фотографія / більшість артів і пейзажів |
| `4x3` | 4:3 | Класичні полотна, ілюстрації, ретро-екрани |
| `3x3` | 1:1 | Великий квадратний акцент для залів |
| `4x4` | 1:1 | Монументальне полотно (як максимальна ванільна картина 4×4) |

*Чому не більше 4×4?* У ванільному Minecraft найбільші картини мають розмір 4×4 блоки; більші сутності гірше працюють із чанк-трекінгом, освітленням і колізією `HangingEntity`. 8 розмірів покривають усі популярні пропорції (1:1, 2:1, 1:2, 3:2, 4:3) і вміщуються в компактний селектор 2×4 або горизонтальний ряд без скролу.

### 1.3. Рецепти крафту
1. **Пуста картина (`blank_canvas`)** — формований рецепт 3×3:
   ```text
   [ Папір ] [ Палиця     ] [ Папір ]
   [ Палиця] [ Біла вовна ] [ Палиця]
   [ Папір ] [ Палиця     ] [ Папір ]
   ```
   *(4 палиці по сторонах + 4 папери по кутах + 1 біла вовна в центрі → 1 Пуста картина).*
2. **Мольберт (`easel`)** — формований рецепт 3×3 (форма триноги):
   ```text
   [       ] [ Палиця     ] [       ]
   [ Дошки ] [ Будь-який барвник ] [ Дошки ]  (через тег #minecraft:planks та #c:dyes або окремі барвники; перевіримо тег 1.21.1 у Фазі 2)
   [ Палиця] [ Палиця     ] [ Палиця]
   ```
   *(4 палиці + 2 дошки `#minecraft:planks` + 1 барвник → 1 Мольберт).*
3. **Стирання картини** — безформний рецепт (`crafting_shapeless`):
   - `1 Заповнена картина` → `1 Пуста картина` (усі компоненти зображення/автора/назви скидаються).
4. **Розблокування рецептів:** стандартні advancements у `data/endless_paintings/advancement/recipes/` (отримання палиці/паперу/білої вовни для `blank_canvas`; отримання дощок/палиць для `easel`).

### 1.4. Зовнішні бібліотеки (ЗАТВЕРДЖЕНО)
**ТІЛЬКИ Fabric API.** Mod Menu та інші бібліотеки не підключаються (іконка моду показується в списку модів стандартно через поле `"icon"` у `fabric.mod.json`).  
*Увесь мережевий клієнт (HTTPS з пінінгом IP), декодування/перекодування зображень (`javax.imageio` + `BufferedImage` у headless-режимі), SHA-256 (`java.security.MessageDigest`), JSON-конфіг (`com.google.gson`, уже є в Minecraft) та тести (JUnit 5 — тільки `testImplementation`) реалізуються без додаткових runtime-залежностей.*

---

## 2. Механіки моду

### 2.1. Предмети та блоки
1. **Пуста картина (`endless_paintings:blank_canvas`)**
   - Макс. стек: `16`.
   - Заготовка для мольберта. Не ставиться на стіну доки не перетворена на заповнену картину.
2. **Заповнена картина (`endless_paintings:custom_painting`)**
   - Макс. стек: `1` (щоб уникнути випадкового змішування різних полотен і чітко показати унікальність).
   - Зберігає `DataComponentType<PaintingData>` (`endless_paintings:painting_data`): `hash`, `width`, `height`, `fitMode`, `title`, `authorUuid`, `authorName`.
   - Підказка предмета (tooltip):
     - Назва картини (якщо задана; інакше «Без назви» / «Untitled» приглушеним кольором).
     - Автор (`Автор: <ім'я>`).
     - Розмір і режим (`3×2 • Вписати`).
   - Не дублюється випадково; єдиний легальний шлях створення — через Мольберт (або `/give` для операторів).
   - При ПКМ по вертикальній грані блока створює сутність `CustomPaintingEntity` (аналогічно `HangingEntityItem` для ванільної картини).
3. **Мольберт (`endless_paintings:easel`)**
   - **Форма:** **двоблочний (`1×2×1`)** стоячий мольберт (`DoubleBlockHalf`: `LOWER` + `UPPER`, `FACING` по 4 сторонах світу) з підтримкою **waterlogging** (`SimpleWaterloggedBlock`, `WATERLOGGED`).
   - **Розміщення / обертання:** ставиться обличчям до гравця (`getOpposite()` від `ctx.getHorizontalDirection()`) із перевіркою вільного блока зверху; `EaselBlockEntity` належить нижній половині (`LOWER`), але ПКМ по будь-якій половині відкриває меню. Підтримує `rotate`/`mirror`.
   - **3D-модель і колізія (`VoxelShape`):** неповний блок (`noOcclusion`), реалістична тринога (~1.9 блока заввишки): 2 передні стійки, полиця з фарбами на рівні пояса, задня опора під кутом `-22.5°` (схилена всередину до верхньої перекладини), верхній затискач.
   - **Взаємодія з поршнями:** `PushReaction.DESTROY` (поршень ламає мольберт із коректним дропом блоку і вмісту).
   - **Автоматизація заборонена:** `EaselBlockEntity` реалізує `WorldlyContainer` із порожніми масивами слотів (`getSlotsForFace` → `new int[0]`), тому воронки, роздавачі й викидачі не можуть вкладати чи забирати предмети.
   - **Меню (`EaselMenu`):** відкривається через `ExtendedScreenHandlerFactory<BlockPos>` + `ExtendedScreenHandlerType<EaselMenu, BlockPos>` з `BlockPos.STREAM_CODEC` (підтверджено по `javap` `fabric-screen-handler-api-v1`).
   - **Ламання і дроп:** loot table видає рівно `1` мольберт лише з `half=lower`; при ламанні будь-якої половини обидві половини руйнуються чисто, а `onRemove` нижньої половини дропає вміст слотів через `Containers.dropContents`, **навіть якщо в цей момент відкрито меню**.
   - **Антидюп-інваріант:** одне полотно = максимум одна картина, нульові втрати. Всі мутації слотів відбуваються виключно на головному потоці сервера під перевіркою `stillValid`, слот 0 містить `blank_canvas` (`count >= 1`), слот 1 порожній; токен одноразовий і знімається синхронно з видачею предмета. При `/clone` або creative middle-click (без Ctrl) копіюється чистий блок без витоку токенів.

### 2.2. Потік роботи з Мольбертом
1. Гравець кладе **Пусту картину** у вхідний слот (слот 0).
2. Вводить або вставляє (`Ctrl+V`) HTTPS-посилання в поле URL.
3. Натискає **«Перевірити»** або `Enter` у полі URL:
   - Клієнт перевіряє базовий синтаксис локально (непорожній рядок, починається з `https://`, довжина ≤ 2048) для миттєвого фідбеку, але **сервер виконує повну перевірку незалежно**.
   - Клієнт шле `C2S RequestPreview(containerId, seq, url)`.
   - У рамці передогляду з'являється стримана індикація перевірки.
   - Сервер завантажує, перевіряє, перекодовує зображення у фоновому bounded-пулі (див. `THREAT_MODEL.md`), генерує мініатюру ≤ 128×128 PNG, зберігає результат у тимчасовому кеші токенів (`PreviewToken`, TTL 120 с, прив'язка до `playerUuid` + `blockPos` + `containerId`), шле `S2C PreviewResult(seq, status, errorKey, token, origW, origH, thumbnailPngBytes)`.
   - Клієнт показує передогляд у дерев'яній рамці (з урахуванням обраного розміру та режиму вписування — прев'ю миттєво оновлює кадрування локально з отриманої мініатюри без повторного запиту на сервер!).
4. Гравець обирає:
   - **Розмір** (`1x1` .. `4x4`),
   - **Режим вписування**:
     - `CONTAIN` — **Вписати з полями** (зберігає пропорції, поля заповнюються теплим кольором полотна `#E8DFCE`),
     - `COVER` — **Обрізати по центру** (заповнює всю площу без викривлення),
     - `STRETCH` — **Розтягнути** (заповнює всю площу з масштабуванням по осях).
   - **Назву** (необов'язково, до 64 символів).
5. Гравець натискає **«Створити»**:
   - Клієнт шле `C2S ApplyPainting(containerId, token, sizeId, fitMode, title)`.
   - Сервер валідує: меню відкрите, гравець у межах досяжності, у вхідному слоті є `blank_canvas`, вихідний слот порожній, права доступу за конфігом, `token` існує, не прострочений, належить цьому гравцю і цьому мольберту.
   - Сервер бере **вже перевірене й перекодоване** зображення з токена (жодного повторного HTTP-запиту — нульовий TOCTOU!), атомарно зберігає у `<world>/endless_paintings/<sha256>.png` (якщо ще немає — дедуплікація), інвалідує токен, забирає 1 `blank_canvas` зі слота 0 і кладе 1 `custom_painting` із `PaintingData` у слот 1.
   - *Примітка:* обрізання/вписування (`fitMode`) виконується при рендері (через UV/рамку полотна) на основі оригінального перекодованого зображення — це дозволяє дедуплікувати однакове зображення незалежно від обраного розміру/режиму і зберігати один файл на диску.
   - **Прозорість (PNG/GIF):** усі прозорі пікселі при серверному перекодуванні композитяться поверх теплого кольору небіленого полотна `#E8DFCE` (`RGB(232, 223, 206)`), а вихідний файл кодується в непрозорий PNG (`TYPE_INT_RGB`). Це гарантує 100% візуальний збіг між передоглядом у мольберті та картиною на стіні.
   - **EXIF-орієнтація (JPEG):** до зняття метаданих парситься тег EXIF `Orientation` (1..8) з сегмента `APP1` і застосовується поворот/віддзеркалення, щоб фото з телефонів не були перевернуті.
   - **Анімований GIF:** декодується виключно перший кадр (індекс `0`).
   - **Розрахунок ліміту пікселів і пам'яті:** за замовчуванням `maxInputPixels = 16 777 216` (16 МП) → 1 декодований `BufferedImage` (`TYPE_INT_ARGB`) займає до `16M × 4 Б = 64 MiB`. При `maxConcurrentDownloads = 4` пікове споживання на декодування становить `4 × 64 MiB = 256 MiB` (після ресайзу до `maxOutputSide = 1024` вихідне зображення ≤ `4 MiB` у RAM), що безпечно нижче типової купи сервера. Додатково декодування виконується під watchdog-таймаутом в окремому потоці.

### 2.3. Сутність картини (`CustomPaintingEntity`)
- Наслідує ванільний `HangingEntity` (`net.minecraft.world.entity.decoration.HangingEntity`).
- Зберігає `PaintingData` у `SynchedEntityData` (для клієнтів у зоні трекінгу) та в NBT сутності (`addAdditionalSaveData` / `readAdditionalSaveData`).
- Перевірка місця (`survives()`): стандартна логіка `HangingEntity` — суцільна опора позаду всієї площі `width × height` блоків, відсутність колізій з іншими `HangingEntity` або суцільними блоками.
- Пошкодження / знищення (`dropItem(Entity)`): при руйнуванні гравцем (не в креативі) або втраті опори випадає предмет `custom_painting` із повністю збереженим `PaintingData`.
- `getPickResult()`: повертає `ItemStack` `custom_painting` із тим самим `PaintingData` (працює середня кнопка миші).
- Звуки: ванільні `SoundEvents.PAINTING_PLACE` та `SoundEvents.PAINTING_BREAK`.

### 2.4. Серверне сховище та дедуплікація
- Директорія: `<world>/endless_paintings/`.
- Файли зображень: `<sha256_lowercase_64hex>.png`.
- Метадані/бани: `<world>/endless_paintings/banned.json` (список заблокованих SHA-256 хешів + причина/хто/коли) та опціональний індекс `index.json` (автор першого завантаження, дата, розміри, розмір файлу в байтах — для швидкої роботи `/endlesspaintings list` та `info` без сканування всіх PNG-заголовків).
- Автоочищення **не робимо** (предмети в інвентарях/скринях/шалкерах неможливо надійно просканувати).
- Атомарний запис: запис у `<world>/endless_paintings/.tmp/<uuid>.tmp` → `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)` (з fallback на `REPLACE_EXISTING` на Windows, якщо FS не підтримує `ATOMIC_MOVE` у конкретній конфігурації).

### 2.5. Команди адміністратора (`/endlesspaintings`)
Рівень прав визначається в серверному конфігу (`adminPermissionLevel`, за замовчуванням `2` — оператор):
- `/endlesspaintings list [page]` — кількість збережених зображень, сумарний обсяг на диску / квота, кількість заблокованих, посторінковий список останніх хешів (скорочений префікс + клікабельне копіювання повного хешу).
- `/endlesspaintings info <hash>` — повний хеш (підтримка префікса ≥ 8 символів, якщо однозначний), розмір файлу, роздільність, статус (активний / заблокований), ким і коли вперше додано.
- `/endlesspaintings ban <hash> [reason]` — додає хеш у `banned.json`, розсилає клієнтам `S2C ImageStatusUpdate(hash, BANNED)` (клієнти негайно замінюють текстуру заглушкою «Заборонено» й очищають кеш цього хешу).
- `/endlesspaintings unban <hash>` — знімає бан, розсилає `S2C ImageStatusUpdate(hash, AVAILABLE)`.
- `/endlesspaintings reload` — перечитує та валідує `config/endless_paintings-server.json` (якщо файл невалідний — залишає попередні налаштування і виводить зрозумілу помилку адміну та в лог).

### 2.6. Конфіги (JSON, власний парсер на базі Gson + сувора валідація)
#### Серверний конфіг (`config/endless_paintings-server.json`)
| Ключ | Тип | Дефолт | Діапазон / Валідація | Призначення |
|---|---|---|---|---|
| `allowlistEnabled` | boolean | `false` | `true/false` | Якщо `true`, дозволені тільки домени з `allowedDomains` |
| `allowedDomains` | string[] | `[]` | Валідні доменні імена / суфікси (`*.example.com`) | Білий список доменів |
| `blockedDomains` | string[] | `[]` | Валідні доменні імена / суфікси | Додатковий чорний список доменів (локальні/приватні IP зашиті жорстко й не вимикаються!) |
| `maxDownloadBytes` | int | `5242880` (5 MiB) | `65536` .. `26214400` (25 MiB) | Жорсткий ліміт читання HTTP-потоку |
| `maxInputWidth` | int | `4096` | `128` .. `8192` | Макс. ширина вхідного зображення |
| `maxInputHeight` | int | `4096` | `128` .. `8192` | Макс. висота вхідного зображення |
| `maxInputPixels` | long | `16777216` (16 MP) | `16384` .. `33554432` | Захист від decompression bomb |
| `maxOutputSide` | int | `1024` | `128` .. `2048` | Макс. сторона перекодованого PNG на сервері |
| `diskQuotaBytes` | long | `536870912` (512 MiB) | `10485760` .. `10737418240` | Квота папки `<world>/endless_paintings` |
| `playerCooldownSeconds` | int | `5` | `0` .. `3600` | Кулдаун між запитами `RequestPreview` на гравця |
| `createPermission` | enum | `"ALL"` | `"ALL"`, `"OPERATORS"`, `"CREATIVE_ONLY"` | Хто може створювати картини |
| `adminPermissionLevel` | int | `2` | `1` .. `4` | Рівень OP для `/endlesspaintings` |
| `connectTimeoutMs` | int | `5000` | `1000` .. `30000` | Таймаут з'єднання |
| `readTimeoutMs` | int | `10000` | `1000` .. `30000` | Таймаут читання |
| `totalTimeoutMs` | int | `15000` | `2000` .. `60000` | Загальний таймаут завантаження + декодування |
| `maxConcurrentDownloads` | int | `4` | `1` .. `16` | Макс. одночасних потоків завантаження |
| `maxQueuedDownloads` | int | `16` | `1` .. `64` | Ліміт черги; при переповненні → «Сервер зайнятий» |

*Валідація:* кожне значення за межами діапазону затискається (`clamp`) або відкочується до дефолту з чітким `WARN` у лозі із зазначенням ключа та причини. Невалідний JSON при старті не крашить сервер: логується помилка, створюється резервна копія `.broken`, застосовуються безпечні дефолти.

#### Клієнтський конфіг (`config/endless_paintings-client.json`)
| Ключ | Тип | Дефолт | Діапазон | Призначення |
|---|---|---|---|---|
| `downloadOnlinePaintings` | boolean | `true` | `true/false` | Приватність: якщо `false`, клієнт не запитує зображення із сервера й показує нейтральну заглушку |
| `maxDiskCacheBytes` | long | `268435456` (256 MiB) | `16777216` .. `2147483648` | Макс. розмір локального дискового кешу |
| `maxTextureMemoryBytes` | long | `67108864` (64 MiB) | `16777216` .. `536870912` | Бюджет VRAM/RAM для LRU-кешу `DynamicTexture` |

### 2.7. Creative Tab, Локалізація та Стретч-ціль
- **Creative Tab:** додаємо `Мольберт` і `Пуста картина` у ванільну вкладку `Functional Blocks` (або власну вкладку `Endless Paintings` + дубль у функціональних — за замовчуванням власна вкладка моду `endless_paintings:main`, щоб одразу бачити всі предмети моду).
- **Мови:** `assets/endless_paintings/lang/en_us.json` та `uk_ua.json` — природні, лаконічні формулювання без машинного перекладу.
- **Стретч-ціль (ТІЛЬКИ після Воріт 6):** мініатюра заповненої картини на іконці предмета в інвентарі (через `BuiltinItemRendererRegistry.DynamicItemRenderer` Fabric API). Реалізується лише якщо не впливає на стабільність і FPS.

---

## 3. Формати даних (DataComponent, NBT, Codecs)

### 3.1. `PaintingData` (`DataComponentType`)
Зареєстрований у `BuiltInRegistries.DATA_COMPONENT_TYPE` під ID `endless_paintings:painting_data`.

```java
public record PaintingData(
    String hash,        // 64 lowercase hex chars (SHA-256)
    int widthBlocks,    // 1..4
    int heightBlocks,   // 1..4
    FitMode fitMode,    // CONTAIN, COVER, STRETCH
    String title,       // 0..64 chars, "" якщо без назви
    UUID authorUuid,    // UUID автора
    String authorName   // 1..32 chars, ім'я гравця на момент створення
)
```
- **DFU `Codec<PaintingData>`:** `RecordCodecBuilder` із полями `hash`, `width`, `height`, `fit_mode`, `title`, `author_uuid` (`UUIDUtil.CODEC`), `author_name`. Валідація `hash` (64 hex), `width`/`height` (1..4) через `Codec.validate`.
- **`StreamCodec<RegistryFriendlyByteBuf, PaintingData>`:** обмежені рядки (`ByteBufCodecs.stringUtf8(64)` тощо), `ByteBufCodecs.VAR_INT`, `FitMode.STREAM_CODEC` (varint ordinal), `UUIDUtil.STREAM_CODEC`.

### 3.2. `CustomPaintingEntity` NBT & Sync (сувора валідація при завантаженні)
- У NBT зберігаються **лише хеш і метадані** (жодних байтів зображення!):
  - `PaintingHash` (String), `PaintingWidth` (byte), `PaintingHeight` (byte), `FitMode` (byte), `Title` (String), `AuthorUuid` (UUID), `AuthorName` (String), плюс стандартний `facing` від `HangingEntity`.
- **Валідація в `readAdditionalSaveData` (захист від падіння чанка):**
  - `facing`: перевірка `Direction.from3DDataValue` + `direction.getAxis().isHorizontal()`; якщо пошкоджено — безпечний fallback `Direction.NORTH` + `WARN` у лог.
  - `width` / `height`: перевірка на відповідність одному з 8 затверджених `PaintingSize` (1..4); якщо пошкоджено — fallback `1x1` + `WARN`.
  - `fitMode`: перевірка діапазону `0..2`; якщо пошкоджено — fallback `CONTAIN` (`0`) + `WARN`.
  - `hash`: якщо не порожній і не є валідним 64-символьним lowercase hex SHA-256 — заміна на `""` (покаже заглушку «зображення відсутнє») + `WARN`.
  - `title` / `authorName`: обрізання до 64 / 32 символів і видалення керівних символів.
  - Якщо NBT критично пошкоджений і сутність не може існувати безпечно — вона акуратно видаляється (`discard()`) з коротким `WARN` логом, **ніколи не валячи завантаження чанка**.
- `SynchedEntityData`:
  - `DATA_HASH` (`String`, дефолт `""`), `DATA_WIDTH` (`Integer`, `1`), `DATA_HEIGHT` (`Integer`, `1`), `DATA_FIT_MODE` (`Byte`, `0`), `DATA_TITLE` (`String`, `""`), `DATA_AUTHOR_UUID` (`Optional<UUID>`), `DATA_AUTHOR_NAME` (`String`, `""`).

### 3.3. `EaselBlockEntity` NBT
- 2 слоти (`NonNullList<ItemStack>` розміром 2):
  - Слот `0`: вхідний (приймає лише `blank_canvas`).
  - Слот `1`: вихідний (гравець може лише забирати `custom_painting`).
- Серіалізація через стандартний `ContainerHelper.saveAllItems` / `ContainerHelper.loadAllItems`.

---

## 4. Мережевий протокол

### 4.1. Реальні ліміти пакетів Minecraft 1.21.1 (перевірено)
- **C2S (`ServerboundCustomPayloadPacket`)**: жорсткий ліміт ванілі **32 767 байтів (~32 KiB)**.
- **S2C (`ClientboundCustomPayloadPacket`)**: жорсткий ліміт ванілі **1 048 576 байтів (1 MiB)**.
- Реєстрація через `PayloadTypeRegistry.playC2S()` та `PayloadTypeRegistry.playS2C()` (Fabric API 1.21.1).

### 4.2. Список пакетів

#### C2S (Client → Server)
1. **`RequestPreviewPayload`** (`endless_paintings:request_preview`)
   - Поля: `int containerId`, `int seq`, `String url` (макс. 2048 байтів у StreamCodec).
   - Макс. розмір пакета: ~2.1 KiB (≪ 32 KiB).
   - Валідація сервера: перевірка відкритого `EaselMenu` з `containerId`, `stillValid(player)`, права `createPermission`, rate-limit/кулдаун гравця, довжина/схема URL.
2. **`ApplyPaintingPayload`** (`endless_paintings:apply_painting`)
   - Поля: `int containerId`, `String token` (макс. 48 символів), `byte sizeIndex` (0..7), `byte fitModeIndex` (0..2), `String title` (макс. 64 символи).
   - Макс. розмір пакета: ~256 байтів.
   - Валідація сервера: відкрите `EaselMenu`, `stillValid(player)`, слот 0 містить `blank_canvas`, слот 1 порожній, `token` валідний + належить `player.getUUID()` + прив'язаний до `blockPos` та `containerId` + не прострочений, `sizeIndex`/`fitModeIndex` у межах, очищення керівних символів у `title`.
3. **`RequestImagePayload`** (`endless_paintings:request_image`)
   - Поля: `String hash` (строго 64 hex-символи).
   - Макс. розмір пакета: ~80 байтів.
   - Валідація сервера: формат `hash`, per-player rate-limit (макс. 10 запитів/сек, макс. 2 активні передачі на гравця), перевірка чи не в `banned.json` і чи існує файл.
4. **`ImageChunkAckPayload`** (`endless_paintings:image_chunk_ack`)
   - Поля: `String hash` (64 hex), `int ackedChunkIndex` (останній отриманий індекс чанка).
   - Макс. розмір пакета: ~84 байти.
   - Призначення: підтвердження прийому для керування потоком (flow control).

#### S2C (Server → Client)
1. **`PreviewResultPayload`** (`endless_paintings:preview_result`)
   - Поля: `int seq`, `byte status` (`OK`, `ERROR`), `String errorKey` (ключ локалізації, макс. 64), `String token` (макс. 48), `int origWidth`, `int origHeight`, `byte[] thumbnailPng` (≤ 65 536 байтів — 64 KiB, PNG ≤ 128×128).
   - Макс. розмір пакета: ~66 KiB (≪ 1 MiB).
2. **`ImageChunkPayload`** (`endless_paintings:image_chunk`)
   - Поля: `String hash` (64), `int chunkIndex`, `int totalChunks`, `int totalBytes`, `byte[] data` (**макс. 24 576 байтів = 24 KiB** на чанк).
   - Чому 24 KiB? Значно нижче 1 MiB і навіть нижче 32 KiB, не забиває канал і не спричиняє лагів гри при паралельній передачі. Макс. кількість чанків обмежена `maxOutputImageBytes / 24576` (при ліміті 4 MiB на перекодований PNG це ≤ 171 чанк).
3. **`ImageMissingPayload`** (`endless_paintings:image_missing`)
   - Поля: `String hash` (64), `byte reason` (`NOT_FOUND`, `BANNED`, `RATE_LIMITED`).
4. **`ImageStatusUpdatePayload`** (`endless_paintings:image_status_update`)
   - Поля: `String hash` (64), `byte status` (`BANNED`, `AVAILABLE`). Використовується при `/endlesspaintings ban` / `unban`.

### 4.2.1. Керування потоком передачі зображень (Flow Control)
Щоб один повільний або мовчазний клієнт і багато одночасних клієнтів не забивали канал і пам'ять сервера:
- **Вікно «у польоті» на клієнта (`MAX_IN_FLIGHT_CHUNKS = 4`):** сервер не надсилає наступні чанки для `(player, hash)`, доки різниця `nextToSend - lastAcked` досягає 4.
- **Підтвердження кожні `ACK_INTERVAL = 2` чанки (та на останній чанк):** клієнт шле `C2S ImageChunkAck(hash, chunkIndex)` після кожного 2-го отриманого чанка (і після фінального).
- **Глобальна черга та ліміт швидкості на сервері:**
  - `MAX_GLOBAL_ACTIVE_TRANSFERS = 16` (решта запитів у bounded глобальній черзі до `64`; при переповненні повертається `ImageMissing(RATE_LIMITED)`).
  - Глобальний бюджет вихідного трафіку: макс. `16` чанків/тік (~384 KiB/тік = ~7.5 MiB/с на весь сервер, round-robin між гравцями для чесності), макс. `2` чанки/тік на одного гравця.
- **Таймаут мовчазного клієнта (`SILENT_CLIENT_TIMEOUT_MS = 10_000`):** якщо клієнт не надсилає `ImageChunkAck` протягом 10 секунд — передача скасовується, буфер і слот передачі звільняються.
- **Очищення при відключенні:** при `ServerPlayConnectionEvents.DISCONNECT` усі активні та чергові передачі цього гравця негайно видаляються.

### 4.3. Життєвий цикл Preview Token (захист від TOCTOU)
- Токен — криптографічно випадковий 256-бітний рядок (`SecureRandom`, base64url, 43 символи).
- Прив'язаний до: `playerUuid`, `easelBlockPos`, `containerId`, `expiresAt` (TTL = 120 секунд).
- Містить посилання на вже перевірений і перекодований `byte[] pngBytes` + `sha256` + `origWidth` + `origHeight`.
- Один активний токен на гравця (новий `RequestPreview` перезаписує старий і звільняє пам'ять).
- Одноразовий: знищується одразу після `ApplyPainting`, при закритті меню або при відключенні гравця (`ServerPlayConnectionEvents.DISCONNECT`).

---

## 5. Клієнтська архітектура

1. **Дисковий кеш:** `<gameDir>/endless_paintings_cache/<serverId>/<sha256>.png`, де `serverId` — SHA-256 (перші 16 hex) від адреси сервера або імені singleplayer-світу. При перевищенні `maxDiskCacheBytes` видаляються найдавніші файли за `lastModified` (LRU).
2. **LRU-кеш текстур (`ClientTextureCache`):**
   - Бюджет пам'яті: `maxTextureMemoryBytes` (оцінка `width * height * 4` байтів на текстуру).
   - При витісненні або відключенні від сервера (`ClientPlayConnectionEvents.DISCONNECT`) гарантовано викликається `textureManager.release(resourceLocation)` + `DynamicTexture.close()` (що закриває внутрішній `NativeImage`).
3. **Потокова модель (нульове блокування render thread):**
   - Завантаження з диска / збирання чанків / перевірка SHA-256 / декодування `NativeImage.read(...)` відбуваються у фоновому worker-пулі (2 потоки).
   - Завантаження в GPU (`new DynamicTexture(nativeImage)` + `TextureManager.register(...)`) виконується на render thread порціями (макс. 2 текстури за кадр).
4. **Видимість, заглушки та негативне кешування:**
   - Запит `C2S RequestImage(hash)` надсилається лише коли сутність картини реально рендериться в кадрі (у зоні видимості камери) і `downloadOnlinePaintings == true`.
   - Стан кожної текстури: `LOADING` (анімована тепла заглушка-полотно), `READY`, `MISSING` («зображення відсутнє» — предмет з іншого світу/сервера або видалений файл), `BANNED` («заборонено»), `DISABLED_BY_CLIENT`.
   - **Негативне кешування:** отримавши `ImageMissing(NOT_FOUND)` або `ImageMissing(BANNED)` (або порожній/невалідний хеш), клієнт кешує негативний результат (`MISSING` / `BANNED`) на всю поточну сесію й **не запитує цей хеш повторно щокадру**. Для `RATE_LIMITED` застосовується backoff (напр. повтор не раніше ніж через 5 с). Скидання негативного кешу відбувається лише при `S2C ImageStatusUpdate(AVAILABLE)` або перепідключенні до сервера.
   - Як настінна сутність, так і предмет показують відповідну заглушку/індикацію при відсутності зображення.
5. **Рендер картини на стіні (`CustomPaintingRenderer`):**
   - Тонка дерев'яна рама (товщина `1/16` блока = 1 піксель, виступ від стіни `1/16` блока), 9-slice / масштабована текстура дерева з ванільною палітрою.
   - Полотно зсунуте на `+0.002f` перед задньою стінкою рами (нульовий z-fighting).
   - UV обчислюються залежно від `FitMode`:
     - `CONTAIN`: пропорційне вписування в полотно з фоном теплого льону.
     - `COVER`: обрізання по центру без спотворення пропорцій.
     - `STRETCH`: UV `[0..1, 0..1]`.
   - Освітлення: `LevelRenderer.getLightColor(level, blockPosInFront)` по центру/сегментах картини — коректна темрява вночі та освітлення від факелів.
   - Задня сторона: дерев'яна підкладка рами (коректний вигляд з боків).

---

## 6. Політика Mixin-ів та Access Widener

**Ціль: 0 mixin-ів та 0 access widener-ів.**
Перевірка через `javap` по ремаплених jar Minecraft 1.21.1 та Fabric API (`0.116.19+1.21.1`) підтвердила:
- `HangingEntity` (`extends BlockAttachedEntity`): `direction`, `setDirection`, `recalculateBoundingBox`, `calculateBoundingBox`, `survives`, `calculateSupportBox`, `getDirection`, `playPlacementSound`, `dropItem`, `getPos` — усі `protected` або `public`. Access Widener **не потрібен**.
- `ExtendedScreenHandlerType<T, D>` приймає `(ExtendedFactory<T, D>, StreamCodec<? super RegistryFriendlyByteBuf, D>)`; для передачі `BlockPos` використовується ванільний `BlockPos.STREAM_CODEC`.
- Увесь інший функціонал реалізується чистим Fabric API + ванільними реєстрами. Якщо під час реалізації виявиться крайня необхідність у mixin або AW — процес зупиняється для узгодження та доповнення цього розділу.

---

## 7. Арт-напрямок GUI та Вайрфрейми (UI-ART-DIRECTOR)

### 7.1. Візуальна мова
- **Матеріали:** тепле дубове дерево (рама мольберта й картини), небілене лляне полотно (`#E8DFCE` / `#DDD2BC`), темна обвідка дерева (`#3B2818`, без чистого `#000000`), світло-тіньова фаска в стилі ванільного Minecraft.
- **Піксельна сітка:** строго 1:1 (1 текстурний піксель = 1 GUI-піксель), жодного змішування щільностей.
- **Генерація текстур та іконок:** відтворюваний Python-скрипт (`tools/make_assets.py` з Pillow) із єдиною ремісничою палітрою, запуск `python tools/make_assets.py` перегенерує всі текстури (результати комітяться):
  - **Іконка моду** (`assets/endless_paintings/icon.png`): `128×128` PNG, піксель-арт без тексту, читабельна на `32×32` і `64×64`, вказана в `fabric.mod.json` (`"icon"`).
  - **Предмети (`16×16`):** Пуста картина (`blank_canvas.png`), Заповнена картина (`custom_painting.png` — загальна іконка полотна в рамці без вмісту), блок-предмет Мольберта (модель + вигляд в інвентарі/руці/на землі/в рамці).
  - **Текстури блока Мольберта** (усі грані), **текстури рами картини на стіні**, **заглушки** (`loading`, `missing`, `banned`).
  - **GUI:** основна панель мольберта (`textures/gui/easel.png`, 256×256 атлас, робоча область `248×210`), спрайти кнопок (`normal`, `hover`, `pressed`, `disabled`, `focused`), іконки режимів вписування (`12×12`), дерев'яна рама передогляду.
- **Презентація людині:** для кожної іконки/текстури показуємо PNG (оригінальний розмір + збільшення ×8 nearest-neighbor), перевіряємо у грі (інвентар, рука, земля, рамка-предмет, creative tab, меню, різні GUI scale). UI-ART-DIRECTOR підписує чек-лист «ШІ-вигляду» і для іконок. Остаточний суддя: людина.
- **Заборонено:** градієнти, glow, веб-спінери, рівномірні скруглення, неонові кольори, емодзі, шаблонні фрази.

### 7.2. Структура екрана Мольберта (`248 × 210` px — вміщується навіть у 854×480 при Scale 2!)

#### Стан 1: Порожньо / Стан 2: Вставлено полотно + введення
```text
+-------------------------------------------------------------------+
|  Мольберт                                                         |
|                                                                   |
|  [Полотно]   Посилання (HTTPS)               +-----------------+  |
|   +----+    +----------------------------+   |   .---------.   |  |
|   | [] |    | https://...                |   |   |         |   |  |
|   +----+    +----------------------------+   |   | Покладіть   |  |
|     |       [ Перевірити ]                   |   |  полотно    |  |
|     v                                        |   |    ...      |  |
|   +----+    Розмір                           |   '---------'   |  |
|   |    |    [1x1][2x1][1x2][2x2]             +-----------------+  |
|   +----+    [3x2][4x3][3x3][4x4]              Дерев'яна рамка     |
|   [Готово]                                    передогляду (80x80) |
|             Режим: [Впис] [Обріз] [Розт]                          |
|             Назва (необов'язково)                                 |
|             +----------------------------+   [   Створити    ]    |
|             | Вечірній ліс               |                        |
|             +----------------------------+                        |
|  ---------------------------------------------------------------  |
|  Інвентар                                                         |
|  [ ][ ][ ][ ][ ][ ][ ][ ][ ]                                      |
|  [ ][ ][ ][ ][ ][ ][ ][ ][ ]                                      |
|  [ ][ ][ ][ ][ ][ ][ ][ ][ ]                                      |
|                                                                   |
|  [ ][ ][ ][ ][ ][ ][ ][ ][ ]                                      |
+-------------------------------------------------------------------+
```

#### Стан 3: Перевірка (`LOADING`)
```text
+-----------------+
|   .---------.   |
|   |  [ . . ]|   |   <- піксельна анімація 3 крапок пензля (0.4с/кадр)
|   |Перевірка|   |
|   '---------'   |
+-----------------+
Кнопка «Перевірити» -> disabled; «Створити» -> disabled.
```

#### Стан 4: Успіх (`PREVIEW_OK`)
```text
+-----------------+
| +-------------+ |
| |  [ЗОБРАЖ.]  | |   <- мініатюра, пропорційно вписана згідно
| |  (кадрув.)  | |      з обраним розміром і FitMode
| +-------------+ |
+-----------------+
Під рамкою дрібний підпис: "1024×768 • 3×2"
Кнопка «Створити» -> активна (якщо в слоті 0 є полотно і слот 1 порожній).
```

#### Стан 5: Помилка (`PREVIEW_ERROR`)
```text
+-----------------+
|   .---------.   |
|   |Посилання|   |   <- теплий цегляний колір (#9E2B25), без неону
|   |недійсне |   |
|   |         |   |
|   |Файл     |   |   <- менший/приглушений рядок причини,
|   |завеликий|   |      перенесення з обрізанням "..."
|   '---------'   |
+-----------------+
```

### 7.3. Навігація з клавіатури та стани елементів
- `Tab` / `Shift+Tab`: послідовний обхід (поле URL → Перевірити → Розміри → Режим → Назва → Створити) із чіткою світлою піксельною рамкою фокусу (`#F2D28B`).
- `Enter` у полі URL: запускає «Перевірити».
- `Ctrl+V` / `Ctrl+A` / `Ctrl+C`: стандартна підтримка `EditBox` Minecraft.
- `Esc`: закриває меню (без втрати предмета в слотах).
- Перевірка масштабування: 854×480, 1280×720, 1920×1080, 2560×1440, 3440×1440 при GUI scale 1, 2, 3, 4, Auto.

### 7.4. Чек-лист «відсутність ШІ-вигляду» (перед Воротами 5)
- [ ] Єдина щільність пікселя на всіх елементах GUI.
- [ ] Немає градієнтів, glow, неонових кольорів, веб-скруглень.
- [ ] Немає чисто чорних `#000000` контурів.
- [ ] Видима реміснича фактура дерева та полотна (легкі варіації пікселів волокон).
- [ ] Суворе вирівнювання по піксельній сітці, однакові внутрішні відступи.
- [ ] Стислі, природні тексти без емодзі, вигуків і шаблонних фраз (en_us + uk_ua).
- [ ] Скриншоти (F2) усіх станів і масштабів показані та схвалені людиною.

---

## 8. Архітектура пакетів (Split Environment Sources)

```text
src/
├── main/java/<group>/
│   ├── EndlessPaintingsMod.java         (ModInitializer)
│   ├── config/
│   │   └── ServerConfig.java
│   ├── registry/
│   │   ├── ModBlocks.java
│   │   ├── ModItems.java
│   │   ├── ModBlockEntities.java
│   │   ├── ModEntities.java
│   │   ├── ModMenus.java
│   │   ├── ModDataComponents.java
│   │   └── ModCreativeTabs.java
│   ├── data/
│   │   ├── PaintingData.java
│   │   ├── PaintingSize.java
│   │   └── FitMode.java
│   ├── block/
│   │   ├── EaselBlock.java
│   │   └── EaselBlockEntity.java
│   ├── menu/
│   │   └── EaselMenu.java
│   ├── item/
│   │   ├── BlankCanvasItem.java
│   │   └── CustomPaintingItem.java
│   ├── entity/
│   │   └── CustomPaintingEntity.java
│   ├── network/
│   │   ├── ModNetworking.java
│   │   ├── payload/ (C2S & S2C records)
│   │   ├── PreviewTokenManager.java
│   │   └── ImageTransferManager.java
│   ├── image/
│   │   ├── SafeImageFetcher.java
│   │   ├── IpAddressValidator.java
│   │   ├── ImageValidatorAndEncoder.java
│   │   ├── WorldImageStorage.java
│   │   └── ImagePipelineService.java
│   └── command/
│       └── EndlessPaintingsCommand.java
├── client/java/<group>/client/
│   ├── EndlessPaintingsClient.java      (ClientModInitializer)
│   ├── config/
│   │   └── ClientConfig.java
│   ├── screen/
│   │   └── EaselScreen.java
│   ├── render/
│   │   └── CustomPaintingRenderer.java
│   └── texture/
│       ├── ClientImageManager.java
│       ├── ClientDiskCache.java
│       └── ClientTextureCache.java
└── test/java/<group>/
    ├── image/ (SSRF, DoS, DNS rebinding, PNG bomb, slowloris, format tests)
    ├── network/ (token, rate-limit, forged packet, chunk reassembly tests)
    └── config/ (validation & clamping tests)
```
*Жоден клас із `src/main` не імпортує класи `net.minecraft.client.*` або `<group>.client.*` — додатково гарантовано Loom `splitEnvironmentSourceSets()`.*
