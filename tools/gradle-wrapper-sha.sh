#!/usr/bin/env bash
# Make gradle-wrapper.properties' distributionSha256Sum match its distributionUrl.
#
# Renovate bumps distributionUrl on a Gradle update but leaves the checksum of the old version, so
# the wrapper refuses the new download ("Verification of Gradle distribution failed", #572,
# 2026-12-19). This writes the checksum Gradle publishes beside the distribution (<url>.sha256 on
# services.gradle.org, over HTTPS), the source Gradle's own docs give for it. Only a
# services.gradle.org URL is accepted, so the branch cannot point this at another host.
# Prints what it did; exits non-zero if the checksum cannot be fetched.
set -euo pipefail

props="${1:-gradle/wrapper/gradle-wrapper.properties}"
url=$(sed -n 's/^distributionUrl=//p' "$props" | sed 's/\\:/:/g')
case "$url" in
  https://services.gradle.org/distributions/gradle-*.zip) ;;
  *) echo "::error::unexpected distributionUrl: $url"; exit 1 ;;
esac
sha=$(curl -sfL --retry 3 "$url.sha256" | tr -d '[:space:]')
[[ "$sha" =~ ^[0-9a-f]{64}$ ]] || { echo "::error::no checksum at $url.sha256"; exit 1; }

current=$(sed -n 's/^distributionSha256Sum=//p' "$props")
if [ "$current" = "$sha" ]; then
  echo "distributionSha256Sum already matches $url"
elif [ -n "$current" ]; then
  sed -i "s/^distributionSha256Sum=.*/distributionSha256Sum=$sha/" "$props"
  echo "distributionSha256Sum set to $sha for $url"
else
  sed -i "s|^distributionUrl=.*|&\ndistributionSha256Sum=$sha|" "$props"
  echo "distributionSha256Sum added: $sha for $url"
fi
