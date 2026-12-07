# Mockup vs Compose pairs

Mockup frames: `design/shots/g4` (411x914) and `g4-small` (360x640). Compose: Roborazzi (`app/src/test/screenshots`). Big = `compare-<n>.png`, small = `compare-<n>-small.png`.

| Frame | Mockup | Pair (big / small) | Theme |
|---|---|---|---|
| 01 list | 01-kamery | compare-list-dark | dark |
| 02 find | 02-reset | compare-setup-find | dark |
| 03 network | 03-siec | compare-setup-network | dark |
| 04 server | 04-serwer | compare-setup-server | dark |
| 05a send | 05-05a-wysylam | compare-setup-send | dark |
| 05b turn | 06-05b-obrot | compare-setup-turn | dark |
| 05c done | 07-05c-nazwa | compare-setup-done | dark |
| 06 detail | 06-garaz | compare-detail | dark |
| 07 list light | 07-kamery-jasny | compare-list-light | light |
| 08 empty | 08-pusto | compare-empty | dark |
| icon | 11-icon-circle, 14-icon-themed | compare-icon (single size) | circle + themed |

Each pair exists for both sizes. Extra Compose-only states (no mockup): setup-fail-big, setup-permission-big.

## Remaining differences (accepted)
- Finger dropped on FIND (ruling).
- "Zarowka" instead of "Zarowka W12" in the type list (ruling).
- Settings icon hidden (ruling).
- Unfocused field borders (ruling).
- Robolectric draws no system bars: status bar, nav bar and device corner rounding are absent; safe areas are simulated as padding, so text blocks sit a few dp off the mockup (e.g. SEND/TURN title ~12dp higher on small).
- Icon pair: the Compose render is drawn at a different pixel density, so it looks smaller beside the mockup; proportions match (body/circle 0.355 in both). Glow, cone gradient, mount, lens and themed ring + 38% cone are the same.
