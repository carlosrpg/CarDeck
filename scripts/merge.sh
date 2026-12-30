#!/usr/bin/env bash
# Squash-merges a pull request only when CI and both agent reviews are green on its last commit.
# scripts/merge.sh <pr>
set -euo pipefail
pr=$1
repo=$(gh repo view --json nameWithOwner --jq .nameWithOwner)
sha=$(gh pr view "$pr" --json headRefOid --jq .headRefOid)
for context in review/a review/b; do
  # Newest first, so the last word of that reviewer on this commit counts.
  state=$(gh api "repos/$repo/commits/$sha/statuses" --jq "[.[] | select(.context==\"$context\")][0].state")
  test "$state" = success || { echo "$context is '${state:-missing}' on $sha" >&2; exit 1; }
done
ci=$(gh api "repos/$repo/commits/$sha/check-runs" --jq '[.check_runs[] | select(.name=="build")][0].conclusion')
test "$ci" = success || { echo "CI is '$ci' on $sha" >&2; exit 1; }
# Without the author, GitHub signs the squash commit with the account's personal address.
gh pr merge "$pr" --squash --delete-branch --match-head-commit "$sha" --author-email "$(git config user.email)"
