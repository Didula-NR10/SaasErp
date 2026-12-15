#!/bin/sh
set -eu
printf 'cgroup_limit=%s\n' "$(cat /sys/fs/cgroup/memory.max)"
printf 'cgroup_current=%s\n' "$(cat /sys/fs/cgroup/memory.current)"
printf 'cgroup_peak=%s\n' "$(cat /sys/fs/cgroup/memory.peak)"
printf 'swap_current=%s\n' "$(cat /sys/fs/cgroup/memory.swap.current)"
awk '/^(oom|oom_kill) / {print "event_"$1"="$2}' /sys/fs/cgroup/memory.events
awk '/^(anon|file|shmem|kernel) / {print "stat_"$1"="$2}' /sys/fs/cgroup/memory.stat
awk '/^MemAvailable:/ {printf "engine_available=%.0f\n",$2*1024}' /proc/meminfo
