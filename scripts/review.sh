#!/usr/bin/env bash
# Records one agent's review of a pull request: a comment with the text and a commit status on the exact commit read.
# scripts/review.sh <pr> <a|b> <approve|changes> <file with the review>
set -euo pipefail
pr=$1 slot=$2 verdict=$3 body=$4
case $slot in a|b) ;; *) echo "slot must be a or b" >&2; exit 2;; esac
case $verdict in approve) state=success;; changes) state=failure;; *) echo "verdict must be approve or changes" >&2; exit 2;; esac
test -s "$body"
repo=$(gh repo view --json nameWithOwner --jq .nameWithOwner)
sha=$(gh pr view "$pr" --json headRefOid --jq .headRefOid)
# The reviewer must have read what is on GitHub now.
test "$(git rev-parse HEAD)" = "$sha" || { echo "checkout is not at the PR head $sha" >&2; exit 1; }
{ printf '**Agent review %s: %s** (commit %s)\n\n' "$slot" "$verdict" "${sha:0:7}"; cat "$body"; } | gh pr comment "$pr" --body-file -
gh api "repos/$repo/statuses/$sha" -f state="$state" -f context="review/$slot" -f description="$verdict" --jq .context
