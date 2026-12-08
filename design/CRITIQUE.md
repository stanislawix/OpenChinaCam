# Critique log — OpenChinaCam

One critic (fresh agent, Sonnet, medium) for the whole job. Rubric: app-designer `references/critique.md`.

## Round 1 — shots/r4

| # | Line | Score | Evidence (critic) |
|---|---|---|---|
| 1 | Concept on the pixel | 5 | lit bulb-camera on 01, 05c, 06, icon reads "hallway lamp" with the name covered |
| 2 | Not the category average | 5 | no thumbnail grid, no blue "+ Add device" |
| 3 | Not this skill's average | 4 | rich hero, but 01 rows ruled text, 03/04 plain radio lists |
| 4 | Hierarchy | 4 | display titles land first; cone overlaps subtitle on 01 |
| 5 | Typography | 4 | real contrast; step titles feel light next to display |
| 6 | Colour | 4 | amber leaks: dashed ring, wifi glyph, timeline, "Cofnij"; coral delete + red LED add hues |
| 7 | Richness | 3 | one object reused; 03/04 text only |
| 8 | Rhythm and space | 3 | dead voids above the pinned buttons; cone base flush on titles (05b/05c) |
| 9 | Craft details | 3 | hard cone edge, hero rectangle on 06, seam band on 08, light-theme lamp vanishes, small phone cuts 04/06 |
| 10 | Native fluency | 4 | edge-to-edge, M3 field, tonal row, snackbar undo; "+" on pill mild reflex |
| 11 | Signature | 4 | pan + cone read; pan subtle |
| 12 | Feature test | 3 | strong identity, flaws visible in a screenshot |

Not done (lines 7, 8, 9, 12 at 3).

### Asks and decisions
1. Cone/hero edges: feathered cone, no rectangle on 06, no band on 08 — **accepted**.
2. Fill voids: lamp in step headers (03/04), newest camera row under the cone — **accepted** (03/04 lamps stay unlit: light is reserved for the moment the camera answers; head pans toward the choices instead).
3. Colour discipline: amber only lens dot, cone, forward button; ring/timeline ink-2, glyph ink, "Cofnij" on-inverse, delete ink, LED neutral — **accepted**, except "confirm delete by dialog": **declined**, the app uses one pattern, immediate removal with Undo (layout.md §8 "pick one per app"); the frame 07 shows it.
4. Small phone: hero shorter at ≤700dp, bottom fade on scrolling areas — **accepted**; pinning the vendor warning above the button **declined** (it would make the pinned area taller than the content on small phones; the list scrolls and the fade shows there is more).
5. Light-theme lamp palette, tnum — **accepted** (tnum was already on; Roboto Flex digits are near-tabular by default, so it barely shows).

## Round 2 — shots/r6
Scores: 5 5 4 4 4 **5** **4** **4** 3 4 4 **4** (colour, richness, rhythm, feature up). **Done by the stop rule**
(no line below 3, 11/12 at ≥4). Named defects: cord through punch hole and status icons, small-phone folds
(04 vendor option, 06 chain, 02 step 3), 05c glow seam, cone angle drifting between frames, weak light-theme shade.
Asks 1, 3, 5 landed; 2 and 4 partial. All declines accepted by the critic.

## Round 3 — shots/r8 (post-done fixes, verified)
Scores: 5 5 4 4 4 5 4 4 **4** 4 **5** 4 — **12/12 at ≥4, done.** All five fixes landed. Own mistake disclosed to
the critic: the 05b pan had not applied in round 2; applied in r8.
Minor residuals (not yet fixed): cord through the status bar on 06; cord stubs on 05a–c and 08 should reach the
progress bar / status inset; "Kamera dalej działa" sentence lost with the overflow delete (→ snackbar text);
small 04 vendor disclosure cut, small 02 hint hidden, small 06 has no lamp; faint glow step on 05b.

## Scope change after round 3 (user, 2026-12-07)
The app targets most Chinese Wi-Fi cameras, not only the W12 bulb. The single bulb object is too specific —
direction to be generalised or re-explored (pending the user's choice). Residuals above wait for that decision.

## Round 4 — shots/g2 (generalised to all camera families)
Scores: 4 5 4 4 4 5 4 **3** **3** 4 4 4 — done by the rule (10/12 ≥4) but rhythm and craft at 3. Concept 5→4 (only the
bulb ever lit), signature 5→4. Asks: ordered empty state, redraw bullet, lit non-bulb frame, small-phone fixes,
equal rows + themed icon cap. All accepted; the signature stays the bulb (it is the Z-IOT flow, the only working family).

## Round 5 — shots/g3
Scores: **5** 5 4 4 4 5 4 **4** **4** 4 4 4 — **12/12 ≥4, done.**
Post-done fixes in g4 (not re-scored): camera-type picker on 05c (the AP name gives the family, the user gives the
shape — critic's flow defect 1, also listed as a decision for the user), larger bullet lens disc, centred glyph row on
08, themed icon without the cap (cord to the edge), icon mount raised to ink-2, 16dp above "Znalezione w pobliżu".
Declined: a full-colour bullet frame (no screen in the set has a bullet as its subject; it shows in the picker and on 08).

## Live view (design/live.html), Revision 3

Round 1 (r2): 5/13 lines ≥4. Asks: small-phone layout, the signature and concept on 09, a d-pad in the system voice, toggle state clarity with an ink live dot, and polish.
Round 2 (r4): 11/13 lines ≥4, none below 3, so **done** by the stop rule. Scores were 4 4 4 4 4 **3** 4 4 **3** 4 4 4 4; colour drifted and three craft defects remained.
Post-done fixes in r5, not re-scored:
- amber appears only on Światło ON, and the hub lens dot is neutral;
- the lamp on 10 is no longer clipped;
- the header-mark halo is clamped to 30% (none in the light theme);
- the small-phone pill is shortened to "8 kl/s" and 11 gets a 56dp lamp beside its title;
- disabled toggles are at 38%;
- the light-theme hub is dark.
