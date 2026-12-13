param(
    [string]$Path = (Join-Path $env:LOCALAPPDATA "ClassSight\.env.prod.throwaway")
)

$ErrorActionPreference = "Stop"

function New-RandomBytes([int]$Count) {
    $bytes = New-Object byte[] $Count
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $rng.GetBytes($bytes)
    }
    finally {
        $rng.Dispose()
    }
    return ,$bytes
}

function New-RandomToken([int]$Count) {
    $value = [Convert]::ToBase64String((New-RandomBytes $Count))
    return $value.TrimEnd("=").Replace("+", "-").Replace("/", "_")
}

$absolutePath = [System.IO.Path]::GetFullPath($Path)
$directory = Split-Path -Parent $absolutePath
New-Item -ItemType Directory -Force -Path $directory | Out-Null

$masterKey = [Convert]::ToBase64String((New-RandomBytes 32))
$lines = @(
    "POSTGRES_DB=classsight"
    "POSTGRES_USER=classsight"
    "POSTGRES_PASSWORD=$(New-RandomToken 36)"
    "JWT_SECRET=$(New-RandomToken 48)"
    "COOKIE_SECURE=true"
    "CORS_ALLOWED_ORIGINS=https://localhost"
    "MINIO_ACCESS_KEY=cs$(New-RandomToken 18)"
    "MINIO_SECRET_KEY=$(New-RandomToken 36)"
    "RABBITMQ_USER=classsight"
    "RABBITMQ_PASSWORD=$(New-RandomToken 36)"
    "ENCRYPTION_MASTER_KEYS=b5local:$masterKey"
    "FACE_SERVICE_API_KEY=$(New-RandomToken 36)"
    "MAIL_HOST=smtp.invalid"
    "MAIL_PORT=587"
    "MAIL_USERNAME="
    "MAIL_PASSWORD="
    "MAIL_FROM=smoke@classsight.invalid"
    "MAIL_TOKEN_ENCRYPTION_KEY=$(New-RandomToken 36)"
    "MAIL_ACTION_BASE_URL=https://localhost"
    "NEXT_PUBLIC_API_BASE_URL=https://localhost"
    "GRAFANA_ADMIN_PASSWORD=$(New-RandomToken 36)"
)
Set-Content -LiteralPath $absolutePath -Value ($lines -join "`r`n") -Encoding ASCII

$identity = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
icacls.exe $absolutePath /inheritance:r /grant:r "${identity}:(F)" | Out-Null
if ($LASTEXITCODE -ne 0) {
    throw "Could not restrict generated secret file permissions to the current user."
}

Write-Output $absolutePath
