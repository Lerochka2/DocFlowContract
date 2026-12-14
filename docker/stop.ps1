$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
try {
    Set-Location -LiteralPath $repo
    if (-not (Test-Path -LiteralPath '.env.docker')) {
        throw 'DocFlow ещё не запускался через Docker.'
    }
    docker compose --env-file .env.docker stop
    if ($LASTEXITCODE -ne 0) { throw 'Не удалось остановить DocFlow.' }
    Write-Host 'DocFlow остановлен. Документы и данные базы сохранены.'
} catch {
    Write-Host $_.Exception.Message -ForegroundColor Red
    exit 1
}
