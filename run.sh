#!/usr/bin/env bash
# Build and run Fluid Swap.
#   ./run.sh             -> compile + launch the game (level-select menu)
#   ./run.sh lvl1        -> compile + launch straight into level 1 (lvl2, lvl3, ...)
#   ./run.sh --debug     -> as above, with hitboxes drawn
#   ./run.sh test        -> compile + run the headless collision, audio and controls tests
set -e
cd "$(dirname "$0")"

javac -d out src/fluidswap/*.java

if [ "$1" = "test" ]; then
  java -cp out fluidswap.CollisionTest
  java -cp out fluidswap.AudioTest
  java -cp out fluidswap.ControlsTest
else
  java -cp out fluidswap.Main "$@"
fi
