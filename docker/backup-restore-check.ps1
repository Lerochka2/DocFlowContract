param([string]$BackupDirectory)

$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '..')).Path
$envFile = Join-Path $repo '.env.docker'
$storage = Join-Path $repo 'storage'
$volume = 'docflow-contract_mysql_data'
$helperImage = 'node:22-alpine'
$restoreCompose = Join-Path $PSScriptRoot 'compose.restore-check.yaml'
$suffix = [Guid]::NewGuid().ToString('N').Substring(0, 10)
$project = "docflow-restore-$suffix"
$restoreVolume = "${project}_restore_mysql"
$scratch = Join-Path ([IO.Path]::GetTempPath()) "docflow-restore-$suffix"
$restoreCreated = $false
$backupCreated = $false

function Invoke-Docker([string[]]$Arguments) {
    $output = & docker @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "Команда Docker завершилась с кодом $LASTEXITCODE."
    }
    return $output
}

function Invoke-RestoreCompose([string[]]$Arguments) {
    return Invoke-Docker (@('compose', '-f', $restoreCompose, '-p', $project,
        '--env-file', $envFile) + $Arguments)
}

function Get-DbValue([string]$Sql) {
    # передаём SQL через stdin: Windows PowerShell 5.1 удаляет внутренние кавычки
    # аргумента sh -c, из-за чего прежний mysql -e "$1" получал пустой запрос.
    $command = @('compose', '-f', $restoreCompose, '-p', $project,
        '--env-file', $envFile, 'exec', '-T', 'db', 'sh', '-c',
        'MYSQL_PWD=$MYSQL_ROOT_PASSWORD exec mysql -uroot --batch --raw --skip-column-names docflow_contract')
    $lines = @($Sql | & docker @command)
    if ($LASTEXITCODE -ne 0) {
        throw "Не удалось выполнить SQL в тестовой БД (код $LASTEXITCODE)."
    }
    return $lines
}

function Get-FileManifest([string]$Root) {
    $prefix = $Root.TrimEnd([IO.Path]::DirectorySeparatorChar) + [IO.Path]::DirectorySeparatorChar
    $items = @(Get-ChildItem -LiteralPath $Root -Force -Recurse)
    if (@($items | Where-Object { $_.Attributes -band [IO.FileAttributes]::ReparsePoint }).Count -gt 0) {
        throw 'В папке документов обнаружена ссылка; резервное копирование остановлено.'
    }
    $files = @($items | Where-Object { -not $_.PSIsContainer } | Sort-Object FullName)
    return @($files | ForEach-Object {
        [pscustomobject]@{
            path = $_.FullName.Substring($prefix.Length).Replace('\', '/')
            bytes = $_.Length
            sha256 = (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
        }
    })
}

try {
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) { throw 'Docker не установлен.' }
    if (-not (Test-Path -LiteralPath $envFile -PathType Leaf)) { throw 'Не найден .env.docker.' }
    if (-not (Test-Path -LiteralPath $storage -PathType Container)) { throw 'Не найдена папка storage.' }
    if (-not (Test-Path -LiteralPath $restoreCompose -PathType Leaf)) { throw 'Не найдена тестовая конфигурация.' }

    $dockerServer = @(Invoke-Docker @('info', '--format', '{{.ServerVersion}}'))
    $labels = @(Invoke-Docker @('volume', 'inspect', $volume, '--format', '{{json .Labels}}'))
    $volumeLabels = $labels[0] | ConvertFrom-Json
    if ($volumeLabels.'com.docker.compose.project' -ne 'docflow-contract' -or
        $volumeLabels.'com.docker.compose.volume' -ne 'mysql_data') {
        throw 'Том БД не совпадает с рабочим томом DocFlow.'
    }
    $running = @(Invoke-Docker @('ps', '-q', '--filter', "volume=$volume")) | Where-Object { $_ }
    if ($running.Count -gt 0) {
        throw 'Для согласованной холодной копии сначала остановите DocFlow через docker/stop.ps1.'
    }

    if ([string]::IsNullOrWhiteSpace($BackupDirectory)) {
        $BackupDirectory = Join-Path (Split-Path -Parent $repo) ('DocFlow-backup-' +
            (Get-Date -Format 'yyyy-MM-dd-HHmmss'))
    }
    $backup = [IO.Path]::GetFullPath($BackupDirectory)
    $storageFull = [IO.Path]::GetFullPath($storage).TrimEnd('\')
    $repoFull = [IO.Path]::GetFullPath($repo).TrimEnd('\')
    if ($backup.Equals($repoFull, [StringComparison]::OrdinalIgnoreCase) -or
        $backup.StartsWith($repoFull + '\', [StringComparison]::OrdinalIgnoreCase) -or
        $backup.Equals($storageFull, [StringComparison]::OrdinalIgnoreCase) -or
        $backup.StartsWith($storageFull + '\', [StringComparison]::OrdinalIgnoreCase)) {
        throw 'Папка копии должна находиться вне репозитория и storage.'
    }
    if (Test-Path -LiteralPath $backup) { throw "Папка копии уже существует: $backup" }

    New-Item -ItemType Directory -Path $backup | Out-Null
    $backupCreated = $true
    $backupDocs = Join-Path $backup 'documents'
    New-Item -ItemType Directory -Path $backupDocs | Out-Null
    $archive = Join-Path $backup 'mysql-volume.tar'
    Write-Host 'Копирую остановленный том БД только для чтения...'
    Invoke-Docker @('run', '--rm',
        '--mount', "type=volume,source=$volume,target=/source,readonly",
        '--mount', "type=bind,source=$backup,target=/backup",
        $helperImage, 'tar', '-C', '/source', '-cf', '/backup/mysql-volume.tar', '.') | Out-Null
    if ((Get-Item -LiteralPath $archive).Length -le 0) { throw 'Архив базы пуст.' }

    Write-Host 'Копирую документы и сверяю контрольные суммы...'
    $sourceManifest = @(Get-FileManifest $storage)
    if ($sourceManifest.Count -gt 0) {
        Copy-Item -Path (Join-Path $storage '*') -Destination $backupDocs -Recurse -Force
    }
    $backupManifest = @(Get-FileManifest $backupDocs)
    if ((@($sourceManifest | ConvertTo-Json -Depth 3) -join "`n") -ne
        (@($backupManifest | ConvertTo-Json -Depth 3) -join "`n")) {
        throw 'Контрольные суммы документов в копии не совпадают с оригиналами.'
    }

    $archiveHash = (Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash.ToLowerInvariant()
    New-Item -ItemType Directory -Path $scratch | Out-Null
    $restoredDocs = Join-Path $scratch 'documents'
    New-Item -ItemType Directory -Path $restoredDocs | Out-Null
    if ($backupManifest.Count -gt 0) {
        Copy-Item -Path (Join-Path $backupDocs '*') -Destination $restoredDocs -Recurse -Force
    }
    $restoredManifest = @(Get-FileManifest $restoredDocs)
    if ((@($backupManifest | ConvertTo-Json -Depth 3) -join "`n") -ne
        (@($restoredManifest | ConvertTo-Json -Depth 3) -join "`n")) {
        throw 'Восстановленные документы не совпадают с копией.'
    }

    Write-Host 'Восстанавливаю БД в отдельный тестовый том...'
    $restoreCreated = $true
    Invoke-RestoreCompose @('create', 'db') | Out-Null
    $attached = @(Invoke-Docker @('ps', '-q', '--filter', "volume=$restoreVolume")) | Where-Object { $_ }
    if ($attached.Count -gt 0) { throw 'Тестовый том уже подключён к работающему контейнеру.' }
    Invoke-Docker @('run', '--rm',
        '--mount', "type=volume,source=$restoreVolume,target=/target",
        '--mount', "type=bind,source=$backup,target=/backup,readonly",
        $helperImage, 'tar', '-C', '/target', '-xf', '/backup/mysql-volume.tar') | Out-Null
    Invoke-RestoreCompose @('up', '-d', '--wait', '--wait-timeout', '180', 'db') | Out-Null
    $mysqlVersion = @(Get-DbValue 'SELECT VERSION();')[0]

    $tables = @(Get-DbValue 'SHOW TABLES;')
    foreach ($table in $tables) {
        if ($table -notmatch '^[A-Za-z0-9_]+$') { throw 'Некорректное имя таблицы в восстановленной базе.' }
        $check = @(Get-DbValue "CHECK TABLE $table;")
        if (@($check | Where-Object { $_ -match "`tstatus`tOK$" }).Count -ne 1) {
            throw "Не прошла проверка таблицы $table."
        }
    }
    $tableCount = $tables.Count
    if ($tableCount -le 0) { throw 'Восстановленная база не содержит таблиц.' }
    $documentCount = [int](@(Get-DbValue 'SELECT COUNT(*) FROM documents;')[0])
    $storedRows = @(Get-DbValue 'SELECT stored_name, sha256_checksum, size_bytes, encrypted FROM stored_files ORDER BY id;')
    foreach ($row in $storedRows) {
        $columns = $row -split "`t"
        if ($columns.Count -ne 4 -or $columns[0] -notmatch '^[A-Za-z0-9._-]+$' -or $columns[0].Contains('..')) {
            throw 'Некорректная запись о файле в восстановленной базе.'
        }
        $file = Join-Path $restoredDocs $columns[0]
        if (-not (Test-Path -LiteralPath $file -PathType Leaf)) { throw "Отсутствует восстановленный файл: $($columns[0])" }
        if ((Get-Item -LiteralPath $file).Length -ne [long]$columns[2]) { throw "Неверный размер файла: $($columns[0])" }
        if ($columns[3] -eq '0' -and
            (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ne $columns[1]) {
            throw "Неверная контрольная сумма файла: $($columns[0])"
        }
    }

    Invoke-RestoreCompose @('down', '--volumes', '--remove-orphans') | Out-Null
    $restoreCreated = $false

    $result = [pscustomobject]@{
        verifiedAtUtc = [DateTime]::UtcNow.ToString('o')
        dockerServerVersion = $dockerServer[0]
        mysqlVersion = $mysqlVersion
        mysqlArchiveBytes = (Get-Item -LiteralPath $archive).Length
        mysqlArchiveSha256 = $archiveHash
        tableCount = $tableCount
        documentCount = $documentCount
        storedFileCount = $storedRows.Count
        copiedFileCount = $backupManifest.Count
        copiedFileBytes = [long](($backupManifest | Measure-Object -Property bytes -Sum).Sum)
        documents = $backupManifest
    }
    $result | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $backup 'verification.json') -Encoding UTF8
    Write-Host "Копия и проверка восстановления готовы: $backup"
    Write-Host "Таблиц: $tableCount; документов в БД: $documentCount; файлов: $($storedRows.Count)."
} catch {
    Write-Host "Проверка не завершена: $($_.Exception.Message)" -ForegroundColor Red
    if ($backupCreated) { Write-Host "Неполная копия оставлена для проверки: $backup" }
    exit 1
} finally {
    if ($restoreCreated) {
        try { Invoke-RestoreCompose @('down', '--volumes', '--remove-orphans') | Out-Null }
        catch { Write-Host "Не удалось удалить тестовую среду $project`: $($_.Exception.Message)" -ForegroundColor Yellow }
    }
    $tempRoot = [IO.Path]::GetFullPath([IO.Path]::GetTempPath()).TrimEnd('\') + '\'
    $scratchFull = [IO.Path]::GetFullPath($scratch)
    if ($scratchFull.StartsWith($tempRoot, [StringComparison]::OrdinalIgnoreCase) -and
        (Split-Path -Leaf $scratchFull) -eq "docflow-restore-$suffix" -and
        (Test-Path -LiteralPath $scratchFull)) {
        Remove-Item -LiteralPath $scratchFull -Recurse -Force
    }
}
