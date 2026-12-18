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

## Next up

- Level 7 finale combining wisps, braziers and currents
- Gamepad support
- Colour-blind check of the brazier/gate gem palette
