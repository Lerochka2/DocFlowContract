param([switch]$PrepareOnly)
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$envFile = Join-Path $repo '.env.docker'
$loginFile = Join-Path $repo 'docker-login.txt'
$prebuiltMarker = Join-Path $repo '.docker-prebuilt'
$proxyProcess = $null

function New-Secret([int]$byteCount = 24) {
    $bytes = New-Object byte[] $byteCount
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return [Convert]::ToBase64String($bytes).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

function New-Base64Secret([int]$byteCount = 48) {
    $bytes = New-Object byte[] $byteCount
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
    return [Convert]::ToBase64String($bytes)
}

function Quote-Env([string]$value) {
    return "'" + $value.Replace("'", "\'") + "'"
}

function Start-PrebuiltBackend {
    $wrapper = Join-Path $repo 'backend\mvnw.cmd'
    if (-not (Test-Path -LiteralPath $wrapper)) {
        throw 'Не найден локальный сборщик Java-сервера.'
    }
    try {
        Push-Location -LiteralPath (Join-Path $repo 'backend')
        & $wrapper -o -q -DskipTests package
        $localBuildCode = $LASTEXITCODE
    } finally {
        Pop-Location
    }
    if ($localBuildCode -ne 0) {
        throw 'Не удалось собрать Java-сервер. Проверьте подключение к интернету и повторите запуск.'
    }
    docker compose -f compose.yaml -f docker/compose.prebuilt.yaml --env-file .env.docker up --detach --build --remove-orphans --wait --wait-timeout 300 --quiet-build
    if ($LASTEXITCODE -ne 0) {
        throw 'DocFlow не запустился. Проверьте Docker Desktop и свободны ли порты 4200 и 8080.'
    }
}

try {
    Set-Location -LiteralPath $repo
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
        throw 'Docker Desktop не установлен. Сначала установите и откройте Docker Desktop.'
    }

    if (-not (Test-Path -LiteralPath $envFile)) {
        $passwords = @{
            admin = New-Secret 15
            operator = New-Secret 15
            lawyer = New-Secret 15
            manager = New-Secret 15
        }
        $mailEmail = ''
        $mailPassword = ''
        $mailEmailFile = Join-Path $repo '.docflow-mail-email'
        $mailPasswordFile = Join-Path $repo '.docflow-mail-password'
        if (Test-Path -LiteralPath $mailEmailFile) {
            $mailEmail = (Get-Content -LiteralPath $mailEmailFile -Raw).Trim()
        }
        if (Test-Path -LiteralPath $mailPasswordFile) {
            $encryptedPassword = (Get-Content -LiteralPath $mailPasswordFile -Raw).Trim()
            $securePassword = ConvertTo-SecureString $encryptedPassword
            $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePassword)
            try {
                $mailPassword = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer).Replace(' ', '')
            } finally {
                [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)
            }
        }
        $lines = @()
        $lines += 'DOCFLOW_DB_PASSWORD=' + (New-Secret 24)
        $lines += 'DOCFLOW_DB_ROOT_PASSWORD=' + (New-Secret 24)
        $lines += 'DOCFLOW_JWT_SECRET=' + (New-Base64Secret 48)
        $lines += 'DOCFLOW_AI_INTERNAL_TOKEN=' + (New-Secret 32)
        $lines += 'DOCFLOW_ADMIN_PASSWORD=' + $passwords.admin
        $lines += 'DOCFLOW_OPERATOR_PASSWORD=' + $passwords.operator
        $lines += 'DOCFLOW_LAWYER_PASSWORD=' + $passwords.lawyer
        $lines += 'DOCFLOW_MANAGER_PASSWORD=' + $passwords.manager
        $lines += 'DOCFLOW_MAIL_USERNAME=' + (Quote-Env $mailEmail)
        $lines += 'DOCFLOW_MAIL_PASSWORD=' + (Quote-Env $mailPassword)
        $utf8 = New-Object System.Text.UTF8Encoding($false)
        [System.IO.File]::WriteAllText($envFile, ($lines -join "`n") + "`n", $utf8)

        $importFile = Join-Path $repo 'docker\mysql-init\01-current-data.sql'
        if (Test-Path -LiteralPath $importFile) {
            $loginText = "В Docker перенесена копия вашей текущей базы. Входите с прежними логинами и паролями.`n"
        } else {
            $loginText = "Логины и пароли для новой базы DocFlow:`nadmin: $($passwords.admin)`noperator: $($passwords.operator)`nlawyer: $($passwords.lawyer)`nmanager: $($passwords.manager)`n"
        }
        [System.IO.File]::WriteAllText($loginFile, $loginText, $utf8)
    }

    # старым установкам добавляем внутренний секрет, не изменяя существующие пароли.
    if (-not (Select-String -LiteralPath $envFile -Pattern '^DOCFLOW_AI_INTERNAL_TOKEN=' -Quiet)) {
        [System.IO.File]::AppendAllText($envFile, 'DOCFLOW_AI_INTERNAL_TOKEN=' + (New-Secret 32) + "`n", [System.Text.UTF8Encoding]::new($false))
    }

    if ($PrepareOnly) { return }

    docker info --format '{{.ServerVersion}}' *> $null
    if ($LASTEXITCODE -ne 0) {
        $desktop = Join-Path $env:ProgramFiles 'Docker\Docker\Docker Desktop.exe'
        if (-not (Test-Path -LiteralPath $desktop)) {
            throw 'Docker Desktop не запущен и его приложение не найдено.'
        }
        Write-Host 'Запускаю Docker Desktop и жду готовности...'
        Start-Process -FilePath $desktop
        $ready = $false
        for ($attempt = 0; $attempt -lt 90; $attempt++) {
            Start-Sleep -Seconds 2
            docker info --format '{{.ServerVersion}}' *> $null
            if ($LASTEXITCODE -eq 0) { $ready = $true; break }
        }
        if (-not $ready) { throw 'Docker Desktop не успел запуститься. Откройте его и повторите двойной щелчок.' }
    }

    # Some VPNs block container traffic while Windows itself can reach package servers.
    # A temporary local proxy keeps the one-click build usable on those connections.
    $python = Get-Command python -ErrorAction SilentlyContinue
    if ($python) {
        $proxyPort = 18372
        $listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, $proxyPort)
        try {
            $listener.Start()
            $listener.Stop()
        } catch {
            $listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, 0)
            $listener.Start()
            $proxyPort = $listener.LocalEndpoint.Port
            $listener.Stop()
        }
        $proxyScript = Join-Path $PSScriptRoot 'build-proxy.py'
        $proxyProcess = Start-Process -FilePath $python.Source -ArgumentList @('-u', ('"' + $proxyScript + '"'), "$proxyPort") -WindowStyle Hidden -PassThru
        Start-Sleep -Seconds 1
        if (-not $proxyProcess.HasExited) {
            $env:DOCFLOW_BUILD_PROXY = "http://host.docker.internal:$proxyPort"
            $env:DOCFLOW_BUILD_PROXY_HOST = 'host.docker.internal'
            $env:DOCFLOW_BUILD_PROXY_PORT = "$proxyPort"
        }
    }

    Write-Host 'Собираю и запускаю DocFlow. При первом запуске это может занять несколько минут...'
    if (Test-Path -LiteralPath $prebuiltMarker) {
        Start-PrebuiltBackend
    } else {
        docker compose --env-file .env.docker up --detach --build --remove-orphans --wait --wait-timeout 300 --quiet-build
        if ($LASTEXITCODE -ne 0) {
            Write-Host 'Сеть прервала сборку Java в Docker. Пробую собрать сервер из локальных библиотек...'
            Start-PrebuiltBackend
            [System.IO.File]::WriteAllText($prebuiltMarker, 'prebuilt', [System.Text.Encoding]::ASCII)
        }
    }
    Write-Host 'DocFlow готов: http://localhost:4200'
    Start-Process 'http://localhost:4200'
} catch {
    Write-Host 'Ошибка запуска DocFlow:' -ForegroundColor Red
    Write-Host $_.Exception.Message -ForegroundColor Red
    exit 1
} finally {
    if ($proxyProcess -and -not $proxyProcess.HasExited) {
        Stop-Process -Id $proxyProcess.Id -ErrorAction SilentlyContinue
    }
}
