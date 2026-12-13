# Pilot Start — simple steps

Goal: get ClassSight running for one lecture on a college computer, with real
data, in under an hour.

## Option A — college computer (recommended for pilot)

1. Install Docker Desktop (or Docker Engine + Compose v2) on the college
   computer. Verify: `docker --version`, `docker compose version`.
2. Copy the repo folder to the machine (USB or college file share), or
   `git clone` it if the machine has internet access to GitHub.
3. Copy `.env.example` to `.env` and fill in:
   - `POSTGRES_PASSWORD`, `JWT_SECRET`, `MINIO_ROOT_USER/PASSWORD`
   - `NEXT_PUBLIC_API_BASE_URL` — the address teachers will open
     (e.g. `http://<college-ip>:3000` or the machine's LAN IP).
   - Mail settings: point `MAIL_HOST` at the college SMTP, or leave Mailpit
     for the pilot (in-app notifications still work).
4. Start the stack: `docker compose up -d --build`
   (first build takes a while — the face-service compiles models).
5. Open `http://<machine-ip>:3000` in a browser on the same network.
6. Log in as the institution admin created during signup, or use the
   credentials file the installer was given.

## Option B — hosted server

Same as above on any Linux VPS with Docker. Put it behind HTTPS (the college
may require this) and set `NEXT_PUBLIC_API_BASE_URL` to the public URL.

## First lecture checklist

1. Admin: create the class/section, load the student roster (CSV/Excel import
   on the Students page works — `.xlsx` supported).
2. Each student enrols their face once from a consented photo (teacher or
   student portal, depending on the flow enabled).
3. Teacher opens the Today page, picks the class, takes the lecture photo.
4. Resolve REVIEW rows, confirm absences, finalise.
5. Follow `docs/pilot-checklist.md` for the measured comparison.

## If something breaks

- `docker compose ps` — every service should be `healthy`/`Up`.
- `docker compose logs backend-spring` and `logs face-service` for errors.
- Face recognition does not need internet after the image is built.
- Do not change recognition thresholds — they are frozen and tuned.
