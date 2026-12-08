# OpenChinaCam — design direction

## Brief (2026-12-07)

- **Mode:** new app, new brand. Android, Jetpack Compose, Material 3.
- **What and for whom:** a utility for setting up cheap Chinese Wi-Fi cameras (first target: the W12 PTZ
  camera in a light bulb) **without the vendor app and without the vendor cloud**. For the owner
  of the camera; home monitoring. Protocol: `re/PROTOCOL.md`.
- **Scope now:** the setup part only — the list of configured cameras and the flow that configures a
  freshly reset camera (its Wi-Fi + the signalling server it reports to). Live view, PTZ, light, talk:
  later.
- **The server is a setting, not a given:** the camera reports to a `host:port` written at setup. The
  user picks: their own server (default), the vendor cloud (`sig.gps555.net:8882`, "for fun"), or any
  other address. Changing it later means a factory reset and setup again (the camera only accepts
  configuration in its AP mode) — the app must say so plainly.
- **Core action, first 10 s:** the list of cameras; adding a camera.
- **Feel:** a utility; home monitoring. Calm, exact, trustworthy. No references given.
- **Existing assets:** name "OpenChinaCam". No logo, colours or fonts.
- **Deliverable now:** mockups + launcher icon. Compose after approval.
- **Image generation:** none (user uses free tools only). All imagery drawn in SVG/CSS.
- **Polish:** until the critic says done.
- **Language:** Polish primary (user is Polish); English later — check longest strings.

## What the app can and cannot know (constrains the content)

- After sending the setup frame the app knows the camera's **UID** (from its reply) and that the camera
  accepted the network + server. It sees the camera's AP `ZIOTA_<UID>` disappear when it leaves.
- The app does **not** see the camera on the home network afterwards: the camera opens no ports, and
  Android cannot read the ARP table. Live "online" status exists only if the chosen server reports it.
  So the list shows what was configured and when, not a fake green dot.
- Joining the camera's open AP needs the phone to switch Wi-Fi (Android `WifiNetworkSpecifier` prompt),
  location permission for the scan, 2.4 GHz WPA2 for the target network.

## Exploration (explore.html → shots/explore/sheet.png)

| | Concept | Family | Ground | Type | Accent | Richness |
|---|---|---|---|---|---|---|
| **A** | *OpenChinaCam is the hallway lamp at night* — the camera hangs where a bulb hangs; it lights the hallway | place | dark | expanded (Roboto Flex wide) | orange (tungsten) | illustration (lit object) |
| B | *OpenChinaCam is a telephone switchboard* — each camera is a plug, each server a socket | object | colour-field (bakelite teal) | grotesque (Bricolage) | red | shape (jacks, cords) |
| C | *OpenChinaCam is an installer's wiring sheet* — every camera drawn as camera → Wi-Fi → server | printed | light | condensed (Plex Sans Cond. + Plex Mono) | blue | shape (diagram lines) |

**Winner: A, with C's path diagram on the detail screen.** The device *is* a light bulb; a drawn bulb-camera
in its own cone of light is the most "this app" thing any of the three showed, it is warm where the category
is cold, and the dark ground suits an app opened in the evening to look at the house.
- **B lost:** the teal field means nothing (it never changes with state), and A/B sockets are a puzzle to
  decode on a list the user only scans. Its good idea — the server is a choice you plug into — survives as the
  server step's wording, not as the look.
- **C lost:** it is the printed-form rut (grey paper, mono, ruled rows), and three diagrams in a row make the
  list heavy. Its diagram is exactly right one level down, for one camera: it goes on the detail screen.

History: empty → no conflict. Row appended in Step 6.

## The category default we refuse

The vendor apps (V380 Pro, iCSee/XMEye, Yoosee, CamHi, Tuya Smart Life, Z-IOT CAM itself): white or pale-blue
ground, a "security" blue/teal accent, a grid of camera thumbnails with a big centred "+ Dodaj urządzenie",
cloud-storage upsell banners, ad interstitials, a mascot router illustration, QR-code pairing screens with a
progress spinner and "Connecting… 87%". Also the Material Template. We refuse: the security blue/teal, the
thumbnail grid (we have no live status to put in it — pretending would be a lie), the spinner-percent, every
banner. The list is text about what the user decided; the one image is the lamp.

## Tokens

Dynamic colour: **off** — the lamp's tungsten is the identity.

| Role | Dark (primary) | Light ("daylight hallway") | Material slots |
|---|---|---|---|
| ground | `#14110E` | `#ECE9E4` | background, surface, surfaceDim/Bright ±3% |
| raised (ladder) | `#1C1814` `#221D18` `#29231D` `#302921` | `#F6F4F1` `#F1EEEA` `#E6E2DC` `#DEDAD3` | surfaceContainerLow…Highest, surfaceVariant = 3rd |
| ink | `#F4EEE5` | `#1B1713` | onBackground, onSurface |
| ink-2 | `#B3A796` | `#5C534A` | onSurfaceVariant |
| ink-3 | `#857A6C` | `#857B70` | custom `ink3` (disabled, placeholders) |
| rule | `#2E2720` | `#D3CDC4` | outlineVariant; outline = `#5A5046` / `#9A9086` |
| accent (fill) | `#F0A03C` | `#F0A03C` | primaryContainer; onPrimaryContainer `#241503` |
| accent (text/glyph) | `#F5B566` | `#985608` | primary; onPrimary `#241503` / `#FFFFFF`; inversePrimary swaps |
| secondary | `#3A3027` / on `#F4EEE5` | `#E3DDD4` / on `#1B1713` | secondaryContainer (selected radio rows, tonal) |
| negative | `#EE806A` | `#B43C25` | error, errorContainer `#3A1A12` / `#F8DDD5` |
| inverse | `#F4EEE5` / `#1B1713` | `#2A241E` / `#F4EEE5` | inverseSurface / inverseOnSurface (snackbar) |
| scrim | `#000` 60% | `#000` 40% | scrim |

**Accent role: "light / go"** — the one action that moves the user forward (Dodaj kamerę, Dalej, Wyślij) and
the lamp's light. Nothing else is amber. The vendor-cloud choice is marked with an icon and words, never colour.

**Type: Roboto Flex** (bundled, variable), one family. Width carries the voice: wide for display, normal for text.
| Style | Size/line | wght | wdth | Tracking |
|---|---|---|---|---|
| display (screen hero) | 52/52 | 800 | 125 | −3% |
| headline (step title) | 30/34 | 750 | 115 | −1.5% |
| title (row, section) | 20/26 | 700 | 112 | −0.5% |
| body | 16/24 | 400 | 100 | 0 |
| secondary | 14/20 | 400 | 100 | 0 |
| label (buttons 16/20 w700 wdth 112; small labels 12/16 w600 +4%) | | | | |
Tabular figures for addresses, UIDs, times. Five sizes in the app: 52, 30, 20, 16, 14 (+12 label).

**Layout:** side margin 24. Spacing 4 8 12 16 24 32 48 64. Shapes: buttons full pill 56dp high; fields 12dp
(outlined M3); sheets 28dp top; radio rows 20dp tonal when selected. No cards on the list (rules + space).
Icons: Material Symbols Rounded, weight 400, outline; filled only for selected radio.

## Richness source

**One hand, one object: the bulb-camera**, drawn flat in SVG (Compose `Canvas`-able): warm-white body, black
lens, tungsten cone of light from a radial falloff (a physical light, allowed). It appears as the list hero, the
empty state, the reset instruction (with a finger on the button), and the signature. Off = no cone, lens dark;
searching = the lens ring pulses; configured = cone on. Same light direction, same palette, everywhere.

## Signature: the lamp comes on

Trigger: the camera answers the setup frame (UID received).
1. 0 ms — "Wysyłam ustawienia…": bulb unlit, lens ring breathes (searching).
2. on reply — the head does the camera's real boot sweep: rotates −25° → +25° → 0 (spring 0.7 damping,
   StiffnessLow, ~650 ms), the way the real W12 sweeps after joining a network.
3. +200 ms into the sweep — the cone fades in (effects spring, no overshoot) and the amber dot in the lens
   lights; haptic `Confirm`.
4. settle — the UID types on under the lamp, the name field takes focus: "Nazwij kamerę".
Reduced motion: no sweep; cone cross-fades in 150 ms; haptic stays.
On error the cone never comes; one short shake (`Reject` haptic) and the error text.

## Content (Polish; frames in mockup.html)

Data used everywhere: user's home network **MyHomeNet** (2,4 GHz, WPA2), a garage repeater **MyHomeNet-Garaz**,
a 5 GHz band **MyHomeNet-5G**, a neighbour's **Sasiad-2G4**. Own server **192.168.0.50:8882** (default, set
in settings). Cameras: **Korytarz** UID 880012345678 (today 12:27, own server), **Garaż** 880087654321
(3 gru, own server), **Strych** 880055501234 (28 lis, vendor cloud `sig.gps555.net:8882`). Clock 21:14.

1. **Kamery** (core, dark) — lamp lit. "Kamery" · "3 skonfigurowane · domyślny serwer 192.168.0.50:8882".
   Settings button (tune) top-end. Rows: name · date · "Wi-Fi MyHomeNet · serwer 192.168.0.50:8882";
   Strych: "chmura producenta · sig.gps555.net". Button "Dodaj kamerę".
2. **Krok 1 z 4 — Zresetuj kamerę.** Lamp unlit, finger on the button, ring "10 s". Steps:
   "Wkręć kamerę i włącz światło." / "Przytrzymaj przycisk reset 10 sekund, aż kamera się obróci i odezwie." /
   "Wróć tutaj — telefon sam znajdzie kamerę." State: found — "Znaleziono ZIOTA_880012345678 · sygnał dobry".
   Button "Połącz z kamerą". Quiet: "Nie widać kamery? Sprawdź, czy lampka miga."
3. **Krok 2 z 4 — Do jakiej sieci?** "Kamera działa tylko w sieciach 2,4 GHz." Radio list: MyHomeNet (2,4 GHz ·
   WPA2, selected), MyHomeNet-Garaz (2,4 GHz · WPA2), MyHomeNet-5G (disabled: "5 GHz — kamera jej nie widzi"),
   Sasiad-2G4 (2,4 GHz · WPA2). Field "Hasło do MyHomeNet". Button "Dalej".
4. **Krok 3 z 4 — Dokąd wysyłać obraz?** Radio rows: **Mój serwer** 192.168.0.50:8882 "domyślny, z ustawień"
   (selected) · **Inny adres** (host:port) · **Chmura producenta** sig.gps555.net:8882 "Obraz i sterowanie
   przejdą przez serwery gps555 w Chinach. Działa z aplikacją Z-IOT CAM." Note: "Zmiana później wymaga
   resetu kamery." Button "Wyślij do kamery".
5. **Signature, 3 frozen frames** (Krok 4 z 4): a) "Wysyłam ustawienia…" b) the sweep, cone half on
   c) "Kamera 880012345678 przyjęła ustawienia. Łączy się z siecią MyHomeNet." field "Nazwa" = "Korytarz", "Zapisz".
6. **Korytarz** (detail): lit lamp small; path Kamera → MyHomeNet → 192.168.0.50:8882; "UID 880012345678",
   "Skonfigurowana 7 gru 2026, 12:27"; "Zmień sieć lub serwer" with "Wymaga resetu kamery i ponownej
   konfiguracji."; "Usuń z listy" — "Kamera dalej działa. Usuwasz tylko wpis w telefonie."
7. **Kamery, light theme**, after removing Garaż: snackbar "Usunięto „Garaż” z listy" + "Cofnij".
8. **First run, empty** (dark): unlit lamp. "Nie masz jeszcze kamer" · "Zresetuj kamerę W12 i dodaj ją tutaj.
   Sama z siebie nie połączy się z żadną chmurą." Button "Dodaj kamerę".
Icon: the bulb-camera, lit.
Longest strings: step 3 vendor description (wraps 3 lines in PL, 2 in EN); "MyHomeNet-Garaz" in rows.
Not designed: settings (default server, about), errors (camera didn't answer, phone couldn't join the AP),
location-permission rationale, the Android Wi-Fi join prompt (system UI).

---

## Revision 2 (2026-12-07): all Chinese Wi-Fi cameras, not only the bulb

The user: the app is for most Chinese Wi-Fi cameras. Generalised, not re-explored (user's choice): the critic's
5s were for the light and the one hand, both of which carry over.

**Concept, generalised:** *OpenChinaCam is the light a camera casts once it is yours.* The tungsten cone is now
the camera's **field of view**: dark until the camera is configured to your server, lit after. Every camera family
has one, so the language fits a bulb, a dome, an outdoor PTZ, a bullet and a shelf cube.

**Richness, generalised:** one hand, five silhouettes, same palette, same light direction, lens always the cone's
apex: **żarówka** (bulb, ceiling), **kopułka** (dome, ceiling), **obrotowa zewnętrzna** (outdoor PTZ with two
antennas), **tubka** (bullet on a wall bracket, side view), **kostka** (cube on a shelf stand). Full colour + lit in
heroes; a monochrome ink-2 glyph (40dp) at the start of each list row — that glyph is content (which camera it is),
not a decorative icon chip.

**Families (protocol drivers):** detected by the camera's AP name. Supported now: **Z-IOT CAM** (`ZIOTA_*`, e.g. the
W12 bulb). Shown as not yet supported: V380 (`MV*`), iCSee/XMEye (`robot_*`, `beward_*`), Yoosee (`GW_AP_*`),
CamHi (`IPCAM-*`). The mockups show a future list with iCSee and V380 cameras to prove the UI scales; that data is
**illustrative** until those drivers exist.

**Icon:** the lens and its cone, no specific body — fits every family.

### Content changes
1. **Kamery:** Korytarz — *Żarówka W12 · serwer 192.168.0.50:8882* (bulb glyph, hero lit); Garaż — *Obrotowa
   zewnętrzna · serwer 192.168.0.50:8882* (PTZ glyph, iCSee); Strych — *Kostka · chmura producenta* (cube glyph, V380).
2. **Krok 1 z 4 — Znajdź kamerę:** generic steps: "Włącz kamerę." / "Przytrzymaj reset 5–10 s, aż kamera się
   odezwie albo zamruga." / "Zostań przy niej. Telefon szuka jej sieci." Found list: **ZIOTA_880012345678** —
   "Z-IOT CAM · np. żarówka W12" (selectable); **robot_A1B2C3** — "iCSee · jeszcze nieobsługiwana" (disabled, says why).
   Illustration: the dome (generic) with the finger on the reset.
3–5. unchanged; their header lamp = the detected family's silhouette (bulb).
6. **Korytarz:** "Żarówka W12 · Z-IOT CAM · UID 880012345678".
7. light list: Korytarz (bulb), Strych (cube).
8. **Empty:** the five silhouettes, unlit, at their natural heights (ceiling, wall, shelf). "Nie masz jeszcze kamer" ·
   "Zresetuj kamerę i dodaj ją tutaj. Na razie działają kamery z aplikacją Z-IOT CAM, kolejne dojdą."

---

## Revision 3 (2026-12-08): live view, the phone is the server

**Mode:** a screen inside the existing system (tokens, type, art from revisions 1–2). Three compositions → one.
**Architecture (user's choice):** the app itself is the camera's server (TCP 8882/8885, UDP 10000) while it is open.
Measured: after 3 min without a server the camera reconnects within 2 s of the server coming back → open the app,
picture in ~2–3 s. Same LAN only, one phone, no recording. The camera only finds the phone if the phone keeps its
IP → setup recommends a DHCP reservation.

### Content (Polish)
Camera Korytarz, W12 bulb, UID 880012345678, configured to "Ten telefon" 192.168.0.23:8882. Clock 21:40.
- **09 Podgląd (dark, live):** top bar ← · "Korytarz" · ⋮. Video 4:3 edge to edge (real frame). On the video:
  "Na żywo · 8 kl/s" pill bottom-start. Hint under the video once: "Przesuń po obrazie, żeby obrócić kamerę."
  Direction pad (↑ ↓ ← →) for accessibility. Toggles with labels: **Dźwięk** (on), **Noc** (IR, off),
  **Światło** (bulb light, off). Hold button: "Przytrzymaj, żeby mówić". Quality and details in ⋮
  ("Jakość obrazu", "Szczegóły", "Usuń z listy").
- **10 Łączenie:** video area dark, the bulb unlit with the searching ring: "Czekam na kamerę…" / "Zwykle 2–3 sekundy."
  Controls disabled.
- **11 Kamera się nie zgłasza (after 20 s):** "Kamera się nie zgłasza" / "Kamera wysyła obraz do 192.168.0.23:8882,
  a ten telefon ma teraz adres 192.168.0.31." / buttons "Skonfiguruj ponownie" (go) and "Czekaj dalej".
  (The app knows both: the record's server and the phone's current IP.)
- **12 Mówisz + noc:** Noc on (image black-and-white, IR), hold button pressed: "Mówisz… puść, żeby skończyć" with a
  level bar.
- **13 Podgląd, jasny:** light theme, Światło on — the light toggle is the one place amber appears on this screen
  (its role "light" — the bulb is literally on).
- **14 Serwer w konfiguracji:** new first option **Ten telefon** "192.168.0.23:8882" (default) with the hint
  "Ustaw w routerze stały adres IP dla tego telefonu — inaczej kamera go zgubi."; then "Inny adres", "Chmura producenta".
Not designed: landscape full-screen, multiple cameras at once, recording.
