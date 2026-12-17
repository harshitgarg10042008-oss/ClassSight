#!/usr/bin/env bash
# Encrypted Postgres backup for ClassSight.
# Usage: BACKUP_PASSPHRASE='...' ./scripts/backup-db.sh [output-dir]
# Encryption is required by default. For an explicit local-only unencrypted dump,
# set BACKUP_ALLOW_UNENCRYPTED=1 (never use that for real student data).
set -euo pipefail

if [ -z "${BACKUP_PASSPHRASE:-}" ] && [ "${BACKUP_ALLOW_UNENCRYPTED:-0}" != "1" ]; then
  echo "ERROR: BACKUP_PASSPHRASE is required; refusing to write an unencrypted dump." >&2
  echo "       Set BACKUP_ALLOW_UNENCRYPTED=1 only for throwaway local test data." >&2
  exit 1
fi

OUT_DIR="${2:-${BACKUP_DIR:-./backups}}"
STAMP="$(date +%Y%m%d-%H%M%S)"
DUMP="$OUT_DIR/classsight-$STAMP.dump"
mkdir -p "$OUT_DIR"

docker exec classsight-postgres-1 pg_dump -U "${POSTGRES_USER:-classsight}" -Fc "${POSTGRES_DB:-classsight}" > "$DUMP"

if [ -n "${BACKUP_PASSPHRASE:-}" ]; then
  openssl enc -aes-256-cbc -pbkdf2 -iter 200000 -salt -in "$DUMP" -out "$DUMP.enc" \
    -pass env:BACKUP_PASSPHRASE
  rm -f "$DUMP"
  echo "Encrypted backup: $DUMP.enc"
else
  echo "WARNING: unencrypted backup written (BACKUP_ALLOW_UNENCRYPTED=1): $DUMP" >&2
fi
