<p align="center">
  <img src="docs/brand/readme-banner.svg" alt="ClassSight — Attendance that keeps faculty in control" width="800"/>
</p>

# ClassSight

Biometric classroom attendance: teachers photograph the class, face
recognition drafts attendance, teachers review and finalise. Spring Boot API,
FastAPI face service, Next.js frontend, PostgreSQL, MinIO, RabbitMQ — all in
Docker Compose.

## Quick start

```bash
cp .env.example .env        # fill in secrets
docker compose up -d --build
# open http://localhost:3000 — sign up to create an institution (free pilot)
```

See `docs/local-startup-runbook.md` for details and `docs/pilot-start.md` for
installing on a college computer.

## Repository layout

| Path | What |
|---|---|
| `backend-spring/` | Spring Boot API (Flyway migrations, tests) |
| `frontend-next/` | Next.js 14 app (public, auth, dashboards, portals) |
| `face-service-fastapi/` | Face detection/embedding service (frozen pipeline) |
| `tools/face-eval/` | Offline face-recognition eval harness |
| `golden-set/` | Eval dataset for the harness |
| `tests/` | API / e2e / prod test suites |
| `scripts/` | Load test, ops and validation scripts |
| `docs/` | Documentation (index below) |
| `k8s/`, `observability/` | Kubernetes manifests, monitoring |

## Docs index

- Start here: `docs/local-startup-runbook.md`, `docs/pilot-start.md`
- Pilot: `docs/pilot-checklist.md`, `docs/pilot-plan.md`
- Product: `docs/features.md`, `docs/architecture.md`, `docs/recognition.md`
- Billing/payments: `docs/plans.md`, `docs/razorpay.md`
- Ops: `docs/deployment.md`, `docs/server.md`, `docs/operations.md`
- Security: `docs/security.md`, `docs/auth.md`, `docs/incident-plan.md`
- API: `docs/api.md`, `docs/portal.md`, `docs/integrations.md`
- Cleanup: `docs/cleanup-list.md`

## Status

v0.7.0-beta.1 — pricing, self-serve signup, Razorpay test-mode checkout,
owner console (profit view + manual billing), demo data removed, mandatory
2FA for platform owner. Recognition thresholds are frozen; see
`docs/recognition.md` and `docs/known-limitations.md`.
