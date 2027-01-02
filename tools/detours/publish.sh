#!/usr/bin/env bash
# publish.sh detours.json: puts the file on the branch `detours-data`, the one the app reads. Used by the workflow only.
# In a folder of its own: it also runs while run.py is still watching, so the checked out code must stay where it is.
set -euo pipefail
file="$(realpath "$1")"
folder="${RUNNER_TEMP:?only on GitHub Actions}/detours-data"
if git fetch -q --depth=1 origin detours-data; then
  last="$(git rev-parse FETCH_HEAD)"  # by its hash: each folder has a FETCH_HEAD of its own
  [ -d "$folder" ] || git worktree add -q --detach "$folder" "$last"
  git -C "$folder" checkout -q -B detours-data "$last"
else
  git worktree add -q --detach "$folder"
  git -C "$folder" checkout -q --orphan detours-data
  git -C "$folder" rm -rfq .
fi
cp "$file" "$folder/detours.json"
cd "$folder"
git add detours.json
git diff --cached --quiet && exit 0
git -c user.name='github-actions[bot]' -c user.email='41898282+github-actions[bot]@users.noreply.github.com' \
  commit -qm "Detours of $(TZ=Europe/Rome date '+%d/%m/%Y %H:%M')"
git push -q origin detours-data
