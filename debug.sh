#!/usr/bin/env bash
# Build and run Fluid Swap in debug mode: every collision hitbox and trigger
# region is outlined in green while you play (H toggles the overlay in-game,
# F5 reloads the current level from levels/levelN.txt after you edit it, and
# F2 edits it in the game).
set -e
cd "$(dirname "$0")"

javac -d out src/fluidswap/*.java
# See run.sh: lets Java 22+ read Windows gamepads without a warning.
JAVA_FLAGS=()
if [ "$(java -XshowSettings:properties -version 2>&1 | awk -F'= ' '/java.specification.version/ {print $2}')" -ge 22 ] 2>/dev/null; then
  JAVA_FLAGS=(--enable-native-access=ALL-UNNAMED)
fi
java "${JAVA_FLAGS[@]}" -cp out fluidswap.Main --debug "$@"
