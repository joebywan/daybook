#!/usr/bin/env bash
# Say, in one issue, which of Renovate's pull requests are stuck on a failing build.
#
# Renovate merges its own pull requests once `build` is green, so a red one just sits there: a
# Compose release that needs a newer compileSdk (#561, 2026-12) waited with nobody told. A flaky
# failure is not re-run either (tools/dispatch-ci-for-renovate.sh leaves a failed build alone).
#
# A pull request is stuck when it is at least $MIN_AGE_DAYS old, its head commit has a failed
# `build` or `web-parity` (the two checks main's ruleset requires, as a commit status or a check
# run), and that head is at least $MIN_HEAD_HOURS old, so the nightly checksum job and a rebase
# have had their chance. The issue (titled as `title` below, labelled `dependencies`) is opened the first time one is stuck and its body is rewritten on every run,
# to "none" when nothing is. It is never closed here: the owner closes issues.
#
# Needs GH_TOKEN with `issues: write`, `pull-requests: read`, `checks: read`, `statuses: read`.
# Environment: REPO (default $GITHUB_REPOSITORY), MIN_AGE_DAYS (3), MIN_HEAD_HOURS (20),
# DRY_RUN=1 to print the body instead of writing it.
set -euo pipefail

repo="${REPO:-${GITHUB_REPOSITORY:?set REPO or GITHUB_REPOSITORY}}"
min_age=$(( ${MIN_AGE_DAYS:-3} * 86400 ))
min_head=$(( ${MIN_HEAD_HOURS:-20} * 3600 ))
title="Renovate pull requests stuck on a failing build"
now=$(date -u +%s)
server="${GITHUB_SERVER_URL:-https://github.com}"

prs=$(gh pr list --repo "$repo" --state open --limit 100 \
  --json number,title,headRefName,headRefOid,createdAt,isCrossRepository \
  --jq '.[] | select(.isCrossRepository == false and (.headRefName | startswith("renovate/")))
        | [.number, .headRefOid, .createdAt, .title] | @tsv')

stuck=""
while IFS=$'\t' read -r number sha created prtitle; do
  [ -n "$number" ] || continue
  [ $(( now - $(date -u -d "$created" +%s) )) -ge "$min_age" ] || continue

  headdate=$(gh api "repos/$repo/commits/$sha" --jq '.commit.committer.date')
  [ $(( now - $(date -u -d "$headdate" +%s) )) -ge "$min_head" ] || continue

  # The checks main's ruleset requires, as a commit status (a dispatched run) or a check run.
  statuses=$(gh api "repos/$repo/commits/$sha/status" \
    --jq '[.statuses[] | select((.context == "build" or .context == "web-parity") and .state == "failure")] | length')
  runs=$(gh api "repos/$repo/commits/$sha/check-runs?per_page=100" \
    --jq '[.check_runs[] | select(.conclusion == "failure" or .conclusion == "timed_out")]')
  required=$(jq -r '[.[] | select(.name == "build" or .name == "web-parity")] | length' <<< "$runs")
  [ $(( statuses + required )) -gt 0 ] || continue

  # The jobs that failed, without the two summary checks; a dispatched run's jobs are check runs
  # on the same commit.
  failing=$(jq -r '[.[] | select(.name != "build" and .name != "web-parity") | .name] | unique | join(", ")' <<< "$runs")
  echo "#$number stuck: ${failing:-build}"
  stuck+="- #$number $prtitle: failing since $(date -u -d "$headdate" +%F) in ${failing:-build or web-parity}"$'\n'
done <<< "$prs"

checked="Checked $(date -u '+%F %H:%M') UTC by the Renovate workflow."
if [ -n "$stuck" ]; then
  body="These Renovate pull requests have had a failing build for a day or more, so they will not merge themselves.
A failure in a moment (a download refused, a runner out of memory) needs only a re-run; anything else needs a change on the branch.

$stuck
$checked"
else
  body="None right now. $checked"
fi

issue=$(gh issue list --repo "$repo" --state open --label dependencies --search "in:title \"$title\"" \
  --json number,title --jq ".[] | select(.title == \"$title\") | .number" | head -1)

if [ "${DRY_RUN:-0}" = 1 ]; then
  echo "--- issue ${issue:-(new)}"; echo "$body"
elif [ -n "$issue" ]; then
  gh issue edit "$issue" --repo "$repo" --body "$body" > /dev/null
  echo "updated #$issue"
elif [ -n "$stuck" ]; then
  gh issue create --repo "$repo" --title "$title" --label dependencies --body "$body"
  echo "::warning::Renovate pull requests are stuck on a failing build"
else
  echo "nothing stuck, no issue to update"
fi
