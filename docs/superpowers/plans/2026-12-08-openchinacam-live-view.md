# OpenChinaCam — live view (phone as camera server) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** While the live screen is open, the app itself is the camera's server. The camera registers to the phone, the app shows its picture and plays its sound, and the user can turn the camera, switch night vision and the bulb light, and talk through the camera's speaker. No cloud, no laptop.

**Architecture:** Three layers, the same split as setup:
- **Pure-Kotlin protocol code**, JVM-tested against bytes produced by the verified `re/tools/fakesig.py`: the signalling frame codec, the RTP/JPEG reassembler and G.711.
- **A socket server**, `ZiotCameraServer`, that does what `fakesig.py` does. It is tested on loopback with a fake camera.
- **Thin Android parts and the UI.** The Android parts are AudioTrack, AudioRecord and the phone's Wi-Fi IPv4. A `LiveViewModel` state machine drives a Compose `LiveScreen` built from the approved mockup.

Setup gains a "Ten telefon" server choice.

**Tech Stack:** Unchanged from `docs/superpowers/plans/2026-12-07-openchinacam-setup.md`: Kotlin 2.2.20, Compose BOM 2025.12.00, Material 3, Navigation 2.9.2, Coroutines 1.9.0, JUnit 4, Robolectric 4.17, Roborazzi 1.77.0. Only `java.net` sockets; **no new dependencies**.

**Spec:**
- Protocol: `re/PROTOCOL.md`. Executable reference: `re/tools/fakesig.py` (the same server in Python, verified on the W12).
- Design (approved 2026-12-08):
  - `design/DIRECTION.md` "Revision 3";
  - `design/live.html` (frames 09–14, the source of every size and colour);
  - `design/board-live.html`, including its "Decyzje dla Ciebie" table;
  - `design/CRITIQUE.md` "Live view" (the r5 post-done fixes are part of the design).
  - The renders `design/shots/live-r5*` are gitignored because they contain real camera footage. Regenerate them with `node ~/.claude/skills/app-designer/scripts/shoot.mjs design/live.html --out design/shots/live-r5` (small: add `--width 360 --height 640 --nav3`).
- Technical calls not in the spec are this plan's and are marked *[plan call]*.

## Global Constraints

- Ports: TCP **8882** (signalling), TCP **8885** (media/talk), UDP **10000** (RTP in). Bind `0.0.0.0`. The server runs only while the live screen is STARTED. *[plan call]*
- Signalling frame: `86 86 | cmd u16be | len u16be (=12+len(data)) | seq u16be | 00 0C | UID[12] ascii | data | xor u8 | 0D`, where xor covers every byte before it. On a bad xor or a missing `0D`, drop 2 bytes and search for the next `86 86`.
- Registration reply 0x8000 data:
  - `ack seq u16be | relay ip[20] | 554 u16 | 10000 u16 | stun ip[32] | 13478 u16 | media ip[32] | 8885 u16`;
  - IP strings are zero-padded ASCII, and all three IPs are the **phone's address on the socket the camera connected to** (`socket.localAddress`).
- Server replies:
  - 0x0001 on port 8882: 0x8000;
  - 0x0021: 0x8021 `u32be unix seconds`;
  - 0x13xx: nothing;
  - every other camera frame: 0x8001 `ack seq u16 | acked cmd u16 | 00`.
- Stream start: 2 s after registration, send 0x8005 with the token `a1e47b2cd5a90cbe31f7` (ASCII), then 0x8301 op 13 0.5 s later. Every 5 s, send 0x8002 with the same token. Stop the stream with op 14 when the screen stops.
- Control 0x8301 data is `op u8 | arg len u16be | arg`. **Always include the length.**
  - PTZ ops: up `0e`, down `0f`, left `10`, right `11`. Send stop `12` on release.
  - Night vision: op `07` with `'1'`/`'0'`. Bulb light: op `15` with `'1'`/`'0'`. JPEG quality: op `16` with `'0'`, sent once after start.
  - The camera's 0x0004 state (`count u8, (id u16be, value u16be)×n`) is the truth for the toggles: id `05` = night, id `08` = light.
- Video:
  - RTP PT 26 carries a whole JFIF file across fragments.
  - Payload layout: `type-specific u8 | fragment offset u24be | type u8 | Q u8 | width/8 u8 | height/8 u8`.
  - When Q ≥ 128 and the offset is 0, skip a quantisation-table header (`mbz u8, precision u8, length u16be` + `length` bytes).
  - A new RTP timestamp starts a new frame; the marker bit ends it.
  - Emit only data that starts with `FF D8`.
- Audio in: RTP PT 0, µ-law, 8 kHz mono. Talk out: 0x8500 **on the 8885 connection** with data `08 | 80 88 | seq u16 | ts u32 (+320 per packet) | SSRC 0x00BC614E | 320 A-law bytes`. Pad short chunks with `D5` and send one packet every 40 ms.
- The app opens no connection of its own anywhere. It only accepts connections, apart from the existing setup frame to `192.168.1.1:8266`.
- Copy is Polish and lives in `strings.xml`, exactly as in `design/live.html`. Use the real ellipsis "…", never "...".
- Amber `#F0A03C` appears on this screen **only** on the Światło toggle when ON. The lens-hub dot is `#8A7F70`. The light-theme hub is `#3A322B`. Disabled controls are at 38%.
- Never commit camera footage. Test images are generated in code.

## Review Focus

1. **The camera reconnects while the screen is open** (reboot, Wi-Fi drop): the new socket replaces the old one, the old one is closed, the stream restarts and no command goes into a dead socket. Tested in Task 3.
2. **Leaving the screen mid-move or mid-talk:**
   - The server must send PTZ stop and stream stop, then close all three sockets.
   - Ports are free again for the next open.
   - The mic is released.
   - Tested in Task 3 (port rebind) and Task 4 (stop sends 12 and 14).
3. **Garbage on the ports:** a non-camera client, half frames, a bad xor, a zero-length frame, an RTP packet under 12 bytes or with a wrong version, fragments out of order or missing. The app must never crash, never leak memory, and must drop incomplete frames. Tested in Tasks 1, 2 and 3.
4. **The phone changed IP or is off Wi-Fi:**
   - After 20 s without a camera, show screen 11 with both addresses.
   - When there is no Wi-Fi IPv4, the "Ten telefon" option is disabled with a reason, never a crash or an empty address.
   - Tested in Tasks 4 and 7.
5. **Microphone permission denied** (once, or forever): holding the talk button asks for it, and a denial leaves the rest of the screen working and shows a snackbar. Tested in Task 4 (`micDenied`); the request is wired in Task 6.

---

### Task 1: Signalling frame codec

**Files:**
- Create: `app/src/main/java/app/openchinacam/protocol/ziot/ZiotSignal.kt`
- Test: `app/src/test/java/app/openchinacam/protocol/ziot/ZiotSignalTest.kt`

**Interfaces:**
- Produces:
  - `data class SignalFrame(val cmd: Int, val seq: Int, val uid: String, val data: ByteArray)`
  - `fun encodeSignal(f: SignalFrame): ByteArray`
  - `class SignalParser { fun feed(bytes: ByteArray, n: Int = bytes.size): List<SignalFrame> }`: stateful, keeps the tail and caps the buffer at 64 KiB (drops on overflow).
  - `object Ziot` with:
    - `fun registerReply(ackSeq: Int, ip: String): ByteArray` (data only);
    - `fun ack(ackSeq: Int, cmd: Int): ByteArray`;
    - `fun time(unixSec: Long): ByteArray`;
    - `fun control(op: Int, arg: String = ""): ByteArray`;
    - `fun parseState(data: ByteArray): Map<Int, Int>`;
    - the constants `TOKEN`, `OP_START=0x13`, `OP_STOP=0x14`, `OP_UP=0x0e`, `OP_DOWN=0x0f`, `OP_LEFT=0x10`, `OP_RIGHT=0x11`, `OP_PTZ_STOP=0x12`, `OP_NIGHT=0x07`, `OP_LIGHT=0x15`, `OP_QUALITY=0x16`, `ID_NIGHT=5`, `ID_LIGHT=8`, `ID_STREAM=3`.

- [ ] **Step 1: Write failing tests.** The vectors come from `fakesig.build`, with UID `880012345678`:
  - time, seq 2, 1765230000: `8686802100100002000c383830303132333435363738693745b01c0d`
  - ack, seq 3, of seq 7, cmd 0x0004: `8686800100110003000c3838303031323334353637380007000400940d`
  - light on, seq 4: `8686830100100004000c38383030313233343536373815000131b70d`
  - up, seq 5: `86868301000f0005000c3838303031323334353637380e0000820d`
  - registration reply for `192.168.0.23`, seq 2, ack 1: the frame is **118 bytes** and its xor byte is `0xE9`.
  - `parseState(hex 03000500010008000000030002)` == `{5:1, 8:0, 3:2}`. A truncated state yields only the complete pairs.

  Parser tests:
  - two frames concatenated, then fed split at every byte offset, give the same two frames;
  - leading garbage plus a frame with a bad xor followed by a good frame gives only the good frame;
  - 70 KiB of zeros gives no frames, no exception, and then a good frame still parses.
- [ ] **Step 2:** Run `./gradlew :app:testDebugUnitTest --tests '*ZiotSignalTest'`. Expected: FAIL (unresolved reference).
- [ ] **Step 3:** Implement. Port the Python `build`/`parse` semantics exactly; a length field over 4096 counts as a resync.
- [ ] **Step 4:** Run the same command. Expected: PASS.
- [ ] **Step 5:** Commit `feat(protocol): Z-IOT signalling frame codec`.

### Task 2: Media decoding (RTP/JPEG, G.711)

**Files:**
- Create: `app/src/main/java/app/openchinacam/protocol/ziot/RtpMedia.kt`, `app/src/main/java/app/openchinacam/media/G711.kt`
- Test: `app/src/test/java/app/openchinacam/protocol/ziot/RtpMediaTest.kt`, `app/src/test/java/app/openchinacam/media/G711Test.kt`

**Interfaces:**
- Produces:
  - `sealed interface RtpOut { class Jpeg(val bytes: ByteArray) : RtpOut; class Audio(val ulaw: ByteArray) : RtpOut }`
  - `class RtpAssembler { fun push(packet: ByteArray, n: Int): RtpOut? }`
  - `object G711 { fun ulawToPcm(b: Int): Short; fun pcmToAlaw(s: Int): Int; fun alawFrame(pcm: ShortArray, from: Int): ByteArray /* 320 bytes, D5-padded */ }`
  - `fun talkPacket(seq: Int, ts: Long, alaw: ByteArray): ByteArray`: the 0x8500 data, i.e. `08` + RTP header + payload.

- [ ] **Step 1: Write failing tests.**
  - A JFIF test image (`FF D8 … FF D9`, 3000 bytes) is split into three PT 26 fragments with offsets 0, 1400 and 2800. The first fragment has Q=255 and a 4+128-byte table header; the marker is set on the last one. Pushing the fragments in order gives one `Jpeg` equal to the original. Pushing them out of order (2800, 0, 1400) also works, because fragments are keyed by offset.
  - A missing middle fragment gives no output, and the next frame (new timestamp) still decodes.
  - Data that does not start with `FF D8` gives null.
  - A PT 0 packet gives `Audio` with the payload.
  - An 11-byte packet or version ≠ 2 gives null.
  - G.711:
    - `ulawToPcm(0xFF)==0`, `ulawToPcm(0x00)==-32124`, `ulawToPcm(0x80)==32124`;
    - `pcmToAlaw` of `0, 1000, -1000, 32767, -32768` == `D5, FA, 7A, AA, 2A` (from `fakesig.alaw_encode`);
    - `alawFrame` on 100 samples gives 320 bytes ending in `D5`.
  - `talkPacket(1, 0, ByteArray(320))` starts with `08 80 88 00 01 00 00 00 00 00 BC 61 4E` and is 333 bytes long.
- [ ] **Step 2:** Run the tests. Expected: FAIL.
- [ ] **Step 3:** Implement.
  - The JPEG path is a port of `fakesig.Media.datagram_received`.
  - Cap a frame at 256 KiB and drop it beyond that.
  - µ-law decoding is the standard G.711 formula (bias 0x84).
- [ ] **Step 4:** Run the tests. Expected: PASS.
- [ ] **Step 5:** Commit `feat(media): RTP JPEG reassembly and G.711`.

### Task 3: `ZiotCameraServer`, the camera's server on the phone

**Files:**
- Create: `app/src/main/java/app/openchinacam/live/ZiotCameraServer.kt`
- Test: `app/src/test/java/app/openchinacam/live/ZiotCameraServerTest.kt`, which uses a test `FakeCamera` that is a real client on loopback.

**Interfaces:**
- Consumes: Tasks 1 and 2.
- Produces:
  - `interface CameraLink`, which Task 4 fakes:
    - `val events: Flow<LinkEvent>`;
    - `fun start(scope: CoroutineScope)`;
    - `suspend fun stop()`;
    - `fun control(op: Int, arg: String = "")`;
    - `fun talk(alaw: ByteArray)`: a no-op if there is no 8885 session.
  - `sealed interface LinkEvent`:
    - `Registered(uid: String)`;
    - `Disconnected`;
    - `Frame(jpeg: ByteArray)`;
    - `Audio(ulaw: ByteArray)`;
    - `State(values: Map<Int, Int>)`.
  - `class ZiotCameraServer(val uid: String, ports: Ports = Ports(), clock: () -> Long = { System.currentTimeMillis() / 1000 }) : CameraLink` and `data class Ports(val signal: Int = 8882, val media: Int = 8885, val rtp: Int = 10000)`. Tests pass 0 for ephemeral ports and read `boundPorts`.
- Behaviour follows `fakesig.Session` and `Server`. *[plan call]*
  - Frames from **other UIDs** get acks and time replies but no stream start, and their media is ignored. Media is matched by the sender's IP being the registered camera's IP.
  - When a session on a port reconnects, the old socket is closed.
  - Commands use a single writer coroutine per session, so writes never interleave. `events` is a `MutableSharedFlow` with `extraBufferCapacity = 8` and `DROP_OLDEST`, so slow UI drops frames instead of buffering them.

- [ ] **Step 1: Write failing tests.** Each test runs with a 5 s timeout and real sockets on 127.0.0.1.
  - The fake camera connects to signal and sends 0x0001. It receives 0x8000, whose relay IP is `127.0.0.1` and whose RTP port is the bound port. The server emits `Registered("880012345678")`.
  - Within 3 s of registration, the camera receives 0x8005 (TOKEN), then 0x8301 `13 0000`, then `16 0001 30`.
  - The camera sends 0x0021 and receives 0x8021 with `clock()`. It sends 0x0004 `{5:1}` and gets an 0x8001 ack, and the server emits `State({5:1})`.
  - The camera sends three RTP fragments over UDP from 127.0.0.1, and the server emits `Frame` with the exact bytes.
  - `control(OP_LIGHT, "1")` makes the camera receive data `15 0001 31`.
  - The camera connects to 8885, and `talk(320 bytes)` makes it receive cmd 0x8500 of 333 bytes.
  - Reconnect: a second signal socket gets 0x8000, the first socket is closed by the server, and `control` reaches only the second one.
  - `stop()` sends `14` then closes everything. A new server on the same ports binds without `BindException`.
  - Garbage (random 10 KiB over TCP, then close) produces no event, and the server stays up.
- [ ] **Step 2:** Run `./gradlew :app:testDebugUnitTest --tests '*ZiotCameraServerTest'`. Expected: FAIL.
- [ ] **Step 3:** Implement on `Dispatchers.IO`:
  - `ServerSocket(port)` with `reuseAddress = true`;
  - `DatagramSocket(port)` with a 2048-byte buffer;
  - blocking reads in coroutines, with sockets closed on cancel.
- [ ] **Step 4:** Run the same command. Expected: PASS, 10 runs in a row without flakes (`--rerun-tasks` ×3 is enough).
- [ ] **Step 5:** Commit `feat(live): in-app Z-IOT camera server`.

### Task 4: `LiveViewModel` state machine

**Files:**
- Create: `app/src/main/java/app/openchinacam/ui/live/LiveState.kt`, `app/src/main/java/app/openchinacam/ui/live/LiveViewModel.kt`
- Test: `app/src/test/java/app/openchinacam/ui/live/LiveViewModelTest.kt`, which uses a `FakeLink : CameraLink` and `StandardTestDispatcher` virtual time.

**Interfaces:**
- Consumes: `CameraLink` and `LinkEvent` (Task 3), `CameraRecord`.
- Produces:
  - `enum class Phase { WAITING, LIVE, NOT_REPORTING }`
  - `enum class Dir { UP, DOWN, LEFT, RIGHT }`
  - `data class LiveState(phase, frame: ImageBitmap?, night: Boolean, light: Boolean, sound: Boolean = true, talking: Boolean, talkLevel: Float, fps: Int, cameraServer: String, phoneIp: String?)`
  - `class LiveViewModel(cam: CameraRecord, link: CameraLink, decode: (ByteArray) -> ImageBitmap?, phoneIp: () -> String?, audio: AudioIo)` with:
    - `onStart()` / `onStop()`;
    - `move(d: Dir)` / `release()`;
    - `setNight(on)` / `setLight(on)` / `setSound(on)`;
    - `talkStart()` / `talkStop()`;
    - `keepWaiting()`.
  - `interface AudioIo { fun play(ulaw: ByteArray); fun startMic(onFrame: (alaw: ByteArray, level: Float) -> Unit): Boolean; fun stopMic(); fun release() }`. The real implementation is in Task 5.
- Rules: *[plan call]*
  - The phase is WAITING until the first decoded frame, then LIVE.
  - With no frame for 5 s, the phase goes back to WAITING.
  - After 20 s in WAITING with no `Registered`, the phase is NOT_REPORTING.
  - `keepWaiting()` goes back to WAITING and restarts the 20 s timer.
  - `fps` is the number of frames in the last 2 s, divided by 2 and rounded.
  - Toggles are optimistic: the state flips at once and the camera's `State` event overrides it.
  - Audio plays only if `sound`. Talk sends each frame through `link.talk`.
  - `onStop()` sends PTZ stop if moving, stops the mic, then calls `link.stop()`.

- [ ] **Step 1: Write failing tests.**
  - Start, then a `Frame` gives LIVE with that frame.
  - Advancing 20 s with no events gives NOT_REPORTING. `keepWaiting()` gives WAITING, and another 19 s still gives WAITING.
  - `Registered` at 15 s and no frame by 25 s still gives WAITING, not NOT_REPORTING.
  - A frame and then 5 s of silence gives WAITING.
  - `move(UP)` records `control(0x0e)`. `release()` records `control(0x12)`. `onStop()` while moving records `0x12` and then `stop()`.
  - `setLight(true)` gives `light=true` and `control(0x15,"1")`. A later `State({8:0})` gives `light=false`.
  - `setSound(false)` means a following `Audio` does not reach `audio.play`.
  - `talkStart()` when `startMic` returns false gives `talking=false` and emits a one-shot `micDenied` event.
  - 16 frames in 2 s gives `fps == 8`.
- [ ] **Step 2:** Run the tests. Expected: FAIL.
- [ ] **Step 3:** Implement with a `StateFlow<LiveState>` and a `Channel` for one-shot events (`micDenied`). `decode` is injected so the JVM tests pass a fake.
- [ ] **Step 4:** Run the tests. Expected: PASS.
- [ ] **Step 5:** Commit `feat(live): live view state machine`.

### Task 5: Android audio and the phone's address

**Files:**
- Create: `app/src/main/java/app/openchinacam/platform/AndroidAudioIo.kt`, `app/src/main/java/app/openchinacam/platform/PhoneAddress.kt`
- Modify: `app/src/main/AndroidManifest.xml`. Add `RECORD_AUDIO`. *[plan call]* `MODIFY_AUDIO_SETTINGS` is not needed.
- Test: `app/src/test/java/app/openchinacam/platform/PhoneAddressTest.kt`

**Interfaces:**
- Consumes: `AudioIo` (Task 4) and `G711` (Task 2).
- Produces:
  - `class AndroidAudioIo(context: Context) : AudioIo`:
    - playback: `AudioTrack` at 8000 Hz, mono PCM16, `USAGE_MEDIA`, streaming mode, decoding µ-law into a reused buffer;
    - mic: `AudioRecord` with `VOICE_COMMUNICATION`, 8000 Hz mono, reading 320 samples per frame on its own thread; level = RMS / 32768;
    - `startMic` returns false if `RECORD_AUDIO` is not granted.
  - `fun pickLanIpv4(addrs: List<InetAddress>): String?`: the first `Inet4Address` that is site-local and not loopback.
  - `fun phoneWifiIpv4(cm: ConnectivityManager): String?`: the active network if it has `TRANSPORT_WIFI`, passed through `linkProperties.linkAddresses` to `pickLanIpv4`.

- [ ] **Step 1:** Write the failing test: `pickLanIpv4` of `[fe80::1, 127.0.0.1, 10.42.0.57, 192.168.0.23]` is `"10.42.0.57"`, an empty list is null, and `[8.8.8.8]` is null.
- [ ] **Step 2:** Run it and see it fail. **Step 3:** Implement. **Step 4:** Run it and see it pass. `./gradlew :app:assembleDebug` must also be green.
- [ ] **Step 5:** Commit `feat(platform): audio in/out and phone Wi-Fi address`.

### Task 6: Live screen UI and navigation

**Files:**
- Create:
  - `app/src/main/java/app/openchinacam/ui/live/LiveScreen.kt`: the screen, top bar with lens mark, video, pill and the waiting/not-reporting states;
  - `app/src/main/java/app/openchinacam/ui/live/PtzPad.kt`: dashed ring, chevrons, lens hub, and edge arrows for small phones;
  - `app/src/main/java/app/openchinacam/ui/live/LiveControls.kt`: toggles and the hold-to-talk button.
- Modify:
  - `Nav.kt`: add `@Serializable data class LiveRoute(val uid: String)`.
  - `CamerasScreen.onOpen`: go to `LiveRoute` unless `cam.server == VENDOR_SERVER.toString()`, in which case go to `CameraDetailRoute`.
  - ⋮ on the live screen: "Szczegóły" goes to `CameraDetailRoute`, and "Usuń z listy" does the same as on the detail screen.
  - `res/values/strings.xml`.
  - Add any missing Material Symbols drawables: `keyboard_arrow_up/down/left/right`, `volume_up`, `dark_mode`, `lightbulb`, `mic`.
  - `ScreenshotTest.kt`.

**Interfaces:**
- Consumes: `LiveViewModel` and `LiveState` (Task 4), `AndroidAudioIo` and `phoneWifiIpv4` (Task 5), `ZiotCameraServer` (Task 3), and `CameraArt` (`LightState`, `searching = true` for 10).
- `LiveScreen(state: LiveState, cam: CameraRecord, a: LiveActions, small: Boolean)` is stateless for the screenshots. The route composable wires the VM and uses `LifecycleStartEffect` to call `onStart()`/`onStop()`.

**Layout and copy come from `design/live.html` frames 09–13:**
- The video is 4:3 at full width.
- The pill sits bottom-start, 16dp in: "Na żywo · {fps} kl/s", or "Na żywo · noc" when night is on, with an ink dot.
- The hint "Przesuń po obrazie, żeby obrócić kamerę." shows only while LIVE.
- Pad: a 156dp dashed ring (dash 3/7, ink2), 48dp chevron targets and a 56dp hub.
- Toggles: 64dp circles with labels Dźwięk / Noc / Światło. OFF is a 1px ink3 ring. ON is `#3F352C` (light theme `#D9D1C5`). Światło ON is amber `#F0A03C` with on-accent ink.
- Talk: a 56dp pill reading "Przytrzymaj, żeby mówić". While pressed it reads "Mówisz… puść, żeby skończyć", uses the inverse colours and shows a level bar above it.
- WAITING: the unlit lamp with its searching ring, "Czekam na kamerę…" and "Zwykle 2–3 sekundy.", with controls disabled at 38%.
- NOT_REPORTING (frame 11):
  - text "Kamera wysyła obraz do {server}, a ten telefon ma teraz adres {phoneIp}.";
  - when `phoneIp` is null, "…, a ten telefon nie jest teraz w sieci Wi-Fi.";
  - "Ustaw w routerze stały adres dla telefonu albo skonfiguruj kamerę ponownie.";
  - buttons "Skonfiguruj ponownie" (go to `SetupRoute`) and "Czekaj dalej".

**Gestures:** *[plan call]*
- A drag on the video past 24dp starts the move: drag left = RIGHT (map-like), drag up = DOWN. Release sends stop.
- Pad chevrons and edge arrows move while pressed.
- The hub is decorative and not clickable: no recentre op is known (`PROTOCOL.md` §6). Drop the mockup's tap-to-recentre.
- The talk button calls `talkStart` on press and `talkStop` on release or cancel. The first press with no permission launches the `RECORD_AUDIO` request. A denial shows the snackbar "Bez dostępu do mikrofonu kamera Cię nie usłyszy.".

**Small phones (`maxHeight < 700.dp`):**
- Hide the pad and the hint.
- Show 40dp translucent edge arrows on the video.
- The pill moves top-start and shows only "{fps} kl/s".
- Frame 11 drops the video area and shows a 56dp unlit lamp beside the title.
- **Signature (frame 09a):** on WAITING → LIVE, the lit lamp (`LightState.ON`, 72dp, top centre) reveals the first frame through its cone. Clip the video to `cone()` from `ConeGeometry` and widen it from 0 to the full frame over 700 ms with `FastOutSlowIn`. Then fade the lamp out over 300 ms. Skip the reveal when animations are off (`Settings.Global.ANIMATOR_DURATION_SCALE == 0`). Add one Roborazzi case mid-reveal at 50%. *[plan call: timing]*
- Keep the screen awake while LIVE with `Modifier.keepScreenOn()` or the equivalent view flag. *[plan call]*

- [ ] **Step 1:** Add the Roborazzi cases for 09 (dark, sound on), 10, 11, 12 (night + talking, level 0.6) and 13 (light theme, light on), each at BIG and SMALL. Frames use a generated 640×480 gradient bitmap, **never real footage**. Run `./gradlew :app:recordRoborazziDebug`. Expected: FAIL to compile.
- [ ] **Step 2:** Implement the screen, the strings, the nav and the menu.
- [ ] **Step 3:** Record the shots again.
  - Put each one side by side with `design/shots/live-r5/<frame>.png` using `node ~/.claude/skills/app-designer/scripts/pair.mjs`.
  - Fix any size, colour or copy difference.
  - Run `python3 ~/.claude/skills/app-designer/scripts/compose_scan.py app/src/main/java/app/openchinacam/ui/live`. Expected: no FAIL.
- [ ] **Step 4:** Run `./gradlew :app:testDebugUnitTest :app:lintDebug`. Expected: green.
- [ ] **Step 5:** Commit `feat(live): live view screen`.

### Task 7: Setup option "Ten telefon"

**Files:**
- Modify:
  - `ui/setup/SetupState.kt`: `enum class ServerChoice { PHONE, MINE, OTHER, VENDOR }`, `phoneIp: String?`, and `server` mapping PHONE to `ServerAddress(phoneIp, 8882)`;
  - `ui/setup/SetupViewModel.kt`: a new constructor parameter `phoneIp: () -> String?`;
  - `ui/setup/ServerStep.kt`;
  - `Nav.kt`: pass `{ phoneWifiIpv4(cm) }`;
  - `strings.xml`.
- Test: `ui/setup/SetupViewModelTest.kt` and `ui/ScreenshotTest.kt` (frame 14).

**Interfaces:**
- Consumes: `phoneWifiIpv4` (Task 5).
- Behaviour:
  - Read `phoneIp()` when the user reaches the server step. That is before the send step joins the camera's AP, while the phone is still on the home Wi-Fi.
  - The default choice is PHONE when `phoneIp != null` and the user has not touched the choice. Otherwise it falls back to the current rule.
  - PHONE is never saved as the default server.
  - The PHONE row is first. Title "Ten telefon". Sub-line "{ip}:8882 · podgląd w tej aplikacji". Info line "Ustaw w routerze stały adres IP dla tego telefonu. Inaczej kamera go zgubi." (copy from frame 14).
  - With no IP, the row is disabled and reads "Telefon nie jest teraz w sieci Wi-Fi". The MINE row stays as it is, shown only when a default exists.

- [ ] **Step 1:** Write failing tests:
  - `phoneIp = "192.168.0.23"`: reaching SERVER gives `serverChoice == PHONE` and `server == 192.168.0.23:8882`, and the record is saved with `"192.168.0.23:8882"`. `setDefaultServer` is not called.
  - `phoneIp = null`: the choice is not PHONE, and `chooseServer(PHONE)` is ignored.
- [ ] **Step 2:** Run the tests and see them fail. **Step 3:** Implement. **Step 4:** Run the tests and see them pass. Re-record the screenshots and compare frame 14 with `live-r5/14-serwer-telefon.png`.
- [ ] **Step 5:** Commit `feat(setup): phone as the camera's server`.

### Task 8: On the real camera

No code. This proves the feature end to end.

- [ ] **Step 1:** Prepare the lab.
  - **Stop** `fakesig.py` on the laptop: the phone takes over its role.
  - Run `sudo sh re/redirect.sh off`. The user types sudo.
  - The phone and the W12 are on the same 2.4 GHz network: the OCC-lab hotspot.
  - Run `./gradlew :app:installDebug`.
- [ ] **Step 2:** Configure the camera.
  - Factory-reset the W12, then run setup in the app: choose OCC-lab, then **Ten telefon**, which should show `10.42.0.x:8882`, then send.
  - Expected: the camera joins.
  - Open the camera. Expected: a picture within about 3 s, and the pill reads about 8 kl/s.
- [ ] **Step 3:** Run the checks.
  - **PTZ:** each of up/down/left/right on the pad and by dragging; the camera stops on release.
  - **Toggles:** Noc gives a black-and-white image; Światło turns the bulb light on.
  - **Sound:** the camera's microphone is audible.
  - **Talk:** hold-to-talk is heard from the camera's speaker.
  - **Leave and come back:** the stream restarts within about 3 s and there is no "address in use".
  - **Not reporting:** turn the camera's power off; screen 11 appears after 20 s, and "Czekaj dalej" followed by power on brings the picture back.
- [ ] **Step 4:** Run `adb logcat -s OpenChinaCam`: no crash and no `BindException`. Run `./gradlew :app:testDebugUnitTest :app:lintDebug`: green.
- [ ] **Step 5:** Record the result in `re/NOTES.md`, then commit `test: live view verified on W12`.
