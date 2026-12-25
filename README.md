# Fluid Swap

A tiny 2D game in plain Java (Swing/Java2D — no build tools or dependencies).

The main character is drawn as a **circle** but has a **box (AABB) hitbox**
matching the circle's bounds. It collides with **box-shaped terrain**.
Terrain blocks come in two visual flavors (collision is identical AABB for all):
- `SOLID` — plain marble brickwork (the boundary walls)
- `GRASS` — ornate marble ledge: gilded capstone, finials and hanging pendants
  (the main platform terrain; the enum name predates the art style)
- `CRACKED` — fractured marble. Solid to walk on, but a **ground slam** that
  lands only on cracked blocks smashes them and you keep falling (see
  *Cracked blocks* below)

The map also has **water** regions (non-solid). Movement speed depends on the
medium the character is in:
- **Land** (grounded) — slowest (`LAND_SPEED = 140`)
- **Air** — medium (`AIR_SPEED = 240`)
- **Water** — fastest (`WATER_SPEED = 420`); gravity is reduced and buoyant.
  Holding up is a *sustained* ascent (`WATER_SWIM_UP_SPEED = 380`), holding down
  a dive; with no input you sink gently. The vertical velocity eases toward its
  target at a fixed `WATER_SWIM_ACCEL = 2000`, so reversing (ascend ⇄ dive) is a
  gradual turn that takes longer the faster you were going — no snap. Breaking
  the surface while holding jump launches you out with a strong burst
  (`WATER_EXIT_JUMP_SPEED = 780`).
- **Waterfall** — a vertical column of falling water you can **cling to and
  climb slowly** (`CLIMB_SPEED = 90`, up *or* down). Gravity is ignored while
  clinging; with no vertical input you slip down gently (`WATERFALL_SLIP = 45`).

There are seven levels. Finishing one shows a **Next Level** button; after the
last level it says **ALL LEVELS COMPLETE!** and **Play Again** returns to
level 1. The level select and the pause menu show the level's name.

**Level 1, "The Floating Pools"** (2800×1700), is one big loop through the
air: up, across the top, and back down. It is bigger than the window, so a
**camera** follows the character (clamped at the world edges). You spawn
inside a **floating square of water** on a **one-way platform** (a thin line
you can swim up through but not sink down through). Below everything is a
bottomless **pit**: fall in and you die and respawn.

1. **The skipping stones.** Burst from the spawn pool across three small
   blocks of water, each a little higher than the last. A stream runs under
   them back to the spawn pool, so a miss costs a few seconds, not a life.
2. **The threaded waterfall.** Two beams jut into it from opposite sides.
   Climb round one, then back round the other, past the urchin sitting on it.
3. **The plunge.** The top pool has no floor. Swim out over the shaft, sink
   through the bottom and fall ~540 px between two urchins into the catch
   pool, then burst out to the flag.

**Level 2, "The Undertow"** (4300×1800), is built on **currents**: pools that
flow (see *Currents* below).

1. **Rapids.** Drop into a tunnel whose current (240 px/s) sweeps you right,
   under one marble baffle and over the next, with an urchin after each.
2. **The river launch.** The rapids speed up to 480 px/s and run off a cliff.
   Hold up and right: you burst out where the roof ends at nearly 900 px/s,
   and that speed carries you over a 360 px gap that a burst out of still
   water falls well short of.
3. **The whirlpool.** Four currents chase each other round a pillar, all too
   strong to swim against. The only way out is a hole in the right wall that
   has a current of its own pushing back. **Dash** through it as you are swept
   past. If you miss, the whirlpool takes you round for another go.
4. **Backflow.** Past the hole, a tunnel flows against you (520 px/s), faster
   than you can swim (`WATER_SPEED = 420`). Dash upstream (the dash ignores
   the current and refills in water), over one baffle and under the next.
5. **Geyser.** An upwelling column (600 px/s) flings you up to the flag.

**Level 3, "The Sunken Stair"** (4200×1800), is about the dash and the slam,
and goes downhill all the way:

1. **Dash gap.** 280 px. A plain jump carries about 190, so jump, then dash.
2. **The broken tower.** Three `CRACKED` floors in a column, beside a wall far
   too tall to jump. Jump and slam (T) once, and you crash through all three.
   The fourth floor is only cracked on its left: line the slam up down the
   left side and it goes too. Otherwise step over and slam again.
3. **Cistern.** Swim under the tower's wall and over two urchins, then burst
   out onto the ledge.
4. **The needle's eye.** A pillar stands in the void with a small window in
   it, level with the top of a jump. Jump, and dash straight through at the
   peak.
5. **The curtains.** Three thin waterfalls hang over the abyss, 300 px apart.
   Clinging to a waterfall refills the dash, so dash from one to the next,
   each hanging lower than the last, and on to the flag.

**Level 4, "The Tempered Vault"** (4050×1800), is the level of the form
toggle (**E**, see *Forms* below), first on solid ground and then in mid-air:

1. **Lava pit.** Too wide to jump and dash. Become the fireball before you
   step off, and swim it.
2. **The layered shaft.** Water, lava and water hang one under another with
   200 px of air between them. Sink out of the bottom of each layer and switch
   as you fall: you have about a third of a second.
3. **The stepping pools.** Four small pools over the void, lava and water by
   turns. Burst, switch in the air, land, burst again.
4. **The tempering tower.** The shaft turned upside down. Burst up out of the
   water, switch, catch the lava hanging above, burst out of that, switch
   again, and out of the top onto the flag. The gaps are 180 px, just within
   a burst's reach.

**Level 5, "The Crucible"** (4200×1800), closes out the first five levels.
Each stage combines two or more of the earlier mechanics:

1. **Cracked lids over lava.** A wall to the sky blocks the ledge. Press **E**
   for the fireball, jump, and slam through both lids.
2. **Lava backflow.** The lava runs back toward the lids (520 px/s), faster
   than you can swim. Dash upstream, over the first baffle and under the
   second.
3. **The geyser and the curtain.** The lava geyser (600 px/s) flings you up
   beside a waterfall. Switch to the water ball in the air, catch the
   waterfall and climb it to the ledge, which is above the geyser's reach.
4. **The steam lock.** A pool of water stands on a cracked floor, with lava a
   long way below. Slam through the floor and switch to the fireball while
   you fall.
5. **The burning river.** Level 2's launch again, in lava, with a waterfall
   hanging across the leap: burst out at full speed, switch in the air, and
   fly through it onto the flag.

Lava currents draw as yellow-hot flow lines.

**Level 6, "The Ember Gallery"** (4600×1600), introduces braziers, gates and
void wisps (see *Braziers & gates* and *Void wisps* below), one idea at a time:

1. **The first gate.** A gate bars the spawn ledge. Its brazier is just in
   front of it: press **E** for the fireball and touch the brazier to light
   it. The gate lifts.
2. **Lava, then a dark gate.** Swim a lava pit as the fireball. On the ledge
   beyond, a lit brazier keeps a gate shut (its sigil sits on a black plaque:
   it opens when its brazier is *dark*). Press **E** for the water ball and
   douse it.
3. **The first void** (400 px, wider than a jump and a dash). A wisp hovers
   low in it. Jump, **slam** onto it, and dash off the bounce to the far ledge.
4. **The wide void** (640 px). Pop a hovering wisp, dash, then slam onto a
   second wisp patrolling up and down, and dash off that one to the far ledge.
5. **The flag's gate** needs both of its braziers lit. One is on the ledge.
   The other is on a shelf 200 px up, above a jump's reach. As the fireball,
   jump over the wisp hovering beside it, slam onto it, and bounce up to
   the shelf.

Each stage has a lantern after it. The level's pearl hangs above the
patrolling wisp: only a pop at the very top of its path (a window of about a
quarter-second) bounces you high enough, and you must rise straight up
from it before dashing on.

**Level 7, "The Eternal Hearth"** (5500×1700), is the finale. Each stage
mixes two earlier ideas:

1. **The geyser brazier.** Gate *a* bars the way, and its brazier stands on a
   shelf 220 px up. As the fireball, drop into the still lava basin, swim
   under the pillar into the foot of a lava geyser and ride it up to the
   shelf. Dropped into the geyser from the top, it only gives a normal
   burst: you can't dive against it.
2. **The ember river.** A lava river flows back toward you (520 px/s), and
   its far bank is 220 px above it, out of a burst's reach. Hop its two
   wisps: slam, bounce, dash, slam, bounce, dash. As the fireball, a fall
   only costs time, because the river sweeps you back to the near bank to
   climb out. Stay under until you're past the first wisp.
3. **The flooded vault.** A lit brazier keeps a dark gate shut, so douse it
   as the water ball. Then drop into rapids (240 px/s) that sweep you right.
   Pass under a wisp by the roof, over one by the floor, and into a water
   geyser that throws you up to the last ledge.
4. **The last flame.** The flag's gate needs its brazier lit: one more
   switch to the fireball.

There are lanterns after the shelf's gate, on the far bank and at the top of
the last geyser.

`RouteTest` plays every level with a scripted route, so a layout change that
breaks one fails the tests. It also withholds each level's key move:
- Level 1: a missed stone drops you in the stream, which carries you back.
- Level 2: without dashing you never leave the whirlpool (and it never kills
  you), and the launch needs the river's speed.
- Level 3: without the first dash you fall in the gap, without the curtains'
  dashes you fall between them, and no plain jump gets through the needle's eye.
- Level 4: a route that never presses **E** dies in the first lava pit, and
  holding one form is fatal in both the shaft and the tower.
- Level 5: the route stops pressing **E** after 0, 1, 2 or 3 switches. It then
  boils under the lids, is doused by the curtain, boils under the steam lock,
  or is doused in the last leap. Without dashing it never gets up the backflow.

## Requirements

**To just play** the built JAR (see [Playable JAR](#playable-jar)), any Java
**runtime** 17 or newer is enough (e.g. Eclipse Temurin JRE 17+); nothing else.

**To build** the game, you need a **Java Development Kit (JDK) 17 or newer** — the one that provides
`javac`, not just a Java runtime. There are no other dependencies.

- **Ubuntu / Debian / WSL:** install the *full* JDK, not the `-headless` one:
  ```bash
  sudo apt update
  sudo apt install -y openjdk-21-jdk
  javac -version     # should print javac 21.x (or 17+)
  ```
  The `-headless` package has no window support, so the game fails with
  `HeadlessException: No X11 DISPLAY variable was set`. If you installed it
  first, `sudo apt install openjdk-21-jdk` replaces it.
- **macOS / Windows:** install a JDK 17+ (e.g. Eclipse Temurin) and make sure
  `javac -version` works in your terminal.
- **WSL:** the game opens its window through WSLg (Windows 11). Check that
  `echo $DISPLAY` prints something like `:0`. On Windows 10 you need an X
  server such as VcXsrv and to set `DISPLAY` yourself.

## Run

```bash
./run.sh              # build + launch the game at the level-select menu
./run.sh lvl1         # build + launch straight into level 1 (lvl2, lvl3, ... likewise)
./run.sh --debug      # menu, with every hitbox drawn
./run.sh lvl2 --debug # any combination of the above
./run.sh test         # build + run the headless tests (collision, audio, controls, routes, features, panel, editor)
./debug.sh            # same as ./run.sh --debug (H toggles the overlay, F5 reloads the level file, F2 edits it)
./run.sh jar          # build dist/FluidSwap.jar, a single file to share and play
```

### Playable JAR

`./run.sh jar` builds `dist/FluidSwap.jar`, one file of about 2 MB with the
game, its level files and its sounds inside. Anyone with Java 17 or newer
installed (a runtime is enough, no JDK or `javac`) can play it:

- **Double-click** it in Windows Explorer, macOS Finder or most Linux file
  managers. Java's installer usually sets this up; if the file opens as an
  archive instead, open it with Java (on macOS: right-click, Open).
- **Or** run `java -jar FluidSwap.jar`, with the same options as `run.sh`
  (`lvl3`, `--debug`).

The classes are compiled with `--release 17`, so the JAR runs on Java 17
even when built with a newer JDK, and the tests are left out. A `levels`
folder next to the JAR overrides the bundled levels, so you can share edited
or new levels without rebuilding. Settings and best times are saved per user
as usual. If the game can't start (no level files), it says so in a dialog,
since a double-clicked JAR has no terminal.

The **level-select menu** shows one numbered card per level, with the selected
level's name, best time, par, medal and pearl below. Press a level's number
key (1–9, or the keypad), pick it with the arrow keys and **Enter**, or click
it. The **gear** at the top right opens the settings (or press **S**, or **↑** from
the first row; **C** goes straight to the controls). The menu starts on
the first level you haven't finished. Levels are numbered 1–7 in the order of
the sections below.

Debug mode draws every hitbox as a green outline while you play: blocks,
platforms, water, waterfalls, hazards, the finish, urchins and the player.
**F5** reloads the current level from its file (see [Level files](#level-files)),
and **F2** opens it in the [level editor](#level-editor).

Or manually:

```bash
javac -d out src/fluidswap/*.java
java -cp out fluidswap.Main                # menu (add lvl1..lvl7 and/or --debug)
java -cp out fluidswap.Main lvl1 --debug
java -cp out fluidswap.CollisionTest       # tests
java -cp out fluidswap.AudioTest           # audio tests (no sound device needed)
java -cp out fluidswap.ControlsTest        # key rebinding and gamepad tests
java -cp out fluidswap.RouteTest           # a scripted route through every level, and what each one needs
java -cp out fluidswap.FeatureTest         # checkpoints, ghosts, records, enemies and the other newer systems
java -cp out fluidswap.PanelTest           # the whole panel: records across restarts, game speed, and the view at every window size
java -cp out fluidswap.EditorTest          # the level editor
```

**Tests on GitHub.** `.github/workflows/test.yml` runs `./run.sh test` and
builds the JAR on every push and pull request, on Java 17, 21 and 25.

Controls: **A/D** or **←/→** to move, **Space / W / ↑** to jump / swim up /
climb a waterfall up, **S / ↓** to climb a waterfall down, **F** to dash,
**T** to ground slam, **E** to switch form, **Esc** (or **P**) to pause.
Audio: **M** mute, **- / +** master volume, **[ / ]** effects volume (menu or
in-game). **F11** toggles fullscreen (a borderless window covering the screen;
see [Window sizes](#window-sizes)). These are the default gameplay keys; they
can all be changed.

**Jump height.** Holding jump gives the full jump (about 144 px). Letting go
while you're still rising cuts the jump short (`JUMP_CUT_SPEED = 400`), so a
tap is a hop of about 45 px. Each press jumps once: to jump again, press again
(up to 0.1 s before landing will do). Only jumps off the ground are cut: surface
bursts, geysers, slam bounces and wisp bounces always go their full height.

**Rebinding.** Open **Settings**, then the **Controls** tab (**C** on the
level select goes straight there). Each action has three slots for keys and two
for gamepad buttons. Click a slot, or pick it with the arrow keys and Enter,
then press the new key or button. Backspace or Delete empties a slot, and Esc
cancels or goes back. From the pad, **A** picks a slot, **X** empties it and
**Start** cancels. A key or button does only one thing: if it is already used
elsewhere, the two slots swap. The game refuses to leave an action with
nothing, and it keeps some keys for itself: Esc and P (pause), Enter and R
(the victory screen's button, and restarting), and the audio keys M, - / +
and [ / ]. On the pad, Start always pauses and the stick always moves.
Changes are saved straight away with the other settings, and **Reset to
defaults** brings back the keys and buttons listed here. The levels' tips
always name your current ones (the first for each action). (`Bindings` has
the rules, `Keymap` and `Padmap` the keys and buttons, `InputState` and
`PadControls` turn presses into `World.Input` calls through them, and
`ControlsPage` is the tab.)

**Gamepad.** Plug one in at any time (a toast confirms it); a keyboard
still works alongside it.

| In a level, unless you change them | |
|---|---|
| D-pad or left stick | move (down climbs down a waterfall) |
| **A** (cross) or D-pad up | jump / swim up / climb up |
| **X** (square) or **RB** | dash |
| **B** (circle) | ground slam |
| **Y** (triangle) or **LB** | switch form |
| **Start** | pause |
| **A** on the end screens | next level / carry on |

In the menus the D-pad or stick moves the highlight, **A** chooses, and
**B**, **Start** or **Back** goes back (or resumes). **LB** and **RB** change tab
in the settings. While you use the pad, the on-screen hints name its buttons
instead of the keys. Pulling the pad out
mid-level pauses the game. What the buttons do in a level can be changed (see
**Rebinding**, above); in the menus they're fixed.

Java has no gamepad API, and the game uses no libraries, so it reads pads
itself (`Gamepad`, `PadControls`):

- **Linux:** the kernel's joystick device (`/dev/input/js0`–`js3`), which
  your user can normally read. Xbox-style pads and PlayStation pads are told
  apart by name, so A/cross jumps on both.
- **Windows:** XInput, which covers Xbox pads and most others. The game calls
  it through Java's foreign function API, so this needs **Java 22 or newer**.
  (On Java 17–21 the game runs without the pad, and says why in the terminal.)
  `run.sh` and the JAR enable native access, so Java doesn't warn about it.
- **macOS:** not supported.

**Checking a pad.** `./run.sh --padcheck` (or `java -jar FluidSwap.jar
--padcheck`, adding `--enable-native-access=ALL-UNNAMED` before `-jar` on
Windows) opens no window. It reads the pad the way the game does and prints
a line each time the input changes: the buttons held (in Xbox names), the
stick, and what they do in a level, e.g.

```
Connected: Microsoft X-Box 360 pad
A RB                               stick +0.00 +0.00   -> JUMP, DASH
```

Press each button in turn. If a line names the wrong button, for example
cross printing `B`, the pad's layout isn't being detected. Report the
`Connected:` name.

**Pause menu.** Esc opens it mid-level, and so does clicking away from the
window. The world freezes, and the menu offers **Resume**, **Restart level**,
**Settings** and **Level select**, under the run so far. Click a button, or use ↑/↓ and Enter. Esc resumes and R restarts.

**Game loop.** `GamePanel` advances the world in fixed 1/60 s steps (the same
step the tests use), running as many as real time calls for. The game runs at
the same speed on every machine, even when a wake comes late. After a long
stall, such as dragging the window, it skips the lost time instead of
running it all at once. A loop thread sleeps until each step is due
(`FrameClock`) and then has Swing run it and draw, so the game wakes 60
times a second and no more. Drawing is most of the CPU it uses, so while the
window is in the background it draws at a quarter of the rate, and while
it's minimised it doesn't draw at all. A background window uses about half
the CPU it did.

## Sound

Every action has its own sound, synthesized for the game (no sampled or
third-party audio). The files are in `assets/sfx/` and are generated by
`tools/SfxGen.java`. Run `java tools/SfxGen.java` from the project root to
rebuild them; fixed seeds make the output identical each time.

| Moment | Sound |
|--------|-------|
| Jump | a bubble "bloop" (water ball, 3 takes) or a flame "fwip" (fireball, 2 takes) |
| Landing | a soft marble tap, louder and lower the harder you land (silent on pool floors and gentle steps) |
| Dash | a void whoosh (2 takes) |
| Slam | a falling whoosh, then a heavy thud with ringing marble, or a muffled thump and bubbles on a pool floor |
| Cracked slab smashed | a crunch and a rain of marble chunks |
| Into / out of water | a deep plunk / a spray with droplets pattering back, scaled by speed |
| Into lava | a thick gloop and crackle |
| Waterfall | a spray as you catch hold, and a quiet rush while you cling (fades out when you let go) |
| Form switch | an ignition "fwoomp" (to fire) or a cool glassy fall and bubbles (to water) |
| Death | a sinking glide into the void (pit), a prick and sour stab (urchin), steam (fireball in water), a boiling sizzle (water ball in lava) |
| Respawn / level start | a soft upward shimmer |
| Pearl picked up | a quick, high glassy sparkle |
| Checkpoint lit | a soft breath of flame catching, then a warm two-note bell |
| Wisp popped | a hollow rising "thoop", air rushing out and a glint |
| Snuffed by a wisp | a cold, sinking exhale over a sour, beating hum |
| Brazier lit / doused | a short flame "fwoomp" with crackles / a hiss of steam |
| Gate moving | a stone grind ending in a heavy clank |
| Level complete | a glassy chime run; the last level gets a longer fanfare |
| Menus | a tick on hover, a two-note bell on select, ticks on volume changes |

All playback goes through `AudioManager`. It preloads every sound and mixes
them in software on one output line on a background thread, so the game
loop never waits on audio. Per sound (`Sfx`) it applies a mix level, random
pitch variation, a retrigger cooldown and a cap on simultaneous copies, plus a
global cap of 16 voices. After each step, `GameAudio` plays a sound for each of the
`World`'s events (see [World events](#world-events)), just as the view spawns
its particle effects from them. `World` itself has no audio code.

**Music.** Each screen has its own background theme, generated live in the
mixer (`Music.java`; no audio files). A theme is a slow chord progression on
a soft pad and a sine bass, with celesta-like bells picking out an arpeggio
through a dotted-eighth echo. **Menu** is sparse and still. **Palace** (water
levels) is brighter. **Ember** (any level with lava) is a darker minor
progression, a little quicker. Each theme comes from a fixed seed, so it always
plays the same way. Changing screens crossfades over two seconds, pausing ducks
the music by about 10 dB, and it costs a few percent of one core.

**Settings.** The **Sound** tab of the settings has master, effects and music
volume (ten steps each: ←/→, or click or drag the bar) and a sound on/off
switch. Master scales everything; effects and music each scale their own part. The hotkeys above work everywhere, and a short message confirms
the change. Settings are saved as you
change them (`Settings.java`, using Java's built-in `Preferences`: a small
file under `~/.java/.userPrefs/fluidswap` on Linux and macOS, the registry on
Windows) and restored on the next launch. If they can't be saved, the game
prints one line and keeps them for the session.

**No sound?** If Java finds no audio device, the game prints one line
(`[audio] No sound output device available…`) and runs silently. A missing
sound file only silences that effect. On **WSL**, Java Sound talks to ALSA,
which isn't connected to WSLg's PulseAudio by default. To connect them:
```bash
sudo apt install -y libasound2-plugins
printf 'pcm.!default { type pulse }\nctl.!default { type pulse }\n' > ~/.asoundrc
```

## Forms

The character has two forms. **E** toggles between them, and the orb's
look shows which it is.

- **Water ball** (the default, and where every life starts). It swims in
  water. Lava kills it on contact.
- **Fireball.** A flame-licked orb that swims in lava. Water and waterfalls
  kill it on contact.

The forms differ only in how they look and which liquid they survive. Their
size, movement, dash and slam are identical. A death uses the same respawn as
every other hazard, and that respawn returns you to the water ball.
Switching into the wrong liquid, even while already inside it, is fatal.
When a switch right where you are would kill you, a dotted ring in the other
form's colour pulses around the orb
(`World.formSwitchUnsafe()`).

## Checkpoints

Every level has **checkpoint lanterns** (`checkpoint x y` in a level file):
small gilded lanterns on marble posts, set on the safe ledges between stages.
Levels 1, 2 and 5 have one, levels 3 and 4 two, levels 6 and 7 three. Walking or jumping past one **lights** it, with a warm chime,
a fountain of gold motes and a `CHECKPOINT` toast. From then on:

- **Every death respawns at its foot**, not at the level's spawn. That
  includes an urchin's sting: there is no button to press. Every life still starts as the water ball.
- **A carried pearl is banked.** Bring a pearl to a lantern and it stays with
  you through later deaths (the toast says `CHECKPOINT - PEARL SAFE`). You
  still have to reach the flag with it.
- Smashed `CRACKED` slabs are mended on every respawn, as before. The
  lanterns stand past the slabs, so a mended slab never blocks the way back.

**Restart level** (pause menu) puts every lantern out and drops even a
banked pearl. The validator checks each checkpoint the way it checks the
spawn: it must stand exactly on a block top, clear of terrain, hazards, pools
and waterfalls.

**Deaths.** The pause menu counts the run's deaths. The victory screen shows
the count, or `Deathless!` in gold.

## Braziers & gates

A **brazier** (`brazier x y id [lit]`) is a gilded marble bowl on a short
stand. The **fireball lights** it by touching it; the **water ball douses**
it. Each brazier drives the **gates** (`gate x y w h id [unlit]`) that share
its id: marble portcullises that are solid while shut and lift into their
lintel when open.

- A gate opens while **every** brazier with its id is lit. A gate marked
  `unlit` is the reverse: it opens while **none** is lit. Its sigil sits on a
  black plaque instead of a marble one, so you can tell at a glance.
- Braziers and their gates share a **sigil**: a shape in a colour (circle,
  triangle, square, diamond, plus, hourglass), on the bowl's front and on the
  gate's lintel. So in a room with several sets you can see which bowl drives
  which gate, and the pairing never rests on colour alone. The ids in a level
  get the sigils in the order they first appear, so no two sets in a level
  share one. The colours are the Okabe-Ito set, picked to stay apart with
  colour blindness. `FeatureTest` checks this: it simulates protanopia,
  deuteranopia and tritanopia and requires every pair of colours to stay
  clearly apart (the old gem colours failed it).
- A gate **never shuts on the player**. If its braziers change while you
  stand in the gateway, it waits until you're clear.
- Every respawn puts the braziers back as the level file set them, and the
  gates with them, the way smashed slabs are mended.
- A shut gate is solid terrain in every way. A slam bounces off it rather
  than breaking it.

The validator checks that every brazier drives a gate, every gate has a
brazier, braziers stand on a block top, gates don't overlap blocks or sit on
the spawn or a checkpoint, and a level has no more ids than there are
sigils (six).

## Void wisps

A **wisp** (`wisp x y` hovering, or `wisp x1 y1 x2 y2 period [phase]`
patrolling) is a drifting knot of the void with two cold eyes and a smoke
trail. It eases back and forth between its two points over `period` seconds
(`phase`, 0..1, offsets where it starts).

- **Touching it is fatal** (`Snuffed out by a wisp…`), and you respawn on
  your own like after a fall.
- A **slam landing on it from above pops it** instead. You bounce up a full
  jump's height (`WISP_BOUNCE_SPEED`), and the bounce **refills the dash
  and the slam**, so wisps can be chained across a void: slam, bounce,
  dash, slam the next one.
- A popped wisp reforms 2.5 s later (a ring of dots tightens where it will
  appear), and on every respawn.
- Wisps move on the world's own clock, so every attempt at a level plays out
  the same way. That keeps ghosts honest and makes timing learnable.

## Hidden pearls

Each level hides one **pearl**, off the main route, that only an expert move
reaches. Touching it picks it up, and it then trails behind the orb. A carried
pearl is **dropped if you die**: it goes back to its spot, so you can't grab
it and fall into the pit. It only counts once you **reach the flag** with it.
Restarting also drops it.

| Level | Where | What it takes |
|-------|-------|---------------|
| 1 | In the air left of the top pool, high over the stones | Burst out of the pool near its left edge, drifting left, and **dash** left at the top of the rise. You fall back onto the stones or into the stream, and climb again. |
| 2 | A still-water alcove cut into the backflow tunnel's roof, closed above | **Dash** upstream past the hole, then hold up and right and let the current carry you back under it until you rise in. |
| 3 | A sealed pocket under a `CRACKED` tile in the cistern floor, between the two urchins | Line up between the urchins, dive, and **slam** underwater to break the tile. Swim back up out of the pocket. |
| 4 | Under a marble bell full of water, hanging over the second lava pool | Burst straight up out of the lava and **switch to the water ball in mid-air** to rise into the bell. Then sink back out of it and **switch to the fireball** before the lava. |
| 5 | A water pocket under a `CRACKED` tile in the still lava below the steam lock | As the fireball, dive to the tile and **slam** through it. **Switch to the water ball while falling** through the air gap and into the pocket. Then **burst** back up and **switch to the fireball in mid-air** before you re-enter the lava. Each switch has a window of about a tenth of a second. |
| 6 | Above the patrolling wisp in the wide void | **Slam** onto the wisp at the very top of its path (a window of about a quarter-second), rise straight up off the bounce, then **dash** on to the far ledge. A pop lower down bounces you short. |
| 7 | Over the vault's roof, above a wisp that hovers there | Jump the vault's mouth onto its roof. Jump at the wisp from about 100 px away so you're above it at the peak, **slam** onto it, and rise straight up off the bounce. A plain jump from the roof falls about 30 px short. Then walk back and drop into the mouth. |

Each was placed with the physics in mind, and `RouteTest` plays every
pearl route from spawn to flag. It also checks that the key move is needed:
- Level 1 without the dash misses the pearl.
- Level 3 without the slam can't break the tile.
- Level 4 without the mid-air switch is doused in the bell.
- Level 5 without the first mid-air switch is doused in the pocket, and
  without the second it boils in the pool above.
- Level 6 popping the wisp at the bottom of its path misses the pearl.
- Level 7 without the wisp's bounce can't reach the pearl from the roof.
- No level's main route picks the pearl up by accident.

The view and the saved data:
- The pearl bobs and twinkles. Picking it up throws gold sparkles, plays a
  glassy chime (`pearl_get`) and shows "PEARL! CARRY IT TO THE FLAG".
- While you carry it, it follows the orb. The victory
  screen's pearl line says **Found!** the first time.
- Each level card on the menu shows a gold pearl once found (a dotted ring
  before), and the total (`n/7 pearls`) is under the title.
- A pearl already found shows as a faint ghost in later runs, and you can
  still carry it again.
- Found pearls are saved in the same `Preferences` store as best times, by
  `Settings.recordPearl`.

## Level timer & best times

Every level is timed, for speedrunning. `World.levelTime` counts play time
from the moment the level starts:
- It stops when you land on the flag.
- It keeps running through a death and respawn, so dying costs time. Every
  death costs the same `DEATH_DURATION` (1 s), whatever the cause, and you
  respawn by yourself.
- **Restart level** (pause menu, or **R** on the victory screen) resets it to zero.
- Pausing and the hit-stop freezes don't count, since the timer only
  advances when the world steps.

**Slowed runs.** The **Game speed** setting plays the levels at 50–90% speed. A
run with any part of it slowed saves no best time, medal or ghost, since it
isn't the same challenge, and the victory screen says so. It still counts as
finishing the level (its card reads `Finished`, and the menu moves on to the
next), and a pearl carried home is still found. Slowed down, the level takes exactly the same 1/60 s steps,
only fewer of them a second, so jumps and dashes reach just as far.

The running time is at the top left while you play, and nothing else is.
The victory screen shows the run's time and either **New best!** (with the old
time) or the best and how far behind it you were. The level-select menu shows
each level's best on its card, and the pause menu shows the current time,
the best, the par and the deaths.

Best times are saved per level (in milliseconds) in the same `Preferences`
store as the audio settings, by `Settings.recordTime`. If the store isn't
available, bests last until the game closes. To clear them all on Linux or
macOS, delete `~/.java/.userPrefs/fluidswap` (this also resets the audio
settings and found pearls).

**Changed levels.** A best time or a found pearl belongs to the layout it was
set on. The saved key has the level's number and the layout's
[fingerprint](#ghosts-splits--medals) (`best.lvl3.a05f8543`), so editing a
level starts its records afresh, and putting the layout back brings the old
ones back. Changing only its name, par, tips or comments keeps them. The level select
says `This level has changed since you finished it` where that is why there's
no best.

Versions before this saved records by level number alone, with nothing to say
which layout they were set on. Those entries are never changed or deleted. At
each start `Settings.importOldRecords` copies over the ones that are certainly
of the current layout: a time whose ghost carries its fingerprint, and
everything on levels 6 and 7, which have never been rebuilt.

## Ghosts, splits & medals

**Ghost.** Your fastest run of each level races you as a hollow,
translucent orb in the form it was in, with a slowly turning ring of dots.
It vanishes while that run was dead and fades out a moment after it reached
the flag. **Best-run ghost** in the
settings hides it.

- `Ghost.Recorder` samples the player 30 times per second of **level time**,
  not real time, so pauses and hit-stop don't skew it. Playback looks up the sample at the current run's level time.
- A run becomes the level's ghost if it's the first finish or faster than
  the ghost. It's saved in `~/.fluidswap/ghosts/levelN-<fingerprint>.ghost`
  (about 5 bytes per sample, so ~10 KB for a minute), or under
  `-Dfluidswap.home=<folder>`. Older versions' `levelN.ghost` files are still
  read, and left alone.
- Each ghost carries a **fingerprint** of its level's layout: a CRC of the
  level written out canonically, ignoring its name, par, tips and comments. Edit
  the layout and old ghosts are ignored instead of drifting through walls. It
  is of the level as built, so smashed slabs and restarts don't affect it.

**Splits.** The ghost remembers when it lit each checkpoint. Lighting one
yourself shows how far ahead (`CHECKPOINT   -0.42`) or behind (`+1.05`)
you are. The victory screen gives the difference for the whole run.

**Medals.** Each level file can give a `par` time. A best time at or under
par earns **gold**, within 1.5× par **silver**, and any finish **bronze**.
Medals show on the level cards (top-left, with the pearl top-right), the
menu counts `n/7 gold`, and the pause menu shows the par. The victory screen names
the medal, with a `!` when it's better than the level had.

| Level | Par |
|-------|-----|
| 1 | 0:12.00 |
| 2 | 0:11.00 |
| 3 | 0:15.00 |
| 4 | 0:18.00 |
| 5 | 0:16.00 |
| 6 | 0:20.00 |
| 7 | 0:25.00 |

The pars sit just under what the scripted test routes take, which wait on
conditions a skilled player doesn't.

## Settings screen

**Settings**, on the level select and the pause menu, holds every option in
three tabs. ↑/↓ pick a row, ←/→ change it, **Tab** goes to the next tab and
**Esc** goes back. Everything is saved as you change it.
- **Sound**: sound on/off, and the master, effects and music volumes.
- **Game**:
  - **Fullscreen** (also **F11**; not remembered between runs).
  - **Game speed**, 50–100%, for more time to react (see
    [Slowed runs](#level-timer--best-times)).
  - **Screen shake** on big hits (off for motion sensitivity; the hit-stop
    freezes stay).
  - **Best-run ghost**.
  - **Tips**: how to do things, at the bottom of the screen where a level first
    needs them.
- **Controls**: the keys and gamepad buttons for each action, and the fixed keys.

**The HUD.** In play there is only the clock, top left, and now and then a tip
at the bottom. Everything else about the run is on the pause menu. Debug mode
adds what you're moving through and the speed it allows.

## Window sizes

Every window shows about the same amount of a level, so a bigger screen makes
the game larger, not easier. The levels are designed for a view of 1280x720
world px. `View.fit` picks the largest whole-number zoom that still shows
(at least 95% of) that, and draws each art pixel as a square of exactly that
many screen pixels, so nothing is stretched or blurred.

| Window | Zoom | Shows (world px) | HUD and menus |
|--------|------|------------------|---------------|
| 1280x720 | x4 | 1280x720 | 1x |
| 1366x768 | x4 | 1366x768 | 1x |
| 1600x900 | x5 | 1280x720 | 1x |
| 1920x1080 | x6 | 1280x720 | 1.5x |
| 1920x1200 | x6 | 1280x800 | 1.5x |
| 2560x1440 | x8 | 1280x720 | 2x |
| 3440x1440 | x8 | 1720x720 | 2x |
| 3840x2160 | x12 | 1280x720 | 3x |

- A window that isn't an exact multiple shows a little more to fill the space,
  up to 1728x960. That fills 21:9 and 4:3 screens, and is smaller than every
  level, so the view never shows past a level's edge. Wider than that (32:9),
  or upright, there are bars in the void's colour.
- The menus and HUD grow by whole and half steps, which keeps their lettering
  crisp. In a window under 1040x680 they shrink to fit.
- On a desktop scaled up (Windows' 125% or 150%, a Retina screen) the game works
  in the screen's own pixels, so it is as sharp as on any other.

## Game feel

**Forgiving jumps** (`World`):
- **Coyote time.** For `COYOTE_TIME = 0.08` s after walking off a ledge, a
  jump still works as if you were standing on it. Jumping uses it up, so it
  never gives a second jump, and a slam's bounce doesn't grant it.
- **Jump buffering.** A jump pressed up to `JUMP_BUFFER = 0.10` s before
  landing fires on touchdown instead of being lost. The view also latches each
  key press, so a tap shorter than one frame still counts.

**Impacts** (`GamePanel.onEvent`, view only, so `World` and the tests are unaffected).
Big hits freeze the world for a few frames (hit-stop) and shake the camera,
easing out:

| Event | Hit-stop | Shake |
|-------|----------|-------|
| Slam on a floor | 0.05 s | 7 px |
| Slam on a pool floor | 0.03 s | 3 px |
| Cracked slab smashed | 0.07 s | 10 px |
| Urchin, doused or boiled | 0.10 s | 9 px |
| Fall into the pit | none | 4 px |

The shake is snapped to the art-pixel grid along with the camera, so the
pixel art stays crisp.

## Dash

Pressing **F** fires a dash, inspired by Hollow Knight's: a short, fixed-length
burst in the direction you last moved (`DASH_SPEED = 950` for
`DASH_DURATION = 0.16` s, about 150 px). While dashing, gravity, swimming and
climbing are suspended and input is ignored, so the dash is a dead-straight
line, even off a ledge or across the surface of a pool. It ends early if it
hits a wall. Afterwards speed drops back to the current medium's top speed.

- **One dash in mid-air.** The dash is spent when used and refilled by touching
  the ground, water or a waterfall.
- **Cooldown.** `DASH_COOLDOWN = 0.35` s between dashes.
- **No invulnerability.** Dashing into an urchin or the pit still kills you.
- **One dash per key press.** Holding F doesn't repeat it.

The view draws the orb stretched along the dash, leaves fading void-dark
afterimages behind it, and throws a puff of void smoke where the dash starts.
## Ground slam

Pressing **T** in mid-air (or underwater) slams the orb straight down. Any
upward motion is cancelled and `SLAM_SPEED = 1500` px/s of extra downward speed
is stacked on top of the normal fall. That extra speed decays exponentially
(`SLAM_DECAY_TIME = 0.25` s, or `SLAM_WATER_DECAY_TIME = 0.15` s in water), so
the fall jolts and then eases back to normal. The slam ends once the extra
drops below `SLAM_END_SPEED = 40` px/s.

- **Bounce.** Hitting the ground while the slam is still active bounces you
  once, to 1/3 of a normal jump's height (`SLAM_BOUNCE_SPEED = JUMP_SPEED/√3`,
  about 48 px of rise vs. 144 px for a jump). On a pool floor the bounce is a
  much weaker push (`SLAM_WATER_BOUNCE_SPEED = 150`, about 15 px). A slam that
  has already worn off by the time you land doesn't bounce.
- **One bounce only.** The bounce doesn't refill the slam, so you can't chain
  it into another bounce. It does refill the dash, since you touched the ground.
- **One slam per airtime**, refilled like the dash, plus a `SLAM_COOLDOWN = 0.3` s.
  You can't slam while standing, clinging to a waterfall or dashing, and you
  can't dash mid-slam.

The view squashes the orb tall along the fall and leaves a vertical afterimage
streak. Impact throws marble chips and void dust (or a gentle water churn) and
sends a dotted shockwave out along the floor.

## Currents

A `Water` pool can carry a flow velocity (`flowX`, `flowY` in px/s; still
water is 0, 0). While swimming, every target is measured relative to the
moving water. Horizontal is `moveDir × WATER_SPEED + flowX`, so idling drifts
you at the flow speed. Swim-up and dive targets are shifted by `flowY`, and
idle drag pulls you toward the flow instead of toward rest. Only the pool you
mostly overlap counts. Waterfalls and dashes ignore currents. Leaving the
surface while holding up keeps whichever is faster, your current rise or the
normal exit burst, which is how a geyser launches you. The view draws flowing
pools with streaks that scroll along the current, each with a bright head
pointing downstream.

## Level files

Each level is a plain-text file, `levels/level1.txt`, `level2.txt` and so on.
The folder is the first of: `-Dfluidswap.levels=<folder>` if given, `./levels`,
a `levels` folder next to the compiled classes or the JAR, and finally the
levels bundled inside the JAR.
The game has as many levels as there are files numbered from 1 up, so
dropping in `level8.txt` adds an eighth level to the menu. Each line is a keyword
followed by numbers (px, with y pointing down), and `#` starts a comment:

```
name      The Floating Pools        # shown on the menus
size      2800 1700                 # world width, height (the camera clamps to it)
spawn     540 1080                  # the player's centre at the start of every life
par       10                        # optional: the gold-medal time in seconds

block     x y w h  solid|grass|cracked
water     x y w h  [flowX flowY]    # still, or with a current (px/s)
lava      x y w h  [flowX flowY]
waterfall x y w h                   # should start and end inside pools
platform  x y w                     # one-way: land on it from above, pass up through it
hazard    x y w h                   # the pit
urchin    x y body spine            # centre, shell radius, spine length
finish    x y w h                   # the flag's trigger; a block top must lie inside it
pearl     x y                       # centre of the hidden pearl
checkpoint x y                      # a lantern; once lit, deaths respawn here (player centre)
wisp      x y [x2 y2 period [phase]]  # a void wisp: hovering, or patrolling (round trip in s)
brazier   x y id [lit]              # base centre on a block top; fire lights it, water douses it
gate      x y w h id [unlit]        # solid until every brazier 'id' is lit (unlit: until none is)

hint      x y w h  Jump, then {dash} dash   # a tip, shown while the player is in the box
```

**Tips.** A `hint`'s text shows at the bottom of the screen while the player is
in its box. A control in braces (`{left}`, `{right}`, `{jump}`, `{down}`, `{dash}`,
`{slam}`, `{switch}`) becomes the key or gamepad button it's on. Levels 1–4 and 6
use them where something new is first needed. They aren't part of the layout, so
changing them leaves records alone.

`name`, `size` and `spawn` appear once each, and `par` at most once. Everything else can appear any
number of times, in any order. Plain text rather than JSON or a tile map:
it needs no parser library, takes comments, diffs cleanly, and allows
off-grid coordinates. The levels rely on those (a basin rim at 846, for example).

A level file is read every time its level starts, and is checked on load:
- **Typos** (an unknown keyword, the wrong count of numbers, a bad block
  type, a missing `spawn`) are reported as `levels/level3.txt:12: ...`.
- **Layout problems** come from `LevelValidator`: a spawn inside a block or
  outside the world, overlapping blocks, a finish with nothing to stand on, a
  waterfall that doesn't reach its pools, a buried pearl, a checkpoint that
  isn't standing on a block top or is in terrain, a hazard or a liquid. Each one names the
  line it comes from.

The game won't start a broken level. It stays on the menu, shows the
first line of the error there and prints the whole report to the terminal.
To iterate on a layout, run `./debug.sh lvl3`, edit `levels/level3.txt` and
press **F5**. The level reloads straight away with the hitboxes drawn. Or
edit it in the game, below.

`LevelFile.format()` writes a world back out in the same format (that is what a
fingerprint is taken of). The files come from the old Java builders: a
one-off check confirmed every one rebuilds the same level, object by object.

## Level editor

`./debug.sh lvl3`, then **F2**: the level stops, and you can change it with the
mouse. (**F2** on the level select opens the level picked there.)

| | |
|---|---|
| Click | select what's there (the smallest thing, if they overlap) |
| Drag it, or an edge of it | move or resize, by 10 px (hold **Alt** for 1 px) |
| Choose from the list, then drag in the level | add something, drawn to size |
| Arrows (with **Shift**) | nudge the selection by 10 px (1 px), or move the view |
| Drag anything else, or the right button, or the wheel | move the view (**Shift** + wheel: sideways) |
| **-** / **+** | zoom out and in |
| **Enter** | type over the selected line of the file; **Insert** types a new one |
| **Tab** (with **Shift**) | select the next line (the one before), including the name, size and par |
| **Delete**, **Ctrl+D** | delete, copy |
| **Ctrl+Z**, **Ctrl+Y** | undo, redo |
| **Ctrl+S** | save |
| **F2** | play the level as it is now, from the start; **F2** again comes back |
| **F5** | read the file again |
| **H** | hitboxes on and off |
| **Esc** | let go of the selection, then leave for the level select |

- **It edits the file you'd edit by hand.** Everything in a level is a line of its
  file, and a change rewrites only the numbers it has to, so comments,
  spacing and order stay as they were. A comment that gives coordinates won't
  follow what it describes, though.
- **It only saves levels that work.** `LevelValidator`'s problems show in red as
  you go, and have to be gone before the level is played or saved. A typed
  line that can't be read is refused, with the reason.
- **Unsaved changes** are kept for each level until you quit, and the game asks
  before it loses them. If something else has changed the file since, the first
  **Ctrl+S** warns you instead of saving over it.
- **Playing unsaved changes** saves no time, pearl or ghost. Once saved, the
  level is a new layout, with records of its own (see [Changed levels](#level-timer--best-times)).
- The levels inside the JAR can't be edited. Put a `levels` folder beside it.
- To add a level, copy a file to the next number (`level8.txt`) and start the game again.

`LevelText` is the file's text and how one word of it is changed, `LevelEditor`
the selection, edits, undo and saving, and `EditorScreen` the mouse, the keys
and the drawing.

## World events

`World` keeps its state to itself. Controllers drive it through
`world.input()`: `move(dir)`, `holdUp(b)` and `holdDown(b)` for held
directions, plus `pressJump()`, `pressDash()`, `pressSlam()` and `pressForm()`.
Each press is used up by the next step (a jump press is buffered briefly).
The level's contents (`blocks()`, `waters()`, ...) come back as read-only lists. Death,
finish and timer state are getters (`isDead()`, `deathCause()`,
`isFinished()`, `levelTime()`, ...).

`Player` works the same way. Its state (`x()`, `y()`, `vx()`, `vy()`,
`form()`, `onGround()`, `dashReady()`, `slamBoost()`, ...) is read through
getters. Only `World` changes it as it simulates, through package-private
setters (`setVel`, `moveBy`, `setForm`, ...), which the tests also use to set
up a situation. So the view, the HUD and the audio can read the player but
not move it.

`world.events()` lists what happened during the most recent `step()` as small
records from the sealed `WorldEvent` interface: `Jumped`, `Landed`,
`Dashed`, `SlamStarted`, `SlamBounced`, `BlocksBroken`, `WaterExited`,
`LiquidEntered`, `FormSwitched`, `PearlCollected`, `CheckpointReached`,
`BrazierChanged`, `GateMoved`, `WispPopped`, `Died`,
`Respawned` and `Finished`. Each record carries what a listener needs, such as where the splash is,
what killed the player or the run's time. So the view (`GamePanel`, `Particles`, `Hud`) and
`GameAudio` react to them without reading `World`'s internals. The list is
cleared as each step begins. `restart()` reports nothing (the caller asked
for it); an automatic respawn after a fall reports `Respawned`. The tests
route every step through a helper that logs these events, and count them
instead of reading counters.

## Layout

| File | Role |
|------|------|
| `Player.java` | the character: circle sprite + box hitbox + physics state (read through getters; only `World` changes it) |
| `Block.java` | a box of terrain (with a visual `Type`) |
| `Water.java` | a non-solid water region, optionally with a current |
| `Waterfall.java` | a non-solid vertical column you cling to and climb slowly |
| `Platform.java` | a one-way platform (swim up through, land on top) |
| `Finish.java` | a non-solid goal trigger region (the flag) |
| `Hazard.java` | a non-solid lethal trigger region (the pit) |
| `Pearl.java` | a level's hidden collectible (dropped on death unless banked, counts at the flag) |
| `Ghost.java` | a recorded run (positions over level time, checkpoint splits): recording, playback, file format |
| `GhostStore.java` | the best ghost of each level's layout, in memory and in `~/.fluidswap/ghosts` |
| `Wisp.java` | a void wisp: patrols on the world clock; lethal, but a slam pops it for a bounce |
| `Brazier.java` | an elemental switch: lit by the fireball, doused by the water ball |
| `Gate.java` | a portcullis that is solid until its braziers open it |
| `HintZone.java` | a box in a level where a tip shows, and the tip's text |
| `Checkpoint.java` | a lantern that, once touched, becomes the respawn point and banks a carried pearl |
| `Collision.java` | AABB-vs-AABB detection and resolution |
| `World.java` | the level's contents and the physics step: dashes, slams, pickups, braziers and gates, wisps, checkpoints, completion + death/respawn state (no rendering — testable) |
| `PlayerMotion.java` | how the player moves in each medium (land, air, water, waterfall): steering, jumps, swimming, climbing, and the substepped move that collides with terrain |
| `WorldEvent.java` | what happened during a step (jumped, died, finished, ...), for the view and audio to react to |
| `Level.java` | finds and loads the level files (`build(n)`, `COUNT`, `name(n)`), validating each |
| `LevelFile.java` | the level file format: parser (errors as `file:line`) and writer |
| `levels/levelN.txt` | the level layouts, one plain-text file per level |
| `Main.java` | starts the game window (command-line options) |
| `GamePanel.java` | the Swing panel: fixed-step game loop, which screen is up, routes keys, the mouse and the gamepad, loads levels, turns world events into hit-stop, shake and effects |
| `FrameClock.java` | the game loop's pacing: when each step is due, and a sleep that lands close to it |
| `Sigil.java` | the shape and colour a brazier shares with its gates |
| `Gamepad.java` | reads the first gamepad: Linux joystick devices, or XInput on Windows |
| `PadState.java` | a gamepad's buttons and stick at one moment |
| `PadControls.java` | turns the gamepad into play (through the `Padmap`), menu keys, or a button to bind |
| `PadCheck.java` | `--padcheck`: prints what a real gamepad reads, to check its buttons |
| `NativeCall.java` | calls a C function through `java.lang.foreign` (Java 22+), by reflection so the game still builds for Java 17 |
| `Bindings.java` | what the player has put on each action, and the rules for it: swaps, clearing, saving |
| `Keymap.java` | which keys do what: up to three per action, the defaults, reserved keys |
| `Padmap.java` | which gamepad buttons do what in a level: up to two per action |
| `InputState.java` | the gameplay keys: held state and one-press-per-press latching, applied to `World.Input` through the `Keymap` |
| `SettingsScreen.java` | the settings screen: its tabs, selection and Back button |
| `SettingsPage.java` | what a tab of the settings screen has to do |
| `OptionsPage.java` | a tab of switches and bars (Sound and Game) |
| `ControlsPage.java` | the Controls tab, for rebinding keys and gamepad buttons |
| `Ui.java` | the shared look of the menus and HUD: panels, buttons, keycaps, switches, bars, icons, hint lines |
| `View.java` | how the game fits its window: the whole-number zoom, the part of the window it fills, the interface's scale |
| `Camera.java` | follows the player, clamped to the world, plus screen shake |
| `Particles.java` | the short-lived effects: splashes, smoke, afterimages, shockwaves, sparkles, the carried pearl |
| `Renderer.java` | draws the world into the pixel canvas: backdrop, terrain, actors, particles; the debug hitboxes |
| `Hud.java` | the clock, tips, toasts, fades, and the victory screen |
| `Menu.java` | the level-select and pause menus |
| `EditorScreen.java` | the level editor's screen: its mouse, keys and drawing |
| `LevelEditor.java` | a level being edited: selection, edits, undo, saving |
| `LevelText.java` | a level file's text, changed a word at a time |
| `AudioControls.java` | changes and saves the volumes and mute; the audio hotkeys |
| `PixelArt.java` | the palette, the art grid and pixel text: shared drawing helpers |
| `Settings.java` | saves and restores the settings, the key and button bindings, and each layout's best time and found pearl between runs |
| `CollisionTest.java` | headless assertions that the circle collides with terrain, and the rest of the physics |
| `RouteTest.java` | a scripted route through every level (and every pearl), and checks that each level needs its mechanics |
| `Sfx.java` | the list of sound effects and their mix settings |
| `AudioManager.java` | loads and mixes sounds and the music, volume/mute, graceful failure |
| `Music.java` | the generated background music: three themes, crossfades |
| `GameAudio.java` | turns world events into sounds, once per event |
| `AudioTest.java` | headless audio tests: assets, mixer, every trigger over real level routes |
| `ControlsTest.java` | headless tests of the keys and the gamepad: defaults, rebinding, saving, held keys; the settings screen and level select |
| `FeatureTest.java` | headless tests for the newer systems (checkpoints, ghosts, records, wisps, braziers and sigils, the frame clock), including over the real level routes |
| `PanelTest.java` | headless tests of the whole panel, driven by keys, the mouse and a pad: records across restarts, game speed, and the view at every window size |
| `EditorTest.java` | headless tests of the level editor: its edits, undo and saving, and the screen driven by the mouse and keys |
| `tools/SfxGen.java` | synthesizes the `assets/sfx/*.wav` files |

## Finish stage

On the dry finish platform stands a simple **flag pole** (`Finish` region).
**Landing** on it (the trigger requires `onGround`, so the message waits until
you actually hit the platform rather than grazing the flag mid-jump) enters the
goal: `World.finished` latches on (it can only trigger once), the player is
locked in place with all input ignored, the flag turns green, and the `Hud`
dims the screen with a brief **"LEVEL COMPLETE!"** title.
`Finish` follows the same non-solid trigger-region pattern as `Water` and
`Waterfall`, checked after movement — exactly the slot the engine reserved for
"glowing areas."

## Cracked blocks

A slam that touches down while still active checks every block directly under
the player's feet. If they are all `CRACKED` (and you didn't land on a one-way
platform), they are removed and the slam carries on, so you plunge through.
If any of them is solid, the floor holds and you get the normal bounce. The
exception is an edge: a slam that overhangs the solid floor beside a slab by
`SLAM_EDGE_FORGIVENESS = 10` px or less slides off it and goes through. A
normal landing never breaks them. Smashed blocks are put back on respawn or
restart, so dying can't leave a level permanently open or stuck. The view
draws jagged fractures on the slab and bursts it into marble chunks and dust
when it breaks.

## One-way platforms

Floating water squares rest on a `Platform` — a thin line you can swim/jump
**up through** but not pass **down through**. `World` resolves it specially
using the player's previous-frame foot position: a descending player that was
above the line lands on top (sets `onGround`), while a rising player passes
straight up. It never blocks horizontal movement.

## Atmosphere, the pit & respawn

**Art style.** Everything is pale, white-palace pixel art. `Renderer` draws
the world into a low-res canvas where one canvas pixel is one art pixel
(`PX = 4` screen pixels), with antialiasing off, then scales it up with
nearest-neighbour filtering. The camera snaps to that grid so nothing shimmers.
Text is drawn the same way (rendered small, then scaled up). The palette is
ivory marble, lavender-grey shadow, a touch of pale gold, and the black void as
the only deep tone; the player is a dark orb so it stands out against the white.

Behind the world: a dithered sky gradient, two parallax layers of distant white
spires, soft light shafts and drifting motes of light.

Below the squares is a bottomless **pit** — a full-width lethal `Hazard` band.
Falling into it kills the player: `World.dead` latches, a death burst (dotted ring +
scattering shards) plays while the screen darkens, and after `DEATH_DURATION`
the player **respawns** in the spawn square with motion and medium state reset.
Input is ignored during the sequence, and a short fade-in plays on respawn.
Death uses the same trigger-region pattern as the finish and never fires once
the level is won (finish takes priority).
