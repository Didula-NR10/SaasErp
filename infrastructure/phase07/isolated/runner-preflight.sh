#!/usr/bin/env bash
# Validate the fresh runner's bind mount and named cache without relaxing permissions.
set -euo pipefail
uid=$(id -u)
[[ "$uid" -gt 0 && "$uid" -ne 65534 && $(id -g) -gt 0 ]]
workspace=${1:-/workspace}
state=${2:-$workspace/infrastructure/phase07/isolated/state}
for directory in "$workspace/Backend" "$state" "${HOME:?}/.m2"; do
 [[ -d "$directory" && ! -L "$directory" && -r "$directory" && -w "$directory" && -x "$directory" ]]
 [[ $(stat -c %u "$directory") == "$uid" ]]
done
[[ $(stat -c %a "$state") == 700 && $(stat -c %a "$HOME/.m2") == 700 ]]
printf 'PASS: non-root runner, owner-matched workspace and private state/cache\n'
