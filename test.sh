#!/usr/bin/env bash
# Offline regression suite. Does not contact the network or a device.
set -euo pipefail
cd "$(dirname "$0")"
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
if [[ ! -r build/app.jar ]]; then
  echo 'Run bash build.sh first.' >&2
  exit 1
fi
tests=(TimingTest DanmuParserTest DmCacheTest EpisodeNameTest)
mkdir -p build/tests
javac --release 8 -encoding UTF-8 -cp build/app.jar -d build/tests "${tests[@]/%/.java}"
for suite in "${tests[@]}"; do
  java -cp build/app.jar:build/tests "me.svepisode.floatdm.$suite"
done
