#!/usr/bin/env bash
# Fresh synthetic environment only. Never reads the existing .env or database volumes.
set -euo pipefail
set +x
umask 077
base=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
cd "$base"
[[ $(uname -s) == Linux ]]
export PHASE07_RUNNER_UID="$(id -u)" PHASE07_RUNNER_GID="$(id -g)"
[[ "$PHASE07_RUNNER_UID" -gt 0 && "$PHASE07_RUNNER_UID" -ne 65534 && "$PHASE07_RUNNER_GID" -gt 0 ]] || { printf 'BLOCKED: deploy as a non-root Docker-enabled owner, distinct from nobody.\n' >&2; exit 1; }
command -v docker >/dev/null
command -v python3 >/dev/null
python3 -c 'import json, secrets, subprocess, pathlib'
command -v openssl >/dev/null
docker compose version >/dev/null
[[ ${DOCKER_HOST:-unix://local} == unix://* ]] || { printf 'BLOCKED: remote Docker transports are not supported by host memory accounting.\n' >&2; exit 1; }
[[ $(docker info --format '{{.CgroupVersion}}') == 2 ]]
[[ $(docker info --format '{{.MemoryLimit}}') == true ]]
[[ $(docker info --format '{{.OSType}}') == linux ]]
[[ $(docker info --format '{{.OperatingSystem}}') != *'Docker Desktop'* ]]
[[ $(docker context inspect --format '{{.Endpoints.docker.Host}}') == unix://* ]] || { printf 'BLOCKED: use the local native Linux Docker engine.\n' >&2; exit 1; }
[[ $(getconf _NPROCESSORS_ONLN) -ge 8 ]] || { printf 'BLOCKED: at least eight vCPUs required.\n' >&2; exit 1; }
[[ $(df -Pk "$base" | awk 'NR==2 {print $4}') -ge 41943040 ]] || { printf 'BLOCKED: at least 40 GiB free SSD space required.\n' >&2; exit 1; }
[[ $(docker info --format '{{.MemTotal}}') -ge 16106127360 ]] || { printf 'BLOCKED: isolated Docker engine needs a 16 GiB host.\n' >&2; exit 1; }
[[ ! -e state ]] || { printf 'BLOCKED: state exists; inspect it rather than overwriting secrets or data.\n' >&2; exit 1; }
[[ -z $(docker ps -aq --filter label=com.docker.compose.project=phase07isolated) && -z $(docker volume ls -q --filter label=com.docker.compose.project=phase07isolated) ]] || { printf 'BLOCKED: isolated project already exists; no existing containers or volumes will be reused or removed.\n' >&2; exit 1; }
[[ ! -f ../../../Backend/src/main/resources/db/migration/platform/V49__bounded_physical_capacity.sql ]] || { printf 'BLOCKED: keep V49 outside Flyway until memory PASS.\n' >&2; exit 1; }
[[ $(awk '/MemTotal:/ {print $2}' /proc/meminfo) -ge 15728640 ]] || { printf 'BLOCKED: use an isolated host with at least 16 GiB RAM.\n' >&2; exit 1; }
mkdir -m 700 state
stage=prepare
record_result(){
 result=$?
 printf '{"status":"%s","stage":"%s","exit":%s}\n' "$(if [[ $result == 0 ]]; then echo PASS; else echo FAIL; fi)" "$stage" "$result" > state/deployment-result.json
 printf 'Phase 07 %s at %s; report: %s/state/deployment-result.json\n' "$(if [[ $result == 0 ]]; then echo PASS; else echo FAIL; fi)" "$stage" "$base"
}
trap record_result EXIT
find ../../../Backend/src/main/resources/db/migration -type f -name '*.sql' -print0 | sort -z | xargs -0 sha256sum > state/migrations-before.sha256
python3 - <<'PY'
import os, pathlib, secrets
p=pathlib.Path('state')
password=secrets.token_hex(32)
(p/'postgres-password').write_text(password)
values=dict(DB_HOST='saas2-sonar-verification-db', DB_PORT='5432', DB_NAME='hich_erp',
 DB_RUNTIME_USER='hich_runtime_dev',DB_MIGRATION_USER='hich_migrator_dev',
 TEST_DB_HOST='saas2-sonar-verification-db',TEST_DB_PORT='5432',TEST_DB_NAME='hich_erp_test',
 TEST_DB_RUNTIME_USER='hich_runtime_test',TEST_DB_MIGRATION_USER='hich_migrator_test',
 PGPASSWORD=password,REDIS_HOST='redis',REDIS_PORT='6379',REDIS_PASSWORD='')
for name in ('DB_RUNTIME_PASSWORD','DB_MIGRATION_PASSWORD','TEST_DB_RUNTIME_PASSWORD','TEST_DB_MIGRATION_PASSWORD'):
 values[name]=secrets.token_hex(32)
(p/'environment').write_text(''.join(k+'='+v+'\n' for k,v in values.items()))
for f in p.iterdir(): os.chmod(f,0o600)
PY
dc=(docker compose -p phase07isolated -f "$base/compose.yml")
stage=container-bootstrap
"${dc[@]}" up -d --build --wait
docker inspect --format '{{.Name}} {{.Image}}' $("${dc[@]}" ps -q) > state/image-ids.txt
run(){ "${dc[@]}" exec -T runner bash /workspace/infrastructure/phase07/isolated/exec.sh "$@"; }
stage=runner-permissions
"${dc[@]}" exec -T runner bash /workspace/infrastructure/phase07/isolated/runner-preflight.sh > state/runner-permissions.log 2>&1
for step in roles credentials routing baseline migrations tenant-security certificates; do
 stage="bootstrap-$step"
 run step "$step" > "state/bootstrap-$step.log" 2>&1
done
# Preserve the latest accepted cleanup correction on a fresh synthetic installation.
stage=cleanup-bootstrap
run cleanup-bootstrap > state/cleanup-bootstrap.log 2>&1
stage=compile
run compile > state/compile.log 2>&1
tls="$base/state/hich-redis-fixture/tls"
mkdir -p "$tls"
openssl req -x509 -newkey rsa:3072 -nodes -days 2 -keyout "$tls/ca.key" -out "$tls/ca.crt" -subj /CN=Hich-isolated-verification-CA > state/tls.log 2>&1
openssl req -newkey rsa:3072 -nodes -keyout "$tls/redis.key" -out "$tls/redis.csr" -subj /CN=redis >> state/tls.log 2>&1
printf 'subjectAltName=DNS:localhost,DNS:redis,IP:127.0.0.1\nextendedKeyUsage=serverAuth\n' > "$tls/extensions"
openssl x509 -req -in "$tls/redis.csr" -CA "$tls/ca.crt" -CAkey "$tls/ca.key" -CAcreateserial -days 2 -extfile "$tls/extensions" -out "$tls/redis.crt" >> state/tls.log 2>&1
redis=$("${dc[@]}" ps -q redis)
docker cp "$tls" "$redis:/tmp/hich-stage02fg-tls"
docker cp redis-permissions.sh "$redis:/tmp/phase07-redis-permissions.sh"
docker exec --user root "$redis" sh /tmp/phase07-redis-permissions.sh
stage=redis-security
run redis-install > state/redis-security.log 2>&1
stage=memory
python3 check_memory_budget.py
python3 memory.py
stage=acceptance
bash accept.sh
