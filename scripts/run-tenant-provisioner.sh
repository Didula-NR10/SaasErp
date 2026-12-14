#!/usr/bin/env bash
# Worker artifact is packaged with -Dapp.main-class=com.saaserp.erp.config.TenantProvisioningCommand.
set -euo pipefail
set +x
[[ $(id -u) == 10003 && $# == 2 && "$1" == /* && "$2" == /* && -f "$1" && -f "$2" && ! -L "$1" && ! -L "$2" ]]
worker_jar=$1
export PROVISIONER_CONFIG=$2
for key in $(compgen -e); do
 case "$key" in PATH|JAVA_HOME|HOME|PROVISIONER_CONFIG) ;; *) export -n "$key";; esac
done
exec "${JAVA_HOME:+$JAVA_HOME/bin/}java" -jar "$worker_jar" --loop
