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

### Cycle 9: one interface
- Settings screen (Sound / Game / Controls tabs) replaces the volume and
  toggle rows that were on both menus and the separate Controls screen. All
  of it now works from the keyboard and pad too (the rows were mouse-only);
  volume bars can be dragged; fullscreen has a switch.
- Level select: cards plus the selected level's details; starts on the first
  unfinished level. Pause menu on a panel with the run so far.
- HUD: form and ability keys lit by state, a tidy run panel, movement keys
  along the bottom. The medium/speed readout is debug-only now.
- On-screen hints name the pad's buttons while a pad is in use.
- `Ui`: one set of widgets for every screen; shrinks to fit small windows.
- Mouse presses instead of clicks, which Swing drops if the mouse moves.

### Cycle 10: levels 1-5 rebuilt
- The first five were rows of "cross this pit" beside the set-pieces of 6 and
  7. Each keeps its own mechanic, and now builds on it. No new mechanics or
  engine changes; braziers, gates and wisps still wait for level 6.
  - 1: skipping stones over a stream that carries you back, a waterfall
    threaded round beams, a plunge out of the bottom of the top pool.
  - 2: rapids that launch you off a cliff, a whirlpool you dash out of.
  - 3: a tower one slam goes right through, a window to dash through at a
    jump's peak, dashes from waterfall to waterfall.
  - 4: mid-air switching: falling through layered liquids, stepping pools, and
    the same layers climbed in bursts.
  - 5: geyser to waterfall with a switch between, a slam-and-switch lock, a
    launch off a lava river through a waterfall.
- New pearl spots in 1 and 4; pars retimed; routes and key-move tests rewritten.
- Checked with two throwaway tools: a search bot that hunted for ways past each
  stage with a move withheld (it found one over the top of level 5, now shut),
  and the routes replayed with late, jittery inputs (as forgiving as 6 and 7).
- Old ghosts of these levels are ignored (new fingerprints), but saved best
  times aren't, so those medals no longer compare like for like. (Fixed in
  cycle 11.)

### Cycle 11: records, joins and zoom
- **Ghosts lost on restart.** Mended slabs went to the end of the block list, and
  the fingerprint reads the list in order, so smashing a slab and restarting
  gave the level a new fingerprint. The world now keeps its layout as built and
  goes back to exactly that; the fingerprint is taken from it.
- **Records per layout.** Best times and pearls are keyed by fingerprint, like
  ghosts, which now have a file per layout. Old entries are kept, and copied
  over only where they are certainly of the current layout.
- **Snagging on joins.** Overlaps were resolved in file order, so the block ahead
  could push the ball back before the floor it was on lifted it. Now the
  largest overlap goes first. It also stops balls being pinned under wall
  joins while swimming up, geyser launches dying on them, and landings being
  shoved sideways. Every scripted route plays out exactly as before.
  - Slams just over a slab's edge used to get through by luck of the same bug.
    That's now a rule (`SLAM_EDGE_FORGIVENESS`).
- **Whole-number zoom** (`View`): the same view of the level at every window size.
  4K used to show a whole level at once, pearl included, with a tiny HUD.
  1280x720 is unchanged, pixel for pixel.
- `PanelTest` drives the real panel with keys and the mouse, headless.

### Cycle 12: fairer deaths, tips, pads, speed and an editor
- **Urchins respawn you like everything else.** The "YOU DIED" screen and its
  Retry button are gone: every death costs 1 s and needs no button.
  - **R** on the victory screen now restarts the level it names, not the next one.
- **One jump per press.** Holding jump no longer bounces for ever. It still swims,
  climbs and gives the full height.
- **Tips.** `hint` boxes in the level files teach each ability where it's first
  needed, naming the player's own key or button. They aren't part of the layout.
- **Gamepad rebinding**, two buttons an action, on the same tab as the keys and
  by the same rules (`Bindings`).
- **Game speed**, 50-100%. The level takes the same steps, only fewer a second.
  Slowed runs finish levels and find pearls, but set no times or ghosts.
- **Level editor** (F2 in debug mode). It changes the file a number at a time, so
  comments and layout survive; it won't save or play a level the game would
  refuse; and playing unsaved changes records nothing.
- Fixed: F11 mid-level paused the game, because the window loses the focus for a
  moment as it changes. It now holds still until the focus is back.
- Fixed: the frame clock's test could fail on a busy machine.

### Cycle 13: a quieter screen
- In play there is only the clock, top left. The form and ability keys, the
  movement keys, and the par, best, ghost, speed, deaths and pearl under the
  clock are gone; the pause menu still has the time, best, par and deaths.
- The level select's Settings button is a gear in the top right corner, and
  neither it nor the pause menu lists its keys any more.
- The "Control hints" setting is now "Tips", the only hints left.

## Next up

- Play levels 1-5 by hand and retune the pars: they come from the scripted routes.
- Try the gamepad on real hardware (Xbox and PlayStation, Linux and Windows)
  with `--padcheck`, then a level, then rebinding from the pad alone
- Level editor: selecting several things at once, and making new levels in it
- macOS gamepads (would need IOKit through `java.lang.foreign`)
