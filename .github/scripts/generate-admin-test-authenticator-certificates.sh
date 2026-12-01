#!/usr/bin/env bash
set -euo pipefail

fixture_directory="target/generated-test-resources/administrator-authenticator"
mkdir -p "$fixture_directory"

for name in \
  root.pem \
  attestation.pem \
  TEST-ONLY-attestation-key.pem \
  root-key.pem \
  attestation.csr \
  attestation.ext \
  root.srl
do
  if [[ -e "$fixture_directory/$name" ]]; then
    printf 'Refusing to overwrite existing administrator test fixture: %s\n' "$fixture_directory/$name" >&2
    exit 1
  fi
done

umask 077
success=false
cleanup() {
  rm -f -- \
    "$fixture_directory/root-key.pem" \
    "$fixture_directory/attestation.csr" \
    "$fixture_directory/attestation.ext" \
    "$fixture_directory/root.srl"
  if [[ "$success" != true ]]; then
    rm -f -- \
      "$fixture_directory/root.pem" \
      "$fixture_directory/attestation.pem" \
      "$fixture_directory/TEST-ONLY-attestation-key.pem"
  fi
}
trap cleanup EXIT

openssl genpkey \
  -algorithm EC \
  -pkeyopt ec_paramgen_curve:prime256v1 \
  -out "$fixture_directory/root-key.pem"
openssl req \
  -new \
  -x509 \
  -key "$fixture_directory/root-key.pem" \
  -out "$fixture_directory/root.pem" \
  -days 30 \
  -sha256 \
  -subj '/CN=TEST ONLY Administrator Attestation Root' \
  -addext 'basicConstraints=critical,CA:TRUE' \
  -addext 'keyUsage=critical,keyCertSign,cRLSign' \
  -addext 'subjectKeyIdentifier=hash' \
  -addext 'authorityKeyIdentifier=keyid:always'

openssl genpkey \
  -algorithm EC \
  -pkeyopt ec_paramgen_curve:prime256v1 \
  -out "$fixture_directory/TEST-ONLY-attestation-key.pem"
openssl req \
  -new \
  -key "$fixture_directory/TEST-ONLY-attestation-key.pem" \
  -out "$fixture_directory/attestation.csr" \
  -subj '/C=US/O=TEST ONLY Synthetic Authenticator/OU=Authenticator Attestation/CN=TEST ONLY Security Key'
printf '%s\n' \
  'basicConstraints=critical,CA:FALSE' \
  'keyUsage=critical,digitalSignature' \
  'subjectKeyIdentifier=hash' \
  'authorityKeyIdentifier=keyid,issuer' \
  > "$fixture_directory/attestation.ext"
openssl x509 \
  -req \
  -in "$fixture_directory/attestation.csr" \
  -CA "$fixture_directory/root.pem" \
  -CAkey "$fixture_directory/root-key.pem" \
  -CAcreateserial \
  -out "$fixture_directory/attestation.pem" \
  -days 30 \
  -sha256 \
  -extfile "$fixture_directory/attestation.ext"
openssl verify -CAfile "$fixture_directory/root.pem" "$fixture_directory/attestation.pem"

success=true
