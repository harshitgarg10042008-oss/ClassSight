# Testing

Start the local services cleanly with Docker Compose (`docker compose up -d --build`).

```powershell
docker exec classsight-face-service-fastapi-1 python -m pytest -q
docker run --rm -v "${PWD}\backend-spring:/app" -w /app maven:3.9-eclipse-temurin-17 mvn -B test
cd frontend-next; npm run typecheck; npm run test:i18n; npm run test:plans; npm run test:owner-config; npm run test:contrast; npm run build
.\.venv\Scripts\python.exe -m pytest tests/e2e/test_no_leak.py tests/e2e/test_owner_ui.py tests/e2e/test_auth_split_layout.py tests/e2e/test_public_layout.py tests/e2e/test_scene3d.py tests/e2e/test_interactivity.py tests/e2e/test_pricing.py -v
.\.venv\Scripts\python.exe -m pytest tests/api/test_owner_console.py tests/api/test_owner_settings.py -v
```

E2E and owner suites use ephemeral `RTC_`-prefixed test tenants/users cleaned up via `tests/rtc_cleanup.py` so no synthetic data leaks into the database. Browser tests use headless Chromium and do not establish real-webcam recognition accuracy.
