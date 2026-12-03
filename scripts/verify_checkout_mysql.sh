#!/usr/bin/env bash
# Run from a local shell/CI only against a dedicated, empty MySQL service.
set -euo pipefail
repo=$(cd "$(dirname "$0")/.." && pwd)
cd "$repo"
: "${SKY_VERIFY_DISPOSABLE:?set SKY_VERIFY_DISPOSABLE=true for a disposable database instance}"
[[ "$SKY_VERIFY_DISPOSABLE" == true ]] || { echo "Disposable database opt-in required" >&2; exit 2; }
: "${SKY_VERIFY_ADMIN_USER:?set a disposable MySQL admin user}"
: "${SKY_VERIFY_ADMIN_PASSWORD:?set its disposable password}"
port=${SKY_VERIFY_PORT:-3306}
[[ "$port" =~ ^[1-9][0-9]{0,4}$ ]] && (( port <= 65535 )) || { echo "Invalid TCP port" >&2; exit 2; }

mysql_admin() {
  MYSQL_PWD="$SKY_VERIFY_ADMIN_PASSWORD" "${MYSQL_BIN:-mysql}" --no-defaults --protocol=tcp \
    --host=127.0.0.1 --port="$port" --user="$SKY_VERIFY_ADMIN_USER" "$@"
}
for _ in {1..25}; do
  if mysql_admin --batch --skip-column-names -e 'SELECT 1' >/dev/null 2>&1; then break; fi
  sleep 1
done
existing=$(mysql_admin --batch --skip-column-names -e "SELECT COUNT(*) FROM information_schema.schemata
  WHERE schema_name IN ('sky_checkout_test', 'sky_migrate_fresh', 'sky_migrate_legacy')")
[[ "$existing" == 0 ]] || { echo "Refusing to change existing test schemas; start a clean disposable instance" >&2; exit 2; }
# No DROP or reuse of existing schemas. The caller tears down the disposable service.
mysql_admin -e 'CREATE DATABASE sky_checkout_test; CREATE DATABASE sky_migrate_fresh; CREATE DATABASE sky_migrate_legacy;'
sed 's/`sky_take_out`/`sky_migrate_legacy`/g' '资料/day01/数据库/sky.sql' | mysql_admin
user_suffix=$(python3 -c 'import secrets; print(secrets.token_hex(5))')
export SKY_CHECKOUT_USER="checkout_$user_suffix" SKY_SCHEMA_USER="schema_$user_suffix"
export SKY_CHECKOUT_PASSWORD=$(python3 -c 'import secrets; print(secrets.token_hex(24))')
export SKY_SCHEMA_PASSWORD=$(python3 -c 'import secrets; print(secrets.token_hex(24))')
mysql_admin <<SQL
CREATE USER '$SKY_CHECKOUT_USER'@'%' IDENTIFIED BY '$SKY_CHECKOUT_PASSWORD';
GRANT ALL ON sky_checkout_test.* TO '$SKY_CHECKOUT_USER'@'%';
CREATE USER '$SKY_SCHEMA_USER'@'%' IDENTIFIED BY '$SKY_SCHEMA_PASSWORD';
GRANT ALL ON sky_migrate_fresh.* TO '$SKY_SCHEMA_USER'@'%';
GRANT ALL ON sky_migrate_legacy.* TO '$SKY_SCHEMA_USER'@'%';
SQL

export SKY_CHECKOUT_SMOKE=true SKY_SCHEMA_SMOKE=true
export SKY_CHECKOUT_URL="jdbc:mysql://127.0.0.1:$port/sky_checkout_test?useSSL=false&allowPublicKeyRetrieval=true"
export SKY_SCHEMA_FRESH_URL="jdbc:mysql://127.0.0.1:$port/sky_migrate_fresh?useSSL=false&allowPublicKeyRetrieval=true"
export SKY_SCHEMA_LEGACY_URL="jdbc:mysql://127.0.0.1:$port/sky_migrate_legacy?useSSL=false&allowPublicKeyRetrieval=true"
"${MAVEN_BIN:-mvn}" -B -ntp -f sky-take-out/pom.xml \
  -Dtest=SchemaMigrationTest,SkyTradeCheckoutMySqlTest -Dsurefire.failIfNoSpecifiedTests=false "$@" clean verify
