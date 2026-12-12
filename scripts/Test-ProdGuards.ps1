$ErrorActionPreference = "Stop"
$repoRoot = Split-Path -Parent $PSScriptRoot

Push-Location $repoRoot
try {
    $source = (Resolve-Path "backend-spring").Path
    $mount = "type=bind,source=$source,target=/workspace"
    $previousErrorActionPreference = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        docker run --rm --mount $mount --workdir /workspace maven:3.9-eclipse-temurin-17 `
            mvn -B -Dtest=ProdConfigAndCsrfTest test 2>&1
        $dockerExitCode = $LASTEXITCODE
    }
    finally {
        $ErrorActionPreference = $previousErrorActionPreference
    }
    if ($dockerExitCode -ne 0) {
        throw "Production guard matrix tests failed."
    }
}
finally {
    Pop-Location
}
