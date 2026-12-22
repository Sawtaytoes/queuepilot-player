#!/usr/bin/env bash
# Builds the three release APKs into build/apk. It runs inside the queuepilot-player-build image
# (tools/Dockerfile) with an SDK that also holds what README.md lists for React Native.
#   build.sh <checkout> [native|rn|all]
set -euo pipefail
source_directory=${1:?Supply an absolute checkout path}
what=${2:-all}
here=$source_directory/benchmarks/home-ui
cd "$here"
mkdir -p build/shared-res/font build/shared-assets build/apk
cp "$source_directory"/android/app/src/main/res/font/outfit* build/shared-res/font/
cp shared/catalog.json build/shared-assets/
[[ -f build/shared-assets/backdrops/b19.jpg ]] || java shared/MakeArt.java build/shared-assets
if [[ $what != rn ]]; then
  "${GRADLE:-gradle}" --no-daemon --max-workers=2 :views:assembleRelease :compose:assembleRelease
  cp views/build/outputs/apk/release/views-release.apk build/apk/views.apk
  cp compose/build/outputs/apk/release/compose-release.apk build/apk/compose.apk
fi
if [[ $what != native ]]; then
  cd rn
  npm ci --no-audit --no-fund
  cd android
  "${GRADLE_RN:-gradle}" --no-daemon --max-workers=2 :app:assembleRelease
  cp app/build/outputs/apk/release/app-release.apk "$here/build/apk/rn.apk"
fi
ls -l "$here/build/apk"
