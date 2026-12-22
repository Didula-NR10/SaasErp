#!/usr/bin/env bash
set -euo pipefail
case "${1:-}" in hich_erp) prefix=DB_;; hich_erp_test) prefix=TEST_DB_;; *) exit 1;; esac
case "${MIGRATION_ERP_CORE:-false}" in true|false) ;; *) exit 1;; esac
for key in $(compgen -e); do
 case "$key" in PATH|JAVA_HOME|HOME|MIGRATION_ERP_CORE|"${prefix}HOST"|"${prefix}PORT"|"${prefix}NAME"|"${prefix}MIGRATION_USER"|"${prefix}MIGRATION_PASSWORD") ;;
  *) export -n "$key";;
 esac
done
export HICH_EXECUTION_MODE=central-migrate MIGRATION_DATABASE="$1"
exec mvn -B -ntp spring-boot:run
