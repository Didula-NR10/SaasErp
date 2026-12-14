#!/bin/sh
set -eu
if [ "$#" -ne 2 ]; then exit 2; fi
case "$1" in *[!a-zA-Z0-9_-]*|'') exit 2;; esac
dir="/workspace/.phase07-memory-gate/$1/phase07-memory-gate"
case "$2" in
  preflight)
    test -f /tmp/stage02fg/environment
    test -f /tmp/phase07-classpath
    test -d /workspace/Backend/target/test-classes
    command -v timeout >/dev/null
    command -v javac >/dev/null
    ;;
  state)
    if [ -f "$dir/exit.marker" ]; then printf 'done\n'
    elif [ -f "$dir/active.marker" ]; then printf 'active\n'
    else printf 'setup\n'; fi
    ;;
  *) exit 2;;
esac
