# Cleanup list — v0.7.0-beta.1

Audit of repo contents before cleanup. Categories: KEEP / DELETE / MOVE.

## KEEP

| Path | Reason |
|---|---|
| `backend-spring/` | Spring Boot API, migrations V3–V40, tests |
| `frontend-next/` | Next.js app, all real-API pages |
| `face-service-fastapi/` | Frozen recognition pipeline + its tests/fixtures |
| `tools/face-eval/` | Offline eval harness (spec: keep) |
| `tools/eval/` | Eval tooling referenced by harness docs |
| `golden-set/` | Eval dataset used by face-eval harness |
| `tests/` | API/e2e/prod test suites |
| `scripts/load-test/` | New load-test seed/run/cleanup |
| `scripts/migrate-captures-to-minio.sh`, `validate_k8s_manifest.py`, `Test-Prod*.ps1`, `New-ProdSecrets.ps1` | Ops tooling still relevant |
| `scripts/dev.py` | Dev lifecycle helper |
| `docs/` (minus entries below) | Current documentation |
| `docker-compose*.yml`, `Caddyfile`, `.env*.example`, `.trivyignore` | Deployment config |
| `README.md`, `CHANGELOG.md`, `PRIVACY.md` | Top-level docs |
| `.work/LAST_SPEC.md`, `.work/PROGRESS_LAST.md` | Spec + progress (gitignored) |
| `FINAL_LAST.md` (to be written) | Current final report (gitignored) |
| `k8s/`, `observability/` | Deployment manifests, dashboards |

## DELETE

| Path | Reason |
|---|---|
| `docs/a4-benchmark/` | Old benchmark scripts + result JSONs (superseded) |
| `docs/edge-spike/` | Old detection spike crops + results |
| `scripts/edge_detection_spike.py` | Depends on deleted edge-spike output |
| `scripts/demo.py` | Demo lifecycle helper; demo accounts removed |
| `scripts/Reset-DemoData.ps1` | Resets demo data that no longer exists |
| `DEMO_GUIDE.md` | Documents removed demo mode |
| `BACKEND_STATE.md` | Stale point-in-time backend state dump |
| `FINAL_FRONTEND.md`, `FINAL_MASTER.md` (tracked copies) | Old agent reports; current report is FINAL_LAST.md |
| `test_*.py` at repo root | One-off verification scripts superseded by `tests/` |
| `__pycache__/`, `.pytest_cache/` | Python caches (gitignored anyway) |
| `frontend-next/.next/`, `backend-spring/target/` | Build output (gitignored anyway) |
| `.work/trivy-m2/`, `.work/v3/` | Scanner caches / old traces (gitignored, ~GBs) |
| `docs/demo-readiness-log.md`, `docs/final-push-log.md`, `docs/infra-upgrade-log.md`, `docs/accuracy-upgrade-log.md` | Historical agent logs |

## MOVE (outside repo)

| Path | Destination | Reason |
|---|---|---|
| College report / PPT / patent files | `~/classsight-backups/moved-docs/` | Not code; spec requires moving out of repo. None found tracked in repo — checked `*.ppt*`, `*.docx`, `*patent*`, `*report*.pdf`: no matches. |

## Notes

- `.env` is tracked in git history (pre-existing). File kept per rules; flagged
  in `docs/security.md` — secrets must be rotated before any public release.
- `frontend-next` dependencies audited: removed workspace/demo libs already
  deleted in Phase 6; no unused package found worth the churn of removal.
- Old `FINAL_*.md` files at root are gitignored; untracked ones left on disk,
  tracked stale copies deleted above.
