#!/usr/bin/env bash
# Encrypted Postgres backup for ClassSight.
# Usage: BACKUP_PASSPHRASE='...' ./scripts/backup-db.sh [output-dir]
# Without BACKUP_PASSPHRASE the dump is written unencrypted (dev only).
set -euo pipefail

OUT_DIR="${2:-${BACKUP_DIR:-./backups}}"
STAMP="$(date +%Y%m%d-%H%M%S)"
DUMP="$OUT_DIR/classsight-$STAMP.dump"
mkdir -p "$OUT_DIR"

docker exec classsight-postgres-1 pg_dump -U "${POSTGRES_USER:-classsight}" -Fc "${POSTGRES_DB:-classsight}" > "$DUMP"

if [ -n "${BACKUP_PASSPHRASE:-}" ]; then
  openssl enc -aes-256-cbc -pbkdf2 -salt -in "$DUMP" -out "$DUMP.enc" \
    -pass env:BACKUP_PASSPHRASE
  rm -f "$DUMP"
  echo "Encrypted backup: $DUMP.enc"
else
  echo "WARNING: unencrypted backup written (set BACKUP_PASSPHRASE to encrypt): $DUMP"
fi
