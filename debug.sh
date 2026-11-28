#!/usr/bin/env bash
# Build and run Fluid Swap in debug mode: every collision hitbox and trigger
# region is outlined in green while you play (H toggles the overlay in-game).
set -e
cd "$(dirname "$0")"

javac -d out src/fluidswap/*.java
java -cp out fluidswap.Main --debug "$@"
