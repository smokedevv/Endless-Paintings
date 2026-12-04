# Endless Paintings — THREAT_MODEL.md (Фаза 0)

> **Відповідальний:** SECURITY-ENGINEER (право вето на несумісні з безпекою рішення).  
> **Принципи:**
> 1. Сервер **ніколи** не довіряє клієнту.
> 2. Клієнти **ніколи** не завантажують URL напряму (захист IP-адрес гравців і контроль контенту на сервері).
> 3. Усе, що торкається мережі, диска або декодування зображень, виконується **поза головним потоком сервера** (bounded executor) та **поза render thread клієнта**.
> 4. Жодного TOCTOU: при створенні картини використовується лише вже перевірений і перекодований серверний буфер.

---

## 1. Межі довіри (Trust Boundaries)

```text
[Недовірений клієнт] --(C2S пакети)--> [Сервер MC: main thread]
                                              | (валідація меню/прав/rate-limit)
                                              v
                                     [Bounded Image Executor]
                                              | (HTTPS + пінінг IP + ліміти)
                                              v
                                    [Недовірений Інтернет]
                                              | (потік байтів -> ImageIO -> PNG)
                                              v
                                    [World Storage / PreviewToken]
                                              | (S2C чанки <= 24 KiB)
                                              v
[Клієнт: worker thread] --(SHA-256 verify + decode)--> [Render Thread GPU upload]
```

---

## 2. Архітектура безпечного HTTPS-завантаження (без зовнішніх бібліотек)

1. **Попередня валідація URL:**
   - Довжина рядка `1..2048` символів; без керівних символів / пробілів / `\r\n`.
   - Парсинг через `java.net.URI`.
   - Схема **тільки `https`** (відхиляються `http`, `file`, `ftp`, `jar`, `gopher`, `data` тощо).
   - `uri.getUserInfo()` **мусить бути `null`** (заборона `https://user:pass@host`).
   - `uri.getHost()` не порожній; конвертація IDN у ASCII Punycode через `java.net.IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES)`.
   - Порт: тільки `443` або не вказаний (`-1`) — запобігає скануванню внутрішніх сервісів на нестандартних портах.
   - Перевірка доменів: `blockedDomains` (якщо збіг — відмова) та `allowlistEnabled` / `allowedDomains` (якщо увімкнено і немає збігу — відмова).

2. **DNS-резолвінг і валідація IP (`IpAddressValidator`):**
   - `InetAddress.getAllByName(asciiHost)` повертає всі A / AAAA записи.
   - **Кожна** повернута адреса перевіряється; якщо хоча б одна заборонена (або список порожній) — запит відхиляється:
     - IPv4:
       - `0.0.0.0/8` (unspecified / current network)
       - `10.0.0.0/8` (RFC1918 private)
       - `100.64.0.0/10` (RFC6598 CGNAT)
       - `127.0.0.0/8` (loopback)
       - `169.254.0.0/16` (link-local + cloud metadata `169.254.169.254`)
       - `172.16.0.0/12` (RFC1918 private)
       - `192.0.0.0/24` (IETF protocol assignments)
       - `192.0.2.0/24`, `198.51.100.0/24`, `203.0.113.0/24` (TEST-NET)
       - `192.168.0.0/16` (RFC1918 private)
       - `198.18.0.0/15` (benchmarking)
       - `224.0.0.0/4` (multicast)
       - `240.0.0.0/4` (reserved + broadcast `255.255.255.255`)
     - IPv6:
       - `::/128` (unspecified), `::1/128` (loopback)
       - `fc00::/7` (unique local)
       - `fe80::/10` (link-local)
       - `ff00::/8` (multicast)
       - `::ffff:0:0/96` (IPv4-mapped IPv6 — витягуємо IPv4 і перевіряємо за IPv4-правилами!)
       - `64:ff9b::/96` та `64:ff9b:1::/48` (NAT64 — витягуємо останні 32 біти й перевіряємо за IPv4-правилами!)
       - `2002::/16` (6to4 — витягуємо вбудований IPv4), `2001::/32` (Teredo), `2001:db8::/32` (documentation).
   - Цей список **жорстко зашитий у коді і не відключається конфігом**.

3. **Захист від DNS Rebinding (підключення до перевіреної IP):**
   - Використовуємо власний `SSLSocketFactory` поверх `javax.net.ssl.SSLContext.getDefault()`:
     - Створюємо TCP `Socket`, підключаємося **напряму до вже перевіреного `InetAddress`** (`new InetSocketAddress(pinnedIp, port)`) із `connectTimeoutMs`.
     - Обгортаємо в `SSLSocket` через `createSocket(plainSocket, asciiHost, port, true)`.
     - Задаємо `SSLParameters`: `setEndpointIdentificationAlgorithm("HTTPS")` (повна перевірка сертифіката на `asciiHost`) та `setServerNames(List.of(new SNIHostName(asciiHost)))`.
     - Встановлюємо `soTimeout = readTimeoutMs`.
   - Запит виконується поверх цього `SSLSocket` (через `HttpsURLConnection` із `setInstanceFollowRedirects(false)` і `setSSLSocketFactory(...)` або мінімальний HTTP/1.1 клієнт, який не робить повторного DNS-запиту). *Для тестів у Фазі 3 передбачається інтерфейс `DnsResolver` + тестовий `SSLContext` лише в package-private конструкторі для JUnit, щоб тестувати DNS rebinding і локальний HTTPS-сервер без послаблення production-коду.*

4. **Редиректи вручну:**
   - Автоматичні редиректи вимкнені.
   - Обробляються коди `301, 302, 303, 307, 308`, максимум **3 переходи**.
   - Кожен `Location` резолвиться відносно поточного URI і проходить **повну** перевірку (схема `https`, userinfo, порт, домен, DNS, IP-валідація) з нуля.

5. **Таймаути та обмеження потоку:**
   - `connectTimeoutMs`, `readTimeoutMs`, і **загальний дедлайн** `System.nanoTime() + totalTimeoutMs` (перевіряється на кожному кроці циклу читання + `Future.get` / переривання сокета при перевищенні).
   - `Content-Length` використовується лише як швидкий pre-check (якщо `> maxDownloadBytes`, одразу відхиляємо), але **потік завжди читається через `BoundedInputStream`** з лімітом `maxDownloadBytes + 1` (якщо прочитано `> maxDownloadBytes`, миттєво обриваємо з'єднання).

6. **Перевірка формату, захист від бомб і перекодування (`ImageValidatorAndEncoder`):**
   - Обов'язково `System.setProperty("java.awt.headless", "true")` (до ініціалізації `ImageIO`).
   - Перевірка **magic bytes** перших 12 байтів:
     - PNG: `89 50 4E 47 0D 0A 1A 0A`
     - JPEG: `FF D8 FF`
     - GIF: `47 49 46 38 37 61` (`GIF87a`) або `47 49 46 38 39 61` (`GIF89a`)
     - WebP (`RIFF....WEBP`): розпізнається явно → зрозуміла помилка `error.unsupported_webp` («Формат WebP не підтримується; використайте PNG, JPEG або GIF»).
     - Інше → `error.not_an_image`.
   - Перед декодуванням пікселів відкриваємо `ImageReader` для визначеного формату, читаємо `reader.getWidth(0)` та `reader.getHeight(0)`:
     - Перевірка `w <= 0 || h <= 0 || w > maxInputWidth || h > maxInputHeight || (long) w * h > maxInputPixels`.
     - Якщо перевищено → закриваємо `reader` **без** виклику `reader.read(0)` (захист від PNG/GIF decompression bomb!).
   - Декодуємо лише перший кадр (індекс 0; для GIF — перший кадр).
   - Якщо `max(w, h) > maxOutputSide`, пропорційно зменшуємо у `BufferedImage` (`TYPE_INT_ARGB`) якісним бікубічним ресайзом.
   - Перекодовуємо у **чистий PNG** (`ImageIO.write(cleanImage, "png", baos)`) — це повністю видаляє EXIF, коментарі, ICC/tEXt/zTXt payload-и, поліглоти та приховані дані.
   - Генеруємо мініатюру ≤ `128×128` PNG (перевірка що `<= 64 KiB`, інакше зменшуємо до `96×96`).
   - Обчислюємо `SHA-256` від фінального перекодованого PNG.

---

## 3. Таблиця загроз («Загроза : Захист : Тест»)

| ID | Загроза | Вектор атаки | Захист | Автотест (Фаза 3 / 4) |
|---|---|---|---|---|
| **T-01** | SSRF на localhost / LAN / metadata | URL на `127.0.0.1`, `localhost`, `10.x`, `192.168.x`, `169.254.169.254`, `[::1]`, `[::ffff:127.0.0.1]` | Жорстко зашитий `IpAddressValidator` по всіх A/AAAA записах | `testBlocksLoopbackAndPrivateIps`, `testBlocksIpv6AndMappedIpv4`, `testBlocksMetadataIp` |
| **T-02** | SSRF через HTTP-редирект | Зовнішній HTTPS-URL повертає `302 Location: https://127.0.0.1/...` або `http://...` | Ручні редиректи, повна повторна перевірка кожного кроку | `testBlocksRedirectToLoopback`, `testBlocksRedirectToPrivateIp`, `testBlocksRedirectToHttp` |
| **T-03** | Нескінченний цикл редиректів | `302` по колу або ланцюг > 3 | Жорсткий ліміт 3 редиректи | `testRejectsTooManyRedirects` |
| **T-04** | DNS Rebinding | Перший DNS-запит повертає публічний IP, другий (під час connect) — `127.0.0.1` | Резолв один раз, TCP-конект напряму до перевіреного `InetAddress` із SNI + перевіркою сертифіката | `testDnsRebindingUsesPinnedIp` |
| **T-05** | Небезпечні схеми / Userinfo | `http://...`, `file:///etc/passwd`, `https://user:pass@host/...`, нестандартний порт `:8080` | Тільки `https`, `userInfo == null`, порт тільки 443 | `testRejectsHttpScheme`, `testRejectsFileScheme`, `testRejectsUserinfo`, `testRejectsNonStandardPort` |
| **T-06** | Завеликий файл / брехливий `Content-Length` | Сервер шле `Content-Length: 100`, але віддає 50 МБ; або chunked без `Content-Length` | `BoundedInputStream` на `maxDownloadBytes` і миттєвий обрив | `testRejectsOversizedFile`, `testRejectsLyingContentLength`, `testRejectsInfiniteStream` |
| **T-07** | Slowloris / завислий сервер | Сервер приймає з'єднання і шле 1 байт/сек або мовчить | `connectTimeoutMs`, `readTimeoutMs` + загальний дедлайн `totalTimeoutMs` | `testSlowlorisTimesOutCleanly` |
| **T-08** | Decompression bomb (PNG/GIF bomb) | 100 КБ PNG із заголовком 65000×65000 (16 ГБ RAM при розпакуванні) | Читання розмірів через `ImageReader` ДО декодування + ліміт `maxInputPixels` | `testRejectsPngDecompressionBomb` |
| **T-09** | Підроблений файл / пошкоджений файл / WebP / EXIF-payload | `.png` із HTML/EXE всередині; битий PNG; WebP; PNG з EXIF/поліглотом | Перевірка magic bytes + явна помилка для WebP + повне перекодування в чистий PNG | `testRejectsFakeExtension`, `testRejectsCorruptedImage`, `testRejectsWebpWithClearError`, `testStripsMetadataOnReencode` |
| **T-10** | Зловмисні URL (довжина, Unicode/IDN, порожній) | URL 100 КБ; порожній рядок; IDN/Unicode; `\r\n` injection | Ліміт довжини 2048 (у кодеку й валідаторі), відхилення контрольних символів, `IDN.toASCII` | `testRejects100KbUrl`, `testRejectsEmptyUrl`, `testHandlesIdnAndRejectsControlChars` |
| **T-11** | Вичерпання потоків / диска / спам запитами | Флуд `RequestPreview` від 1 або багатьох гравців; забивання диска | Персональний кулдаун, bounded executor + bounded queue («Сервер зайнятий»), квота диска, дедуплікація | `testCooldownEnforced`, `testQueueOverflowReturnsBusy`, `testDiskQuotaEnforced` |
| **T-12** | Path Traversal | Спроба підсунути `../../server.properties` як `hash` | `hash` строго 64 символи `[0-9a-f]`, `Path.normalize().startsWith(baseDir)` | `testRejectsInvalidHashPathTraversal` |
| **T-13** | TOCTOU між прев'ю і створенням | Сервер-зловмисник віддає котика на прев'ю і шкідливий контент на створення | `ApplyPainting` бере вже перекодований буфер із `PreviewToken` без повторного запиту | `testApplyUsesCachedPreviewWithoutRefetch` |
| **T-14** | Підроблені C2S пакети / крадіжка токена | Пакет без відкритого мольберта; токен іншого гравця; прострочений/повторний токен; невалідні індекси | Перевірка `EaselMenu`, `stillValid`, власника/позиції/TTL токена, одноразовість | `testForgedPacketWithoutOpenMenu`, `testStolenTokenRejected`, `testExpiredTokenRejected`, `testOversizedFieldsRejected` |
| **T-15** | Флуд запитів чанків / обрив посеред передачі | Клієнт шле 1000 `RequestImage` або відключається посеред передачі | Per-player rate-limit, макс. активних передач, очистка черг при `DISCONNECT` | `testImageRequestRateLimit`, `testDisconnectCleansUpState` |
| **T-15b** | Повільний / мовчазний клієнт тримає ресурси | Клієнт запитує великі зображення і не шле `ImageChunkAck` | Вікно `MAX_IN_FLIGHT_CHUNKS = 4`, таймаут 10 с без ACK → скасування і звільнення ресурсів | `testSilentClientTimesOutAndReleasesResources` |
| **T-15c** | Багато клієнтів одночасно забивають канал | 20+ клієнтів одночасно запитують зображення | Глобальна bounded-черга (`MAX_GLOBAL_ACTIVE = 16`, черга `64`), глобальний ліміт `16` чанків/тік із round-robin | `testManyConcurrentClientsBoundedAndFair` |
| **T-16** | Витік IP гравця / підміна зображення клієнту | Прямий HTTP з клієнта; биті чанки від сервера | Клієнт ходить ТІЛЬКИ до MC-сервера; на клієнті перевірка загального розміру, таймауту й SHA-256 після збирання | `testClientVerifiesSha256AfterReassembly`, `testClientRejectsOversizedTransfer` |
| **T-16b** | Повторний спам запитів для відсутніх/забанених картин | На стіні висять картини з іншого світу або видалені/забанені | Негативне кешування (`MISSING` / `BANNED`) на клієнті на всю сесію; запит не повторюється щокадру | `testClientCachesNegativeMissingResult` |
| **T-17** | Витік VRAM / нативної пам'яті клієнта | Перегляд 200+ різних картин і телепортація | LRU-кеш із бюджетом пам'яті, обов'язковий `DynamicTexture.close()` / `NativeImage.close()` та `release()` | Перевірка у Фазі 5 (200 картин + вивантаження) |
| **T-18** | Пошкоджений NBT сутності картини валить чанк | Редагований/битий світ із невалідним `width`, `height`, `fitMode`, `facing`, `hash` | Строга валідація в `readAdditionalSaveData`: безпечний fallback або `discard()` із `WARN` логом | `testCorruptedEntityNbtDoesNotCrashChunk` |
| **T-19** | Гонки / дюп у Мольберті (2 гравці, закриття, shift-click, відключення) | Два гравці одночасно тиснуть Apply; закриття меню / відключення під час Apply; shift-click у вихідний слот | Атомарна перевірка + мутація слотів на main thread, одноразовий токен, `stillValid`, заборона вкладання у слот 1 | `testConcurrentApplyOnlyProducesOnePainting`, `testApplyAfterCloseOrDisconnectRejected`, `testShiftClickPreservesItemCount` |
| **T-20** | Автоматизація / поршень / `/clone` / creative middle-click | Воронка/роздавач тягнуть або кладуть предмети; поршень штовхає мольберт; `/clone` або middle-click | `WorldlyContainer` з порожніми слотами для всіх граней; `PushReaction.DESTROY`; токени не зберігаються в BE/NBT | `testHopperAndAutomationBlocked`, `testBreakDropsContentsEvenWhenMenuOpen` |
| **T-21** | HTTP/1.1 CRLF-ін'єкція | `\r\n` у path, query, host або redirect `Location` | Жорстка перевірка відсутності контрольних символів (`<= 0x1F`, `0x7F`, пробіли) на кожному кроці; `Host` лише з перевіреного ASCII-хоста | `testRejectsCrlfInPathQueryAndRedirect` |
| **T-22** | Бомба заголовків HTTP | Наддовгий рядок заголовка (> 4 КБ), > 64 заголовків або > 32 КБ загалом | Ліміти `MAX_HEADER_LINE_BYTES = 4096`, `MAX_HEADERS = 64`, `MAX_HEADER_BYTES = 32768` | `testRejectsOversizedHeaderLine`, `testRejectsTooManyHeaders` |
| **T-23** | Chunked-атаки (битий розмір / chunked-бомба) | Невалідний hex-розмір, від'ємний розмір або тисячі 1-байтових чанків | Валідація chunk-size + ліміт `MAX_CHUNKS = 4096` + загальний ліміт байтів і дедлайн | `testRejectsMalformedChunkSize`, `testRejectsChunkedBomb` |
| **T-24** | Gzip / Deflate-бомба | Сервер повертає `Content-Encoding: gzip` або `deflate` попри запит | Надсилаємо `Accept-Encoding: identity` і **явно відхиляємо** будь-який не-`identity` `Content-Encoding` | `testRejectsCompressedContentEncoding` |
| **T-25** | Slowloris заголовків / нескінченна відповідь / pipelining | Повільні заголовки по 1 байту; нескінченний потік; 2 HTTP-відповіді підряд | `Connection: close`, дедлайн `totalTimeoutMs` на кожне читання, читаємо лише першу відповідь і закриваємо сокет | `testSlowlorisHeadersTimesOut`, `testMultipleResponsesOnlyReadsFirst` |
| **T-26** | Multi-record DNS (змішані публічні + приватні IP) | Домен резолвиться у `[93.184.216.34, 127.0.0.1]` | Якщо **хоча б одна** адреса в DNS заборонена — відхиляємо весь хост | `testMultiRecordDnsWithOnePrivateIpRejected` |

---

## 4. Коди помилок для гравця (без витоку внутрішніх деталей)

Кожна відмова повертає локалізований ключ (без стектрейсів і без розкриття внутрішньої мережевої топології):
- `error.invalid_url` — «Неправильний формат посилання»
- `error.https_only` — «Підтримуються лише HTTPS-посилання»
- `error.domain_blocked` — «Цей домен заборонено сервером»
- `error.address_blocked` — «Неприпустима адреса сервера»
- `error.unreachable` — «Сайт не відповів»
- `error.timeout` — «Час очікування вичерпано»
- `error.too_many_redirects` — «Забагато перенаправлень»
- `error.http_status` — «Сервер повернув помилку»
- `error.file_too_large` — «Файл завеликий»
- `error.not_an_image` — «Це не зображення (потрібен PNG, JPEG або GIF)»
- `error.unsupported_webp` — «Формат WebP не підтримується»
- `error.dimensions_too_large` — «Занадто висока роздільність»
- `error.corrupt_image` — «Зображення пошкоджене»
- `error.cooldown` — «Зачекайте перед наступним запитом»
- `error.server_busy` — «Сервер зайнятий, спробуйте пізніше»
- `error.disk_full` — «На сервері закінчилося місце для картин»
- `error.no_permission` — «Немає прав на створення картин»
- `error.token_expired` — «Передогляд застарів, перевірте ще раз»
