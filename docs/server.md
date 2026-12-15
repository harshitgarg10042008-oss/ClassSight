# Server sizing — ClassSight

## What was measured

Load test (`scripts/load-test/`): one tenant, one teacher, 84 class sections,
5 students each. Each "class upload" = open a multi-shot session, upload 3
frames, finalise — the same calls the Today page makes per lecture.

Frames were small faceless JPEGs, so face detection ran but no face matching
was needed. Real classroom photos with 40–60 faces cost more per frame inside
the face service; treat the numbers below as a **floor**, not a ceiling.

## Results (this machine, Docker Desktop, ~8 GB RAM host)

| Scenario | Classes | Frames/class | Concurrency | Wall time | Budget | Verdict |
|---|---|---|---|---|---|---|
| 30 classes | 30 | 3 | 10 | 4.4 s | 600 s | PASS |
| 84 classes | 84 | 3 | 12 | 7.6 s | 600 s | PASS |

Per-class latency: avg ≈ 1.1–1.4 s, p50 ≈ 1.1–1.5 s, max ≈ 1.9 s.
All 114 sessions reached `REVIEW_REQUIRED` with photos stored.

Observed resource use during/after the run:

- backend-spring: ~570 MiB RAM, low single-digit CPU at rest
- face-service: ~674 MiB RAM (models loaded), spikes under inference
- postgres: ~117 MiB
- rabbitmq: ~180–235 MiB
- minio: ~13 MB total object storage after 252 uploaded frames
- frontend: ~45 MiB

## Sizing advice

- **Pilot / single college (≤ 100 concurrent classes):** 4 vCPU, 8 GB RAM,
  50 GB disk is comfortable. The whole compose stack idles under ~2 GB.
- **Storage:** captured frames dominate disk. ~50 KB per small frame here;
  real 1–2 MB phone photos × 3 frames × 10 periods × 200 working days ≈
  1.2 TB/year per large college — plan retention (`retention_days`) and
  object-storage lifecycle rules accordingly, or upload to S3-compatible
  storage instead of local MinIO.
- **Face-service is the bottleneck** for dense photos, not the API. If frames
  contain many faces, scale the face-service replica count or GPU; the
  backend queues work through RabbitMQ when async mode is enabled.
- **Postgres:** trivial at this scale; 2 vCPU / 4 GB is plenty for hundreds of
  tenants. Enable PITR backups for production.
- **Do not** run production on the same host as a dev machine; the numbers
  above are for capacity planning, not an SLA.

## Reproduce

```bash
docker exec -i classsight-postgres-1 psql -U classsight -d classsight -v ON_ERROR_STOP=1 \
  < scripts/load-test/seed.sql
docker exec classsight-postgres-1 psql -U classsight -d classsight --csv -c \
  "SELECT cs.name AS section, a.id AS assignment_id, r.id AS room_id, c.id AS camera_id \
   FROM tenants t JOIN class_sections cs ON cs.tenant_id=t.id AND cs.name LIKE 'RTC_SEC_%' \
   JOIN faculty_subject_assignments a ON a.class_section_id=cs.id AND a.active \
   JOIN rooms r ON r.tenant_id=t.id AND r.name='RTC Room 1' \
   JOIN cameras c ON c.tenant_id=t.id AND c.name='RTC Camera 1' \
   WHERE t.slug='rtc-load' ORDER BY cs.name" > scripts/load-test/manifest.csv
python scripts/load-test/load.py --classes 84 --frames 3 --concurrency 12 --budget 600
# cleanup afterwards:
docker exec -i classsight-postgres-1 psql -U classsight -d classsight -v ON_ERROR_STOP=1 \
  < scripts/load-test/cleanup.sql
```

Note: `finalise` may complete before asynchronously processed frames are
merged into the accumulator — observed "no frames processed before finalise"
warnings under concurrency. Attendance records still persist correctly for
frames processed in time; if this matters for a pilot, finalise after the
last frame's processing completes (the UI already waits for frame responses).

## Container / Docker logs

Do not delete container log files from inside the application. Use Docker's
built-in log rotation in `docker-compose.yml` (or `/etc/docker/daemon.json`) and
inspect/rotate logs manually from the host when needed:

```bash
# View recent logs without growing disk:
docker compose logs --tail=200 backend-spring

# Check container log disk usage (host):
docker system df -v

# Configure bounded JSON logs in daemon.json (requires Docker daemon reload):
# { "log-driver": "json-file", "log-opts": { "max-size": "20m", "max-file": "5" } }
```
