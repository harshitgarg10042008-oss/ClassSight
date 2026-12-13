#!/usr/bin/env bash
# Restore a ClassSight Postgres backup into a database.
# Usage: BACKUP_PASSPHRASE='...' ./scripts/restore-db.sh <file.dump[.enc]> <target-db>
# The target database must already exist and be EMPTY (or you accept overwrite).
set -euo pipefail

FILE="$1"; TARGET_DB="$2"
[ -f "$FILE" ] || { echo "missing file: $FILE"; exit 1; }

WORK="$(mktemp -d)"; trap 'rm -rf "$WORK"' EXIT
DUMP="$FILE"
if [[ "$FILE" == *.enc ]]; then
  [ -n "${BACKUP_PASSPHRASE:-}" ] || { echo "BACKUP_PASSPHRASE required for .enc files"; exit 1; }
  DUMP="$WORK/dump"
  openssl enc -d -aes-256-cbc -pbkdf2 -in "$FILE" -out "$DUMP" -pass env:BACKUP_PASSPHRASE
fi

docker exec -i classsight-postgres-1 pg_restore -U "${POSTGRES_USER:-classsight}" \
  -d "$TARGET_DB" --clean --if-exists --no-owner "$DUMP"
echo "Restored $FILE into database '$TARGET_DB'"
