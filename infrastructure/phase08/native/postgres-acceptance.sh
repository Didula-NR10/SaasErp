#!/usr/bin/env bash
# Only the isolated PostgreSQL container's postgres OS identity uses its existing socket.
set -euo pipefail
set +x
umask 077
cd -- "$(dirname "${BASH_SOURCE[0]}")"
[[ $(id -un) = postgres ]]
case ${1:-} in --scope|--fixture|--repair|--postflight) mode=$1;; *) exit 64;; esac
receipt=/tmp/phase08-stage02-evidence
[[ ! -L $receipt ]]
mkdir -p -m 700 -- "$receipt"
[[ -O $receipt && $(stat -c %a "$receipt") = 700 ]]
log=$(mktemp "$receipt/privileged.log.XXXXXX")
exec 3>&1 >>"$log" 2>&1
trap 'code=$?; if ((code)); then printf "FAIL PostgreSQL %s exit=%s; private log: %s\n" "$mode" "$code" "$log" >&3; fi' EXIT
sql() { psql -X -w -q -At -h /var/run/postgresql -U hich_dev --dbname=hich_erp_test -v ON_ERROR_STOP=1 -v required_state="${2:-known}" -f "$1"; }
fingerprint() { local value; value=$(sql "$1" "${2:-known}"); [[ $value =~ ^[0-9a-f]{64}$ ]]; printf '%s\n' "$value"; }
# Same immutable recovery and 33-function contracts as the accepted native procedure.
sql recovery-preflight.sql
if [[ $mode = --fixture ]]; then
  before=$(fingerprint body-fingerprint.sql); authority=$(fingerprint authority-fingerprint.sql)
  [[ $(tail -n 1 repair.sql) = 'COMMIT;' ]]
  sed '$s/^COMMIT;$/ROLLBACK;/' repair.sql > trial.sql
  sql trial.sql
  [[ $(fingerprint body-fingerprint.sql) = "$before" && $(fingerprint authority-fingerprint.sql) = "$authority" ]]
  sql repair.sql
  printf 'PASS additive25 TEST-only fixture correction after exact rollback rehearsal\n' >&3
  exit 0
fi
if [[ $mode = --scope ]]; then printf 'PASS original TEST scope and cleanup authority\n' >&3; exit 0; fi
if [[ $mode = --repair ]]; then
  state=$(sql stabilization-preflight.sql known | tail -n 1)
  [[ $state = pending || $state = stabilized ]]
  authority=$(fingerprint authority-fingerprint.sql)
  baseline=$receipt/authority.sha256
  if [[ -e $baseline || -L $baseline ]]; then
    [[ -f $baseline && ! -L $baseline && -O $baseline && $(stat -c %a "$baseline") = 600 ]]
    if [[ $(cat "$baseline") != "$authority" ]]; then
      sql stabilization-preflight.sql stabilized
      [[ $(fingerprint authority-fingerprint.sql predecessor) = "$(cat "$baseline")" ]]
      backup=$receipt/authority.before-additive24-25.sha256
      if [[ -e $backup || -L $backup ]]; then [[ -f $backup && ! -L $backup && -O $backup && $(stat -c %a "$backup") = 600 && $(cat "$backup") = "$(cat "$baseline")" ]]; else cp -p "$baseline" "$backup"; fi
      printf '%s\n' "$authority" > "$baseline"
    fi
  else printf '%s\n' "$authority" > "$baseline"; fi
  if [[ $state = pending ]]; then
    before=$(fingerprint body-fingerprint.sql)
    bodies=$receipt/bodies.sha256
    if [[ -e $bodies || -L $bodies ]]; then
      [[ -f $bodies && ! -L $bodies && -O $bodies && $(stat -c %a "$bodies") = 600 && $(cat "$bodies") = "$before" ]]
    fi
    # Rehearse only the current additive repair; completed installations are reused.
    [[ $(tail -n 1 repair.sql) = 'COMMIT;' ]]
    sed '$s/^COMMIT;$/ROLLBACK;/' repair.sql > trial.sql
    sql trial.sql
    [[ $(fingerprint body-fingerprint.sql) = "$before" && $(fingerprint authority-fingerprint.sql) = "$authority" ]]
    sql stabilization-preflight.sql known
    sql repair.sql
  fi
  sql stabilization-preflight.sql stabilized
  [[ $(fingerprint authority-fingerprint.sql) = "$authority" ]]
  bodies=$receipt/bodies.sha256
  if [[ -e $bodies || -L $bodies ]]; then [[ -f $bodies && ! -L $bodies && -O $bodies && $(stat -c %a "$bodies") = 600 ]]; fi
  current_bodies=$(fingerprint body-fingerprint.sql)
  if [[ -e $bodies && $(cat "$bodies") != "$current_bodies" ]]; then
    [[ $(fingerprint body-fingerprint.sql predecessor) = "$(cat "$bodies")" ]]
    backup=$receipt/bodies.before-additive24-25.sha256
    if [[ -e $backup || -L $backup ]]; then [[ -f $backup && ! -L $backup && -O $backup && $(stat -c %a "$backup") = 600 && $(cat "$backup") = "$(cat "$bodies")" ]]; else cp -p "$bodies" "$backup"; fi
  fi
  printf '%s\n' "$current_bodies" > "$bodies"
  printf 'PASS stabilized checkpoint; installations reused; authority unchanged\n' >&3
else
  for name in authority bodies; do
    file=$receipt/$name.sha256
    [[ -f $file && ! -L $file && -O $file && $(stat -c %a "$file") = 600 ]]
  done
  sql stabilization-preflight.sql stabilized
  [[ $(fingerprint authority-fingerprint.sql) = "$(cat "$receipt/authority.sha256")" ]]
  [[ $(fingerprint body-fingerprint.sql) = "$(cat "$receipt/bodies.sha256")" ]]
  printf 'PASS PostgreSQL postflight: exact authority, bodies, V48/V35, inactive V49 and absent fixtures\n' >&3
fi
