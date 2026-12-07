# OpenChinaCam — setup app Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** An Android app that configures a factory-reset Chinese Wi-Fi camera (Z-IOT CAM family first) to join a 2.4 GHz network and report to a server the user chooses — no vendor app, no vendor cloud — and keeps a list of configured cameras.

**Architecture:** Single `:app` module, packages by responsibility. Pure-Kotlin core (setup frame, family detection, drivers, validation, camera store) is JVM-unit-tested; a thin Android platform layer (Wi-Fi scan, joining the camera's AP with `WifiNetworkSpecifier`) feeds it; Compose UI on Material 3 with a fully custom theme. One driver per camera family behind one interface; Z-IOT is the only driver now, other families are detected and shown as unsupported.

**Tech Stack:** Kotlin 2.2.20, AGP 9.3.0, Gradle 9.5.0 (wrapper copied from `~/AndroidStudioProjects/Majordomus`), Jetpack Compose (BOM `2025.12.00`, Material 3), Navigation Compose 2.9.2 (type-safe routes), Lifecycle 2.10.0, Coroutines 1.9.0, kotlinx-serialization 1.10.0, DataStore 1.1.1, JUnit 4, Robolectric 4.17, Roborazzi 1.77.0. No DI framework (one hand-written `AppContainer`), no Room, no network library.

**Spec:**
- Protocol: `re/PROTOCOL.md` §1 (Wi-Fi setup, verified live 2026-12-07).
- Design (approved): `design/DIRECTION.md` (brief, tokens, content, revision 2), `design/mockup.html` (source of every frame, `lamp()` = the camera drawings), `design/board.png`, rendered frames `design/shots/g4/*.png`.
- Technical calls not in the spec are this plan's (marked *[plan call]*).

## Global Constraints

- `applicationId`/package `app.openchinacam`; `minSdk 29` (WifiNetworkSpecifier), `targetSdk 36`, `compileSdk 36`. *[plan call]*
- Setup frame: `86 86 | len u16be (=plen+5) | cmd 0x0001 | plen u16be | 00 01 | u8 n+SSID | u8 n+password | u8 n+"host:port" | u16be tz | xor | 0D`; reply cmd `0x0000`, payload `80 01 | u16be n | UID ascii`. Camera at `192.168.1.1:8266`.
- Strings are UTF-8 bytes; length prefixes count **bytes**. SSID 1–32 bytes, WPA2 password 8–63 bytes, server ≤255 bytes.
- Timezone field: device's current UTC offset in minutes (capture had 60 = Poland winter; meaning unverified). *[plan call]*
- Only 2.4 GHz networks (frequency 2400–2500 MHz) are selectable; 5 GHz shown disabled with "5 GHz · kamera jej nie widzi".
- Polish is the default `values/strings.xml` (primary language). No hard-coded UI strings. English later.
- Colours: every Material `ColorScheme` slot from `DIRECTION.md` "Tokens" table, light + dark; **dynamic colour off**; accent `#F0A03C` only for the forward button and the light/cone.
- Type: Roboto Flex only, bundled (variable TTF, OFL, from github.com/google/fonts `ofl/robotoflex`). Scale exactly: display 52/52 w800 wdth125 −3%, headline 30/34 w800 wdth120 −1.5%, title 20/26 w700 wdth112, body 16/24 w400, secondary 14/20 w400, label 12/16 w600 +4%; tabular figures on addresses, UIDs, times.
- Icons: Material Symbols Rounded, weight 400, imported as vector drawables (no `material-icons-extended`, no `Icons.Default`).
- Side margin 24dp; buttons 56dp pill; fields 12dp outlined; sheets 28dp; selected radio row = `secondaryContainer`, 20dp corners.
- The app never sends anything anywhere except the setup frame to `192.168.1.1:8266`. No analytics, no crash reporting.
- `re/pcap/` and `re/live/` contain the user's Wi-Fi password and camera footage: **never committed** (gitignored in Task 1).

## Review Focus

1. **Phone stays stuck on the camera's AP after setup** (exactly how the vendor app failed): the network request must be released on success, failure, timeout and cancel → `CameraApConnector` tests in Task 7, SetupViewModel test in Task 11.
2. **Non-ASCII / long input**: Polish letters in SSID or password, SSID of 33 bytes, password of 7 or 64 bytes, server without port, port 0 or 70000, spaces → rejected with a named reason before sending (Task 5), frame bytes exact for UTF-8 (Task 2 vector C).
3. **Camera silent or wrong**: no reply within 5 s, connection refused, a reply that is not `86 86`/bad xor/wrong cmd → `SetupResult.Failure` with a reason the UI can name, never a crash or an endless spinner (Task 4).
4. **Permissions and radio off**: location / nearby-Wi-Fi permission denied, Wi-Fi off, scan throttled (Android allows 4 scans per 2 min) → the find step says which, with the one action that fixes it (Task 11 state tests).
5. **Delete with undo racing a second delete or app exit**: the record must be restored exactly or stay deleted, never duplicated (Task 6 tests).

---

### Task 1: Project scaffold, git, build

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradlew`, `gradlew.bat`, `gradle/wrapper/*` (copy from `~/AndroidStudioProjects/Majordomus`, distribution `gradle-9.5.0-bin.zip`), `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/java/app/openchinacam/MainActivity.kt`, `app/src/main/res/values/strings.xml`, `.gitignore`, `local.properties` (sdk.dir=~/Android/Sdk, gitignored)

- [ ] **Step 1:** `git init -b main` in the project root; `.gitignore` covers `/build`, `/app/build`, `.gradle/`, `local.properties`, `.idea/`, `*.iml`, `re/pcap/`, `re/live/`, `re/frames/`, `re/apk/`, `re/x/`, `design/node_modules/`. `design/shots/` is committed (it is the approved design).
- [ ] **Step 2:** Manifest permissions: `ACCESS_FINE_LOCATION`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`, `CHANGE_NETWORK_STATE`, `ACCESS_NETWORK_STATE`, `INTERNET`, `NEARBY_WIFI_DEVICES` (`usesPermissionFlags="neverForLocation"` is NOT set: Android needs location for SSIDs on API ≤32). `MainActivity` calls `enableEdgeToEdge()` and shows an empty `Text(stringResource(R.string.app_name))`. `app_name` = `OpenChinaCam`.
- [ ] **Step 3:** Run `./gradlew :app:assembleDebug :app:testDebugUnitTest` — Expected: BUILD SUCCESSFUL. If BOM `2025.12.00` does not resolve, use the newest stable Compose BOM on maven.google.com and note it in the commit.
- [ ] **Step 4:** Verify `git status` does not list anything under `re/pcap`, `re/live`. Commit `chore: scaffold Android app` (include `re/PROTOCOL.md`, `re/NOTES.md`, `re/tools/`, `re/redirect.sh`, `design/`, `docs/`).

### Task 2: Z-IOT setup frame (encode + decode)

**Files:**
- Create: `app/src/main/java/app/openchinacam/protocol/ziot/ZiotSetupFrame.kt`
- Test: `app/src/test/java/app/openchinacam/protocol/ziot/ZiotSetupFrameTest.kt`

**Interfaces:**
- Produces: `object ZiotSetupFrame { fun encode(ssid: String, password: String, server: String, tzMinutes: Int): ByteArray; fun decodeUid(reply: ByteArray): String }` — `decodeUid` throws `ZiotProtocolException(message)` on bad magic, bad xor, missing `0D`, cmd ≠ 0x0000, payload not `80 01`.

- [ ] **Step 1: Write the failing tests** (vectors computed by `re/tools/setwifi.py`, which matched the vendor capture byte for byte):

```kotlin
@Test fun encodesAscii() = assertEquals(
  "8686002d000100280001074f43432d6c6162096861736c6f31323334113139322e3136382e302e35303a38383832003c780d",
  ZiotSetupFrame.encode("OCC-lab", "haslo1234", "192.168.0.50:8882", 60).toHex())
@Test fun encodesVendorServer() = assertEquals(
  "86860036000100310001094d79486f6d654e65740e74616a6e652d6861736c6f2d3939137369672e6770733535352e6e65743a38383832003c050d",
  ZiotSetupFrame.encode("MyHomeNet", "tajne-haslo-99", "sig.gps555.net:8882", 60).toHex())
@Test fun encodesUtf8ByteLengths() = assertEquals(
  "868600300001002b000107c5bbc3b3c582770f7a61c5bcc3b3c582c48767c499c59b0e31302e34322e302e313a38383832003c750d",
  ZiotSetupFrame.encode("Żółw", "zażółćgęś", "10.42.0.1:8882", 60).toHex())
@Test fun decodesUid() = assertEquals("880012345678",
  ZiotSetupFrame.decodeUid("86860015000000108001000c383830303132333435363738800d".hexToBytes()))
@Test fun rejectsBadXor() { assertThrows(ZiotProtocolException::class.java) {
  ZiotSetupFrame.decodeUid("86860015000000108001000c383830303132333435363738810d".hexToBytes()) } }
@Test fun rejectsWrongMagic() { assertThrows(ZiotProtocolException::class.java) {
  ZiotSetupFrame.decodeUid("87860015000000108001000c383830303132333435363738800d".hexToBytes()) } }
@Test fun rejectsTruncated() { assertThrows(ZiotProtocolException::class.java) {
  ZiotSetupFrame.decodeUid("8686001500000010800100".hexToBytes()) } }
```
(`toHex`/`hexToBytes` are test-local helpers.)

- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests '*ZiotSetupFrameTest'` — Expected: FAIL (unresolved reference).
- [ ] **Step 3:** Implement `ZiotSetupFrame` (XOR over every byte from `86 86` through the end of the payload; reply may arrive with trailing bytes — parse the first frame).
- [ ] **Step 4:** Re-run — Expected: 7 passed.
- [ ] **Step 5:** Commit `feat(protocol): Z-IOT setup frame`.

### Task 3: Camera family detection

**Files:**
- Create: `app/src/main/java/app/openchinacam/driver/CameraFamily.kt`
- Test: `app/src/test/java/app/openchinacam/driver/CameraFamilyTest.kt`

**Interfaces:**
- Produces: `enum class CameraFamily(val displayName: String, val supported: Boolean, val defaultShape: CameraShape) { ZIOT("Z-IOT CAM", true, BULB), V380("V380", false, CUBE), ICSEE("iCSee", false, PTZ), YOOSEE("Yoosee", false, DOME), CAMHI("CamHi", false, PTZ) }`; `enum class CameraShape { BULB, DOME, PTZ, BULLET, CUBE }`; `fun detectFamily(ssid: String): CameraFamily?`

- [ ] **Step 1: Failing tests:** `ZIOTA_880012345678`→ZIOT; `MV10000001`→V380; `robot_A1B2C3`, `beward_12ab`→ICSEE; `GW_AP_5532`→YOOSEE; `IPCAM-7781`→CAMHI; `MyHomeNet`, `ZIOT`, `ziota_1` (lower case), `""`→null. Prefixes are case-sensitive except none. *[plan call: case-sensitive, as the APs broadcast them]*
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement as an ordered prefix table. **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat(driver): detect camera family from AP name`.

### Task 4: Driver interface + Z-IOT driver

**Files:**
- Create: `app/src/main/java/app/openchinacam/driver/CameraDriver.kt`, `app/src/main/java/app/openchinacam/driver/ZiotDriver.kt`
- Test: `app/src/test/java/app/openchinacam/driver/ZiotDriverTest.kt`

**Interfaces:**
- Consumes: `ZiotSetupFrame` (Task 2), `CameraFamily` (Task 3), `SetupInput` (Task 5).
- Produces:
  - `data class SetupRequest(val ssid: String, val password: String, val server: ServerAddress, val tzMinutes: Int)`
  - `sealed interface SetupResult { data class Accepted(val uid: String) : SetupResult; data class Failure(val reason: FailureReason) : SetupResult }`
  - `enum class FailureReason { NO_CONNECTION, NO_REPLY, BAD_REPLY }`
  - `interface CameraDriver { val family: CameraFamily; suspend fun configure(socketFactory: javax.net.SocketFactory, request: SetupRequest): SetupResult }`
  - `class ZiotDriver(private val host: String = "192.168.1.1", private val port: Int = 8266, private val timeoutMs: Int = 5000) : CameraDriver`
  - `fun driverFor(family: CameraFamily): CameraDriver?` (ZIOT → `ZiotDriver()`, others → null)

- [ ] **Step 1: Failing tests** with a fake camera: a JVM `ServerSocket(0)` on 127.0.0.1, driver built with `ZiotDriver("127.0.0.1", port, timeoutMs = 500)`, `SocketFactory.getDefault()`:
  - `acceptedReturnsUid`: fake reads the request, asserts it equals `ZiotSetupFrame.encode("OCC-lab","haslo1234","192.168.0.50:8882",60)`, replies the capture reply → `Accepted("880012345678")`.
  - `silentCameraTimesOut`: fake accepts and never writes → `Failure(NO_REPLY)` within < 2 s.
  - `refusedIsNoConnection`: closed port → `Failure(NO_CONNECTION)`.
  - `garbageIsBadReply`: fake replies `"HTTP/1.1 200 OK\r\n\r\n"` → `Failure(BAD_REPLY)`.
  - `replyInTwoChunks`: fake writes the reply in two writes 100 ms apart → `Accepted`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement with blocking socket on `Dispatchers.IO`, `soTimeout = timeoutMs`, connect timeout = timeoutMs, read until a full frame (length from header) or timeout. **Step 4:** Run → 5 passed.
- [ ] **Step 5:** Commit `feat(driver): Z-IOT driver over TCP`.

### Task 5: Input validation (network, password, server)

**Files:**
- Create: `app/src/main/java/app/openchinacam/setup/SetupInput.kt`
- Test: `app/src/test/java/app/openchinacam/setup/SetupInputTest.kt`

**Interfaces:**
- Produces: `data class ServerAddress(val host: String, val port: Int) { override fun toString() = "$host:$port" }`; `sealed interface Parsed<out T> { data class Ok<T>(val value: T): Parsed<T>; data class Invalid(val reason: InputError): Parsed<Nothing> }`; `enum class InputError { SSID_TOO_LONG, PASSWORD_TOO_SHORT, PASSWORD_TOO_LONG, SERVER_EMPTY, SERVER_NO_PORT, SERVER_BAD_PORT, SERVER_HAS_SPACES, SERVER_TOO_LONG }`; `fun parseServer(text: String): Parsed<ServerAddress>`; `fun checkSsid(ssid: String): InputError?`; `fun checkPassword(pw: String): InputError?` (byte lengths); `val VENDOR_SERVER = ServerAddress("sig.gps555.net", 8882)`.

- [ ] **Step 1: Failing tests:** `"192.168.0.50:8882"`→Ok; `"  192.168.0.50:8882 "` → Ok (trimmed); `"cam.local:9000"`→Ok; `"192.168.0.50"`→SERVER_NO_PORT; `":8882"`→SERVER_EMPTY; `"a:0"`,`"a:70000"`,`"a:x"`→SERVER_BAD_PORT; `"my server:8882"`→SERVER_HAS_SPACES; 256-byte host→SERVER_TOO_LONG; `"[fe80::1]:8882"`→`Invalid` (any reason; IPv6 out of scope *[plan call]*). Password `"1234567"`→PASSWORD_TOO_SHORT, 64 ASCII→PASSWORD_TOO_LONG, `"zażółćgęś"` (15 bytes)→null; SSID of 33 bytes→SSID_TOO_LONG, `"Żółw"`→null.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implement (split on last `:`). **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat(setup): validate network, password and server`.

### Task 6: Camera store with undo

**Files:**
- Create: `app/src/main/java/app/openchinacam/data/CameraRecord.kt`, `app/src/main/java/app/openchinacam/data/CameraRepository.kt`
- Test: `app/src/test/java/app/openchinacam/data/CameraRepositoryTest.kt`

**Interfaces:**
- Produces: `@Serializable data class CameraRecord(val uid: String, val name: String, val family: CameraFamily, val shape: CameraShape, val ssid: String, val server: String, val configuredAtEpochMs: Long, val apName: String)` (no password, ever); `class CameraRepository(file: java.io.File, scope: CoroutineScope) { val cameras: Flow<List<CameraRecord>>; suspend fun upsert(r: CameraRecord); suspend fun remove(uid: String): CameraRecord?; suspend fun restore(r: CameraRecord) }` — list ordered newest `configuredAtEpochMs` first; `upsert` replaces by `uid`. DataStore with a JSON `Serializer<List<CameraRecord>>`.

- [ ] **Step 1: Failing tests** (temp file, `TestScope`): upsert two → newest first; upsert same uid with new name → one record; `remove` returns the record and list shrinks; `restore` puts it back at its date position; `restore` of a uid already present (re-added meanwhile) → still one record (newer wins); new repository on the same file sees the data (persistence); corrupted file → empty list, no crash.
- [ ] **Step 2–4:** FAIL → implement → PASS.
- [ ] **Step 5:** Commit `feat(data): camera list with undoable remove`.

### Task 7: Wi-Fi platform layer

**Files:**
- Create: `app/src/main/java/app/openchinacam/platform/NearbyNetwork.kt`, `.../platform/WifiScanner.kt`, `.../platform/CameraApConnector.kt`
- Test: `app/src/test/java/app/openchinacam/platform/NearbyNetworkTest.kt`, `app/src/test/java/app/openchinacam/platform/CameraApConnectorTest.kt` (Robolectric)

**Interfaces:**
- Produces:
  - `data class NearbyNetwork(val ssid: String, val frequencyMhz: Int, val secured: Boolean, val wpa2: Boolean, val levelDbm: Int) { val is24GHz: Boolean get() = frequencyMhz in 2400..2500; val family: CameraFamily? get() = detectFamily(ssid) }`
  - `fun toNearbyNetwork(ssid: String, frequencyMhz: Int, capabilities: String, levelDbm: Int): NearbyNetwork?` (null for blank SSID; `wpa2` = capabilities contains `WPA2` or `RSN` and not only `SAE`)
  - `enum class ScanProblem { NO_PERMISSION, WIFI_OFF, THROTTLED }`; `class WifiScanner(context: Context) { fun scan(): Flow<ScanState> }` with `sealed interface ScanState { data class Results(val networks: List<NearbyNetwork>): ScanState; data class Problem(val problem: ScanProblem): ScanState }` — strongest per SSID, deduplicated.
  - `class CameraApConnector(private val connectivity: ConnectivityManager) { suspend fun <T> withCameraNetwork(apSsid: String, timeoutMs: Long = 30_000, block: suspend (javax.net.SocketFactory) -> T): T? }` — requests the open AP via `WifiNetworkSpecifier`, runs `block` with `network.socketFactory`, and **always** calls `unregisterNetworkCallback` in `finally`; returns null if the user declines or the AP is not reached in time.
- [ ] **Step 1: Failing tests:** `toNearbyNetwork("MyHomeNet", 2437, "[WPA2-PSK-CCMP][ESS]", -48)` → is24GHz, wpa2; `("MyHomeNet-5G", 5180, ...)` → !is24GHz; `("", 2412, ...)` → null; `("ZIOTA_880012345678", 2462, "[ESS]", -40)` → !secured, family ZIOT. Robolectric `CameraApConnectorTest`: with `ShadowConnectivityManager`, callback unregistered after (a) block returns, (b) block throws, (c) timeout, (d) `onUnavailable`.
- [ ] **Step 2–4:** FAIL → implement → PASS. Scanning on device verified in Task 12.
- [ ] **Step 5:** Commit `feat(platform): scan Wi-Fi and join camera AP`.

### Task 8: Theme

**Files:**
- Create: `app/src/main/java/app/openchinacam/ui/theme/{Color.kt,Type.kt,Shape.kt,Theme.kt,Tokens.kt}`, `app/src/main/res/font/roboto_flex.ttf`, `app/src/main/res/drawable/sym_*.xml` (tune, close, arrow_back, wifi, cloud, public, info, send, visibility, visibility_off, restart_alt, more_vert, delete, videocam, dns)
- Test: `app/src/test/java/app/openchinacam/ui/theme/ThemeContrastTest.kt`

**Interfaces:**
- Produces: `@Composable fun OccTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit)`; `object OccTokens { val ink3: Color @Composable get; val coneAmber = Color(0xFFF0A03C) }` via `LocalOccTokens`; `MaterialTheme.typography` slots: displayLarge=display, headlineMedium=headline, titleLarge=title, bodyLarge=body, bodyMedium=secondary, labelMedium=label, labelLarge=button (16/20 w700 wdth112); `Dimens.margin = 24.dp`.
- [ ] **Step 1: Failing test:** for both schemes, contrast ≥ 4.5 for onSurface/surface, onSurfaceVariant/surface, onPrimaryContainer/primaryContainer, ink3/surface (dark `#958A7B` on `#14110E`), and **no slot equals a baseline M3 purple** (`0xFF6750A4`, `0xFFEADDFF`, `0xFFD0BCFF`): iterate all `ColorScheme` properties via `copy` reflection-free list.
- [ ] **Step 2:** FAIL. **Step 3:** Values verbatim from DIRECTION.md "Tokens"; fonts with `FontVariation.Settings(weight, width)` per style (one `Font` per used weight/width); `dynamicColor` not used. **Step 4:** PASS.
- [ ] **Step 5:** `python3 ~/.claude/skills/app-designer/scripts/compose_scan.py .` → no FAIL. Commit `feat(ui): OpenChinaCam theme`.

### Task 9: Camera art (the five silhouettes + cone)

**Files:**
- Create: `app/src/main/java/app/openchinacam/ui/art/ConeGeometry.kt`, `.../ui/art/CameraArt.kt`
- Test: `app/src/test/java/app/openchinacam/ui/art/ConeGeometryTest.kt`

**Interfaces:**
- Produces: `fun cone(apex: Offset, tiltDeg: Float, length: Float, halfAngleDeg: Float = 28f): ConeShape` (`data class ConeShape(val apex: Offset, val left: Offset, val right: Offset, val baseCenter: Offset)`); `enum class LightState { OFF, HALF, ON }`; `@Composable fun CameraArt(shape: CameraShape, light: LightState, modifier: Modifier = Modifier, panDeg: Float = 0f, searching: Boolean = false, mono: Color? = null, coneLength: Dp = 300.dp)`.
- [ ] **Step 1: Failing tests:** `cone(Offset(120f,122f), 0f, 100f)` → baseCenter (120,222), left.x ≈ 120 − 53.17, right.x ≈ 120 + 53.17 (tan 28°·100); tilt 78° → baseCenter.y − apex.y ≈ 20.79, baseCenter.x − apex.x ≈ 97.81.
- [ ] **Step 2–4:** FAIL → implement → PASS. Port each body from `lamp()` in `design/mockup.html` (same 240×300 viewBox coordinates, scaled to the canvas; bulb, dome, ptz, bullet, cube, lens); glow = radial gradient r=190 units, cone = linear gradient 0.5→0.16 (at 55%)→0 (at 90%) of `#F0A03C`; pan shifts the lens by `pan·0.55` units and tilts the cone by `atan2(3·lx, 168)`; fixed shapes (dome pan ×0.6, bullet/cube) as in `lamp()`. Lamp body colours from the light/dark lamp palettes in `mockup.html` (`--l-*`). `mono` draws everything in that colour with the lens cut in `surface`.
- [ ] **Step 5:** Previews for all shapes × {OFF, ON}, mono row; commit `feat(ui): camera art`.

### Task 10: Camera list + detail + empty + undo

**Files:**
- Create: `app/src/main/java/app/openchinacam/ui/cameras/{CamerasViewModel.kt,CamerasScreen.kt,CameraDetailScreen.kt}`, `app/src/main/java/app/openchinacam/{AppContainer.kt,Nav.kt}`; strings in `values/strings.xml`
- Test: `app/src/test/java/app/openchinacam/ui/cameras/CamerasViewModelTest.kt`

**Interfaces:**
- Consumes: `CameraRepository` (Task 6), `CameraArt` (Task 9), `OccTheme` (Task 8).
- Produces: routes `@Serializable object CamerasRoute`, `@Serializable data class CameraDetailRoute(val uid: String)`, `@Serializable object SetupRoute`; `class CamerasViewModel(repo: CameraRepository, defaultServer: Flow<ServerAddress>) { val state: StateFlow<CamerasState>; fun remove(uid: String); fun undoRemove() }`; `data class CamerasState(val cameras: List<CameraRecord>, val defaultServer: ServerAddress, val lastRemoved: CameraRecord?)`. Default server stored in DataStore preferences key `default_server`; initially absent *[plan call]*: the server step then pre-selects "Inny adres", and the first successful setup with MINE/OTHER saves its address as the default. The list header shows "domyślny serwer …" only when it is set.
- [ ] **Step 1: Failing VM tests:** remove → `lastRemoved` set and list shrinks; `undoRemove` → restored, `lastRemoved` null; remove A then remove B → undo restores only B (A stays deleted); row subtitle helper `fun rowSubtitle(r, default): String` → family shape label only, plus "· chmura producenta" when `server == VENDOR_SERVER`, plus "· serwer X" when different from default.
- [ ] **Step 2–4:** FAIL → implement → PASS.
- [ ] **Step 5:** Screens to match frames `01-kamery`, `06-garaz`, `07-kamery-jasny`, `08-pusto` (copy from DIRECTION.md "Content", revision 2): hero = newest camera's `CameraArt` lit, cone spilling over the first row; rows = 44dp mono glyph + title + date + subtitle; settings icon (opens nothing yet — *not designed*, hidden until Settings exists *[plan call]*); detail path Kamera → Wi-Fi → serwer, ⋮ menu "Usuń z listy"; snackbar "Usunięto „{name}”. Kamera dalej działa." + "Cofnij"; empty state = unlit bulb + row of four glyphs + copy. Predictive back on. Commit `feat(ui): camera list and detail`.

### Task 11: Setup flow

**Files:**
- Create: `app/src/main/java/app/openchinacam/ui/setup/{SetupState.kt,SetupViewModel.kt,FindStep.kt,NetworkStep.kt,ServerStep.kt,SendStep.kt,DoneStep.kt,SetupScreen.kt}`
- Test: `app/src/test/java/app/openchinacam/ui/setup/SetupViewModelTest.kt`

**Interfaces:**
- Consumes: `WifiScanner`, `CameraApConnector` (Task 7), `driverFor` (Task 4), `parseServer`/`checkPassword`/`checkSsid` (Task 5), `CameraRepository.upsert` (Task 6).
- Produces: `enum class Step { FIND, NETWORK, SERVER, SEND, DONE }`; `data class SetupState(step, scan: ScanState?, selectedAp: NearbyNetwork?, targets: List<NearbyNetwork>, selectedTarget: NearbyNetwork?, password: String, serverChoice: ServerChoice, otherServerText: String, inputError: InputError?, sending: Boolean, result: SetupResult?, name: String, shape: CameraShape)`; `enum class ServerChoice { MINE, OTHER, VENDOR }`; VM actions `selectAp`, `next`, `back`, `selectTarget`, `setPassword`, `chooseServer`, `setOtherServer`, `send`, `setName`, `setShape`, `save`. Password lives only in VM memory (not `SavedStateHandle`). *[plan call]*
- [ ] **Step 1: Failing VM tests** (fakes for scanner/connector/driver/repo):
  - FIND: unsupported AP (`robot_…`) cannot be selected; `Problem(NO_PERMISSION)` / `WIFI_OFF` / `THROTTLED` exposed as-is.
  - NETWORK: `next` blocked with `PASSWORD_TOO_SHORT` for 7 chars; 5 GHz targets not selectable.
  - SERVER: MINE uses default; OTHER with `"192.168.0.50"` → `SERVER_NO_PORT`; VENDOR → `VENDOR_SERVER`.
  - SEND: fake driver `Accepted("880012345678")` → step DONE, `shape` preselected = `family.defaultShape`; `Failure(NO_REPLY)` → stays SEND with result for the error text; connector returning null (user declined Android's Wi-Fi prompt) → `Failure(NO_CONNECTION)`; the fake connector records that the network was released in every case.
  - DONE: `save` upserts `CameraRecord(uid, name.trim(), family, shape, ssid, server.toString(), now, apSsid)`; empty name → default "Kamera {last 4 of uid}". 
- [ ] **Step 2–4:** FAIL → implement → PASS.
- [ ] **Step 5:** Screens to match `02-reset`, `03-siec`, `04-serwer`, `05a/05b/05c`, `07-05c-nazwa` (progress 4 segments, step label "Krok n z 4", headline 30, radio rows, pinned 56dp go button, scrolling middle with 24dp bottom fade, small-phone rules from mockup `@container (max-height: 700px)` → `BoxWithConstraints` height < 700dp hides the same elements). Location permission asked in context on FIND with one sentence why, before the system dialog.
- [ ] **Step 6: Signature** on SEND→reply: `Animatable` pan −25° → +25° → 0 with `spring(0.7f, Spring.StiffnessLow)` (bulb and PTZ only; fixed shapes skip the pan), cone alpha with `spring(1f, StiffnessHigh)` starting 200 ms into the pan, `HapticFeedbackConstants.CONFIRM` (API 30+, fallback `LONG_PRESS`); on failure one 3-step shake and `REJECT`. Reduced motion (`ANIMATOR_DURATION_SCALE == 0`): no pan, cone cross-fade 150 ms, haptic kept.
- [ ] **Step 7:** Commit `feat(ui): setup flow with the lamp signature`.

### Task 12: Screenshots against the mockups, device test, icon

**Files:**
- Create: `app/src/test/java/app/openchinacam/ui/ScreenshotTest.kt` (Roborazzi + Robolectric, `@Config(qualifiers = "w411dp-h914dp-xxhdpi")` and `"w360dp-h640dp"`), `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`, `.../drawable/ic_launcher_foreground.xml`, `.../drawable/ic_launcher_monochrome.xml`, `.../values/ic_launcher_background.xml` (`#14110E`)
- [ ] **Step 1:** Record screenshots of every screen state from the mockup set, dark + light, both sizes: `./gradlew :app:recordRoborazziDebug`.
- [ ] **Step 2:** Pair each with its mockup: `node ~/.claude/skills/app-designer/scripts/pair.mjs --out design/shots/compare-<name>.png design/shots/g4/<frame>.png app/build/outputs/roborazzi/<name>.png`; fix or note every visible difference.
- [ ] **Step 3:** Launcher icon = the lens type of `lamp()` (lit, mount in ink-2 `#8A7E71`), monochrome = lens ring + cone at 38% alpha + cord, per `design/shots/g4/11-icon-circle.png` / `14-icon-themed.png`.
- [ ] **Step 4: On the real camera** (lab from `re/NOTES.md`): laptop hotspot OCC-lab, `re/tools/fakesig.py --ip 10.42.0.1` running, `sudo sh re/redirect.sh on`; factory-reset the W12; install `./gradlew :app:installDebug`; in the app: find → ZIOTA_… → OCC-lab + password → Inny adres `10.42.0.1:8882` → send. Expected: lamp lights, `fakesig.py` logs `camera connected from ('10.42.0.x', …)` and frames arrive; phone is back on OCC-lab afterwards (`adb shell dumpsys wifi | grep mWifiInfo`).
- [ ] **Step 5:** `./gradlew :app:testDebugUnitTest :app:lintDebug` green, `compose_scan.py` no FAIL. Commit `test: screenshots, icon, device-verified setup`.

---

## Not in this plan (designed as "not designed" in DIRECTION.md)
Settings screen (default server editor, about), dedicated error screens beyond the SEND failure text, live view / PTZ / light / talk (protocol known: `re/PROTOCOL.md` §2–4), drivers for V380/iCSee/Yoosee/CamHi (need their own reverse-engineering), English locale, large-screen layouts.
