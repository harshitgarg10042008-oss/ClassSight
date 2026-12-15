param(
    [string]$EnvFile
)

$ErrorActionPreference = "Stop"
$repoRoot = Split-Path -Parent $PSScriptRoot
$generatedEnv = $false
$composeConfigured = $false
$composeProject = "classsight-b5"
$logDirectory = Join-Path $repoRoot ".work\logs\b5"
$originalBackendUrl = $env:CLASSSIGHT_BACKEND_URL
$originalTlsVerify = $env:CLASSSIGHT_TLS_VERIFY
$originalUser = $env:CLASSSIGHT_USER
$originalPassword = $env:CLASSSIGHT_PASSWORD
$composeBase = @(
    "-p", $composeProject,
    "-f", "docker-compose.yml",
    "-f", "docker-compose.prod.yml"
)

Push-Location $repoRoot
try {
    New-Item -ItemType Directory -Force -Path $logDirectory | Out-Null

    if ([string]::IsNullOrWhiteSpace($EnvFile)) {
        $EnvFile = (& "$PSScriptRoot\New-ProdSecrets.ps1" | Select-Object -Last 1)
        $generatedEnv = $true
    }
    $EnvFile = (Resolve-Path -LiteralPath $EnvFile).Path
    $composeConfigured = $true

    docker compose @composeBase --env-file $EnvFile config --quiet
    if ($LASTEXITCODE -ne 0) {
        throw "Production compose configuration is invalid."
    }

    $previousErrorActionPreference = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        docker compose up -d *> (Join-Path $logDirectory "dev-start.log")
        $devStartExitCode = $LASTEXITCODE
    }
    finally {
        $ErrorActionPreference = $previousErrorActionPreference
    }
    if ($devStartExitCode -ne 0) {
        throw "Could not ensure the normal development stack is running."
    }

    docker compose --progress quiet @composeBase --env-file $EnvFile --profile observability up -d --build --wait --wait-timeout 900 *> (Join-Path $logDirectory "prod-up.log")
    if ($LASTEXITCODE -ne 0) {
        Get-Content -LiteralPath (Join-Path $logDirectory "prod-up.log") -Tail 80
        throw "Production-like stack failed to build or become healthy."
    }

    $fixtureSuffix = [Guid]::NewGuid().ToString("N").Substring(0, 10)
    $fixtureSql = @"
DO `$`$
DECLARE
    v_tenant_id BIGINT;
    v_teacher_id BIGINT;
    v_room_id BIGINT;
    v_subject_id BIGINT;
    v_section_id BIGINT;
BEGIN
    -- Self-contained fixture: demo accounts were removed, so create an isolated
    -- tenant + teacher (password 'LoadTest#123', bcrypt below matches seed.sql).
    INSERT INTO public.tenants (name, slug, status, plan_key, created_at, updated_at)
    SELECT 'B5 Smoke College', 'b5-smoke', 'ACTIVE', 'advanced', now(), now()
    WHERE NOT EXISTS (SELECT 1 FROM public.tenants WHERE slug = 'b5-smoke');
    INSERT INTO public.users (username, email, password, full_name, role, enabled, email_verified,
                              must_change_password, failed_login_count, tenant_id, created_at, updated_at)
    SELECT 'b5_teacher', 'b5_teacher@smoke.test',
           '`$2b`$12`$XHRPX1MC3zufbabr0ZuNUeHvbiknbAQZct6u.WzFbDTXMUvd.Nf/W',
           'B5 Smoke Teacher', 'TEACHER', true, true, false, 0, t.id, now(), now()
    FROM public.tenants t WHERE t.slug = 'b5-smoke'
      AND NOT EXISTS (SELECT 1 FROM public.users WHERE username = 'b5_teacher');
    SELECT tenant_id INTO v_tenant_id FROM public.users WHERE username = 'b5_teacher';
    SELECT id INTO v_teacher_id FROM public.users WHERE username = 'b5_teacher' AND tenant_id = v_tenant_id;
    IF v_tenant_id IS NULL OR v_teacher_id IS NULL THEN
        RAISE EXCEPTION 'B5 smoke account or tenant fixture is missing';
    END IF;
    UPDATE public.tenants SET plan_key = 'advanced' WHERE id = v_tenant_id;
    INSERT INTO public.rooms (name, building, floor, capacity, active, tenant_id, created_at)
    VALUES ('B5_Room_$fixtureSuffix', 'B5 Test', 0, 1, true, v_tenant_id, now())
    RETURNING id INTO v_room_id;
    INSERT INTO public.subjects (code, name, description, active, tenant_id, created_at)
    VALUES ('B5_$fixtureSuffix', 'B5 Test Subject', 'Synthetic smoke fixture', true, v_tenant_id, now())
    RETURNING id INTO v_subject_id;
    INSERT INTO public.class_sections (name, description, academic_year, active, tenant_id, created_at)
    VALUES ('B5_Class_$fixtureSuffix', 'Synthetic smoke fixture', 2026, true, v_tenant_id, now())
    RETURNING id INTO v_section_id;
    INSERT INTO public.cameras (name, room_id, status, stream_url, tenant_id, created_at)
    VALUES ('B5_Camera_$fixtureSuffix', v_room_id, 'ONLINE', NULL, v_tenant_id, now());
    INSERT INTO public.faculty_subject_assignments
        (faculty_id, subject_id, class_section_id, active, tenant_id, created_at)
    VALUES (v_teacher_id, v_subject_id, v_section_id, true, v_tenant_id, now());
END
`$`$;
"@
    docker compose @composeBase --env-file $EnvFile exec -T postgres psql -U classsight -d classsight -v ON_ERROR_STOP=1 -c $fixtureSql
    if ($LASTEXITCODE -ne 0) {
        throw "Could not create isolated synthetic B5 capture fixtures."
    }
    $cameraFixtureCount = docker compose @composeBase --env-file $EnvFile exec -T postgres psql -U classsight -d classsight -At -c "SELECT count(*) FROM public.cameras WHERE name LIKE 'B5_Camera_%' AND status = 'ONLINE'"
    if ($LASTEXITCODE -ne 0 -or [int]($cameraFixtureCount | Select-Object -Last 1) -lt 1) {
        throw "The isolated B5 camera fixture was not created as ONLINE."
    }

    $env:CLASSSIGHT_BACKEND_URL = "https://localhost"
    $env:CLASSSIGHT_TLS_VERIFY = "false"
    $env:CLASSSIGHT_USER = "b5_teacher"
    $env:CLASSSIGHT_PASSWORD = "LoadTest#123"
    python -m pytest -q tests/prod/test_proxy_flow.py *> (Join-Path $logDirectory "prod-proxy-pytest.log")
    if ($LASTEXITCODE -ne 0) {
        Get-Content -LiteralPath (Join-Path $logDirectory "prod-proxy-pytest.log") -Tail 100
        throw "Caddy HTTPS login/capture/review/finalize smoke test failed."
    }

    $metrics = @()
    for ($attempt = 0; $attempt -lt 15; $attempt++) {
        $metrics = docker compose @composeBase --env-file $EnvFile --profile observability exec -T prometheus promtool query instant http://localhost:9090 classsight_email_outbox_pending 2>&1
        if ($LASTEXITCODE -eq 0 -and ($metrics -join "`n") -match "classsight_email_outbox_pending") {
            break
        }
        Start-Sleep -Seconds 2
    }
    if ($LASTEXITCODE -ne 0 -or ($metrics -join "`n") -notmatch "classsight_email_outbox_pending") {
        throw "Prometheus metric query failed: $($metrics -join ' ')"
    }

    $health = Invoke-WebRequest -Uri "http://localhost:3001/api/health" -UseBasicParsing -TimeoutSec 20
    if ($health.StatusCode -ne 200) {
        throw "Grafana health check failed."
    }

    $grafanaEnv = ConvertFrom-StringData -StringData (Get-Content -LiteralPath $EnvFile -Raw)
    $basic = [Convert]::ToBase64String([Text.Encoding]::ASCII.GetBytes("admin:$($grafanaEnv.GRAFANA_ADMIN_PASSWORD)"))
    $dashboards = Invoke-WebRequest -Uri "http://localhost:3001/api/search?query=ClassSight%20Production" `
        -Headers @{ Authorization = "Basic $basic" } -UseBasicParsing -TimeoutSec 20
    if ($dashboards.StatusCode -ne 200 -or $dashboards.Content -notmatch "classsight-production-readiness") {
        throw "Provisioned Grafana dashboard was not found."
    }
    $datasource = Invoke-WebRequest -Uri "http://localhost:3001/api/datasources/uid/prometheus" `
        -Headers @{ Authorization = "Basic $basic" } -UseBasicParsing -TimeoutSec 20
    if ($datasource.StatusCode -ne 200 -or $datasource.Content -notmatch '"uid"\s*:\s*"prometheus"') {
        throw "Provisioned Grafana Prometheus datasource does not match the dashboard UID."
    }
}
finally {
    $previousErrorActionPreference = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        if ($composeConfigured) {
            docker compose @composeBase --env-file $EnvFile --profile observability down --volumes --remove-orphans *> (Join-Path $logDirectory "prod-down.log")
            if ($LASTEXITCODE -ne 0) {
                Write-Warning "Could not fully remove the isolated B5 project."
            }
        }
        docker compose up -d *> (Join-Path $logDirectory "dev-restore.log")
        if ($LASTEXITCODE -ne 0) {
            Write-Warning "Could not restore the normal development stack."
        }
    }
    finally {
        $ErrorActionPreference = $previousErrorActionPreference
    }

    if ($null -eq $originalBackendUrl) {
        Remove-Item Env:CLASSSIGHT_BACKEND_URL -ErrorAction SilentlyContinue
    }
    else {
        $env:CLASSSIGHT_BACKEND_URL = $originalBackendUrl
    }
    if ($null -eq $originalTlsVerify) {
        Remove-Item Env:CLASSSIGHT_TLS_VERIFY -ErrorAction SilentlyContinue
    }
    else {
        $env:CLASSSIGHT_TLS_VERIFY = $originalTlsVerify
    }
    if ($null -eq $originalUser) {
        Remove-Item Env:CLASSSIGHT_USER -ErrorAction SilentlyContinue
    }
    else {
        $env:CLASSSIGHT_USER = $originalUser
    }
    if ($null -eq $originalPassword) {
        Remove-Item Env:CLASSSIGHT_PASSWORD -ErrorAction SilentlyContinue
    }
    else {
        $env:CLASSSIGHT_PASSWORD = $originalPassword
    }
    Pop-Location
}
