#!/usr/bin/env bash
set -euo pipefail
set +x
umask 077
# Isolated CI service only; never production or a recreation/reset procedure.
[[ ${HICH_REDIS_SETUP:-} == isolated-verification ]]
[[ -n ${HICH_REDIS_FIXTURE_DIRECTORY:-} && -n ${HICH_REDIS_CONTAINER:-} ]]
fixture="$HICH_REDIS_FIXTURE_DIRECTORY"
mkdir -p "$fixture/tls"
chmod 700 "$fixture" "$fixture/tls"
[[ ! -e "$fixture/tls/redis.key" ]]
openssl req -x509 -newkey rsa:3072 -nodes -days 2 -keyout "$fixture/tls/ca.key" -out "$fixture/tls/ca.crt" -subj '/CN=Hich isolated Redis verification CA' >"$fixture/tls/setup.log" 2>&1
openssl req -newkey rsa:3072 -nodes -keyout "$fixture/tls/redis.key" -out "$fixture/tls/redis.csr" -subj '/CN=localhost' >>"$fixture/tls/setup.log" 2>&1
printf 'subjectAltName=DNS:localhost,DNS:redis,IP:127.0.0.1\nextendedKeyUsage=serverAuth\n' >"$fixture/tls/extensions"
openssl x509 -req -in "$fixture/tls/redis.csr" -CA "$fixture/tls/ca.crt" -CAkey "$fixture/tls/ca.key" -CAcreateserial -days 2 -extfile "$fixture/tls/extensions" -out "$fixture/tls/redis.crt" >>"$fixture/tls/setup.log" 2>&1
chmod 600 "$fixture/tls/"*
docker exec --user root "$HICH_REDIS_CONTAINER" sh -c 'test ! -e /tmp/hich-stage02fg-tls && mkdir -m 700 /tmp/hich-stage02fg-tls'
for name in redis.crt redis.key ca.crt; do docker cp "$fixture/tls/$name" "$HICH_REDIS_CONTAINER:/tmp/hich-stage02fg-tls/$name"; done
docker exec --user root "$HICH_REDIS_CONTAINER" sh -c 'chown -R redis:redis /tmp/hich-stage02fg-tls && chmod 600 /tmp/hich-stage02fg-tls/*'
mvn -B -ntp -DskipTests test-compile dependency:build-classpath -Dmdep.outputFile="$fixture/classpath"
java -cp "target/test-classes:target/classes:$(cat "$fixture/classpath")" com.saaserp.erp.security.RedisSecurityFixtureInstaller
