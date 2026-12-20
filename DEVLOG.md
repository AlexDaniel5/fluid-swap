# Development log

A running list of what has been done and what is still worth doing.

## Done

### Cycle 1: checkpoints and deaths
- `checkpoint x y` lanterns (levels 2-5, two in level 5): light on touch,
  deaths respawn there, a carried pearl is banked. Validator checks them
  like the spawn.
- Retry after an urchin now continues from the last lantern, and the run's
  clock and death count go on. The "YOU DIED" wait is no longer timed:
  every death costs the same 1 s.
- Death counter on the HUD, pause menu and victory screen (`DEATHLESS` in gold).
- New `checkpoint` sound (SfxGen; existing sounds byte-identical).
- New `FeatureTest` suite.

### Cycle 2: speedrunning
- Best-run ghost: recorded over level time, saved per level with a layout
  fingerprint, drawn as a hollow orb; HUD shows its time.
- Checkpoint splits against the ghost, and the run's delta on the victory screen.
- `par` times and bronze/silver/gold medals on the level buttons, HUD,
  victory screen; `GOLD n/5` on the menu.
- Options row: GHOST, SHAKE (screen shake off for comfort), HINTS (a quieter HUD).
- Fixed: the pause menu's title stayed clear of the HUD after the new rows.

### Cycle 3: wisps, braziers, gates, level 6
- Void wisps: hover or patrol on the world clock; touch = death; a slam from
  above pops one, bouncing a full jump and refilling dash and slam (chains).
- Braziers (fire lights, water douses) driving gates (open when all lit, or
  `unlit` gates when none is). Gates never shut on the player; reset on respawn.
  Gem colours pair braziers with their gates.
- Level 6 "The Ember Gallery": teaches each mechanic in turn, then combines
  them; pearl needs a pop at the top of a patrolling wisp's path.
- Scripted route + tests that each mechanic is required, pearl timing window.
- Sounds: wisp pop, wisp death, brazier light/douse, gate grind (all synthesized).
- Per-cause death epitaphs ("Doused…", "Boiled away…", "Snuffed out by a wisp…").
- Tools: headless snapshot/route-capture renderers used to review every screen.

### Cycle 4: music & fullscreen
- Generated background music (`Music.java`): menu, palace and ember themes,
  chosen per screen (ember on any level with lava). Crossfades between them,
  ducks while paused, and has its own MUSIC volume bar (saved).
- Tests: themes are audible, never near clipping, have no clicks, are
  deterministic, crossfade smoothly, fade to silence, honour mute, volume and
  ducking, and render far faster than real time.
- F11 borderless fullscreen toggle.
- Audio row now has three bars; checked on the menu and pause screens.

### Cycle 5: game feel
- Variable jump height: letting go of jump mid-rise caps the rise at
  `JUMP_CUT_SPEED`, so a tap is a ~45 px hop and a held jump the full ~144 px.
  Only ground jumps are cut. `World.Input.releaseJump()`, sent by `InputState`
  whenever no jump key is held; a press counts as held until then, so scripted
  routes that only press keep their full jumps.

### Cycle 6: content
- Level 7 "The Eternal Hearth", the finale: a lava geyser fed from below to
  a shelf brazier; a backflowing lava river crossed by wisp hops (a fall as
  the fireball is swept back, not fatal); douse a dark gate's brazier, weave
  wisps in water rapids into a geyser; relight the flag's brazier. Pearl
  above the vault's roof, off a wisp bounce. Three lanterns, par 25 s.
- Scripted route + tests that forms and slams are required, that the
  geyser can't be ridden from the top, that the river sweeps you back but
  its far bank can't be burst onto, and that the pearl route works.
- Level 1: a dry ledge with a lantern beside the top pool, so a missed last
  jump no longer restarts the level.
- (The menu, number keys and level loading already scale with the number of
  `levelN.txt` files, and a `levels` folder beside the JAR already overrides
  the bundled ones, so no change was needed there.)

### Cycle 7: polish and upkeep
- Colour-blind sigils: braziers and gates now pair by a shape *and* a colour
  (`Sigil`), assigned per level in order of appearance, so no two sets in a
  level share one (the old hashed gems could: level 7's 'a' and 'f' were
  both amethyst). Okabe-Ito colours; a test simulates protanopia,
  deuteranopia and tritanopia (Machado 2009) and requires dE >= 15 between
  every pair (old palette: 9.4 under deuteranopia). Dark-opening gates show
  a black plaque. The validator refuses more than six ids in a level.
- Lower CPU: the 2 ms Swing timer is replaced by a loop thread that sleeps
  until each 1/60 s step is due (`FrameClock`: parks, then yields for the
  last stretch it has learnt the OS timer misses). Drawing is most of the
  cost, so a background window draws at a quarter rate and a minimised one
  not at all. Measured under WSLg: a background window went from 32% to 17%
  of a core; a focused one is about the same as before (drawing dominates).
- Gamepad support with no libraries: Linux joystick devices
  (`/dev/input/js*`, Xbox and PlayStation numbering), Windows XInput through
  `java.lang.foreign` called by reflection (Java 22+; the game still builds
  and runs on 17). Hot-plug, toasts, pause on unplug; menus driven by the
  pad; ←/→ + Enter on the level select for the keyboard too. Tested with
  synthetic events and a real `clock_gettime` call through the same native
  path; not yet tried with a physical pad.
- CI: GitHub Actions runs `./run.sh test` and builds the JAR on Java 17,
  21 and 25.
- Split: per-medium movement (`PlayerMotion`) out of `World` (1072 -> 914
  lines), and the level routes (1-7) out of `CollisionTest` and
  `FeatureTest` into `RouteTest`. The suites' output is unchanged apart from
  the moved lines.

### Cycle 8: upkeep
- README: level 6 row in the pearl table and its key-move test, levels 6
  and 7 in the par table, the menu's totals as `n/7` (they were `n/5`).
- `level6.txt`: the `par` line has its comment like the others (comments
  aren't in the ghost fingerprint, so saved ghosts still match).
- `--padcheck`: no window, reads the pad as the game does and prints each
  change (buttons in Xbox names, stick, the actions they drive), so a real
  pad can be checked button by button. Tested in `ControlsTest`.

## Next up

- Try the gamepad on real hardware (Xbox and PlayStation, Linux and Windows)
  with `--padcheck`, then a level
- macOS gamepads (would need IOKit through `java.lang.foreign`)
