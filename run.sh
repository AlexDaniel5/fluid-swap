#!/usr/bin/env bash
# Build and run Fluid Swap.
#   ./run.sh             -> compile + launch the game (level-select menu)
#   ./run.sh lvl1        -> compile + launch straight into level 1 (lvl2, lvl3, ...)
#   ./run.sh --debug     -> as above, with hitboxes drawn
#   ./run.sh test        -> compile + run the headless collision, audio, controls and feature tests
#   ./run.sh jar         -> build dist/FluidSwap.jar: one file with the game, its levels
#                           and sounds, playable with a double-click on any Java 17+
set -e
cd "$(dirname "$0")"

if [ "$1" = "jar" ]; then
  rm -rf dist/classes && mkdir -p dist/classes
  # The game only (no tests), compiled for Java 17 so it runs on any 17+ runtime.
  javac --release 17 -d dist/classes $(ls src/fluidswap/*.java | grep -v 'Test\.java$')
  rm -f dist/FluidSwap.jar
  jar --create --file dist/FluidSwap.jar --main-class fluidswap.Main \
      -C dist/classes . levels assets
  rm -rf dist/classes
  echo "Built dist/FluidSwap.jar ($(du -h dist/FluidSwap.jar | cut -f1)). Run it with a double-click, or:"
  echo "  java -jar dist/FluidSwap.jar [lvlN] [--debug]"
  exit 0
fi

javac -d out src/fluidswap/*.java

if [ "$1" = "test" ]; then
  java -cp out fluidswap.CollisionTest
  java -cp out fluidswap.AudioTest
  java -cp out fluidswap.ControlsTest
  java -cp out fluidswap.FeatureTest
else
  java -cp out fluidswap.Main "$@"
fi
