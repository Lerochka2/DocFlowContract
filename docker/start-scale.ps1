$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path

try {
    # обычная кнопка собирает актуальные образы и проверяет базовую конфигурацию.
    & (Join-Path $PSScriptRoot 'start.ps1')
    if ($LASTEXITCODE -ne 0) { throw 'Не удалось подготовить DocFlow к масштабированному запуску.' }
    Set-Location -LiteralPath $repo
    $files = @('-f', 'compose.yaml', '-f', 'docker/compose.scale.yaml')
    if (Test-Path -LiteralPath '.docker-prebuilt') {
        $files += @('-f', 'docker/compose.prebuilt.yaml')
    }
    docker compose @files --env-file .env.docker up --detach --no-build --wait --wait-timeout 300
    if ($LASTEXITCODE -ne 0) { throw 'Дополнительные обработчики не запустились.' }
    Write-Host 'DocFlow работает с двумя AI-экземплярами и отдельным обработчиком пакетов.'
} catch {
    Write-Host $_.Exception.Message -ForegroundColor Red
    exit 1
}
