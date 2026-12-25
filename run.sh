#!/usr/bin/env bash
# Build and run Fluid Swap.
#   ./run.sh             -> compile + launch the game (level-select menu)
#   ./run.sh lvl1        -> compile + launch straight into level 1 (lvl2, lvl3, ...)
#   ./run.sh --debug     -> as above, with hitboxes drawn (F2 opens the level editor)
#   ./run.sh --padcheck  -> no window: print what a plugged-in gamepad reads
#   ./run.sh test        -> compile + run the headless tests (collision, audio, controls, route, feature, panel, editor)
#   ./run.sh jar         -> build dist/FluidSwap.jar: one file with the game, its levels
#                           and sounds, playable with a double-click on any Java 17+
set -e
cd "$(dirname "$0")"

# Java 22+ reads Windows gamepads through java.lang.foreign (XInput); let it do
# so without a warning. Older Javas don't need (or know) the flag.
JAVA_FLAGS=()
if [ "$(java -XshowSettings:properties -version 2>&1 | awk -F'= ' '/java.specification.version/ {print $2}')" -ge 22 ] 2>/dev/null; then
  JAVA_FLAGS=(--enable-native-access=ALL-UNNAMED)
fi

if [ "$1" = "jar" ]; then
  rm -rf dist/classes && mkdir -p dist/classes
  # The game only (no tests), compiled for Java 17 so it runs on any 17+ runtime.
  javac --release 17 -d dist/classes $(ls src/fluidswap/*.java | grep -v 'Test\.java$')
  rm -f dist/FluidSwap.jar
  # Enable-Native-Access: as JAVA_FLAGS above, for a double-clicked JAR (Java 22+; older ones ignore it).
  printf 'Enable-Native-Access: ALL-UNNAMED\n' > dist/manifest.txt
  jar --create --file dist/FluidSwap.jar --main-class fluidswap.Main --manifest dist/manifest.txt \
      -C dist/classes . levels assets
  rm -f dist/manifest.txt
  rm -rf dist/classes
  echo "Built dist/FluidSwap.jar ($(du -h dist/FluidSwap.jar | cut -f1)). Run it with a double-click, or:"
  echo "  java -jar dist/FluidSwap.jar [lvlN] [--debug]"
  exit 0
fi

javac -d out src/fluidswap/*.java

if [ "$1" = "test" ]; then
  java "${JAVA_FLAGS[@]}" -cp out fluidswap.CollisionTest
  java "${JAVA_FLAGS[@]}" -cp out fluidswap.AudioTest
  java "${JAVA_FLAGS[@]}" -cp out fluidswap.ControlsTest
  java "${JAVA_FLAGS[@]}" -cp out fluidswap.RouteTest
  java "${JAVA_FLAGS[@]}" -cp out fluidswap.FeatureTest
  java "${JAVA_FLAGS[@]}" -cp out fluidswap.PanelTest
  java "${JAVA_FLAGS[@]}" -cp out fluidswap.EditorTest
else
  java "${JAVA_FLAGS[@]}" -cp out fluidswap.Main "$@"
fi
