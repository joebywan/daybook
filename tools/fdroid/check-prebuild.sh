#!/usr/bin/env bash
# Does the build still configure after f-droid.org's `prebuild`? F-Droid removes web/ and edits two Gradle files with sed
# before it builds, so a change to settings.gradle.kts that is fine here can break every release there (1.55.443: the sed
# left unclosed braces). This does the same to a copy of the committed tree and asks Gradle to configure :app.
#
# The seds are the live entry's, and must stay the same as its newest build's:
# https://gitlab.com/fdroid/fdroiddata/-/blob/master/metadata/com.joebywan.daybook.yml
#
# Usage: tools/fdroid/check-prebuild.sh   (needs the JDK and Android SDK the build needs; checks HEAD, not unsaved edits)
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

git -C "$root" archive HEAD | tar -x -C "$work"
rm -rf "$work/web"
cd "$work/app"
sed -i -e '/include(":web")/d' -e '/ivy("/,/^        }/d' ../settings.gradle.kts
sed -i -e 's/versionCode = .*/versionCode = 1/' -e 's/versionName = .*/versionName = "0.0.1"/' build.gradle.kts
cd ..

if grep -nE 'include\(":web"\)|ivy\(' settings.gradle.kts; then
  echo "::error::F-Droid's sed no longer removes the web build from settings.gradle.kts (lines above)."
  exit 1
fi
if ! ./gradlew --console=plain -q :app:help; then
  echo "::error::The build does not configure after F-Droid's prebuild; see tools/fdroid/check-prebuild.sh."
  exit 1
fi
echo "F-Droid's prebuild leaves a build that configures."
