import { spawn, spawnSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const frontend = dirname(dirname(fileURLToPath(import.meta.url)));
const root = dirname(frontend);
const envFile = join(root, '.env.docker');
const composeFile = join(root, 'docker', 'compose.e2e.yaml');
const scaleComposeFile = join(root, 'docker', 'compose.scale.yaml');
const scaled = process.env.DOCFLOW_E2E_SCALE === '1';
const cli = join(frontend, 'node_modules', 'playwright', 'cli.js');
const angularCli = join(frontend, 'node_modules', '@angular', 'cli', 'bin', 'ng.js');
const testWebUrl = 'http://127.0.0.1:4210/login';

if (!existsSync(envFile) || !existsSync(cli) || !existsSync(angularCli)) {
  console.error('Сначала запустите DocFlow через Docker и установите зависимости frontend (npm ci).');
  process.exit(1);
}

const testEnv = { ...process.env };
for (const line of readFileSync(envFile, 'utf8').split(/\r?\n/)) {
  const match = /^([A-Z0-9_]+)=(.*)$/.exec(line);
  if (match && !(match[1] in testEnv)) {
    testEnv[match[1]] = match[2].replace(/^'(.*)'$/, '$1');
  }
}

const composeArgs = ['compose', '-f', composeFile, ...(scaled ? ['-f', scaleComposeFile] : []), '--env-file', envFile];
const composeEnv = scaled ? { ...process.env, DOCFLOW_STORAGE_VOLUME: 'e2e_storage' } : process.env;
function run(command, args, cwd = root, env = process.env) {
  const result = spawnSync(command, args, { cwd, env, stdio: 'inherit' });
  if (result.error) throw result.error;
  return result.status ?? 1;
}

async function startWebServer() {
  const occupied = await fetch(testWebUrl, { signal: AbortSignal.timeout(2_000) }).then(() => true, () => false);
  if (occupied) throw new Error('Порт 4210 уже занят. Закройте другой тестовый интерфейс и повторите запуск.');
  const server = spawn(process.execPath, [angularCli, 'serve', '--host', '127.0.0.1', '--port', '4210'], {
    cwd: frontend,
    stdio: 'inherit',
    windowsHide: true,
  });
  const deadline = Date.now() + 120_000;
  while (Date.now() < deadline) {
    if (server.exitCode !== null) throw new Error('Тестовый интерфейс не запустился.');
    try {
      const response = await fetch(testWebUrl, { signal: AbortSignal.timeout(2_000) });
      if (response.ok) return server;
    } catch {
      // Angular ещё собирает интерфейс.
    }
    await new Promise(resolve => setTimeout(resolve, 500));
  }
  stopWebServer(server);
  throw new Error('Превышено время ожидания тестового интерфейса.');
}

function stopWebServer(server) {
  if (server.exitCode !== null || !server.pid) return;
  if (process.platform === 'win32') {
    const taskkill = join(process.env.SystemRoot || 'C:\\Windows', 'System32', 'taskkill.exe');
    run(taskkill, ['/PID', String(server.pid), '/T', '/F']);
  } else {
    server.kill('SIGTERM');
  }
}

let startupAttempted = false;
let webServer;
let exitCode = 1;
try {
  startupAttempted = true;
  const startup = run('docker', [...composeArgs, 'up', '--detach', '--wait', '--wait-timeout', '240'], root, composeEnv);
  if (startup !== 0) throw new Error('Тестовые сервисы не запустились.');
  webServer = await startWebServer();
  exitCode = run(process.execPath, [cli, 'test', ...process.argv.slice(2)], frontend, testEnv);
} catch (error) {
  console.error(error instanceof Error ? error.message : error);
} finally {
  if (webServer) stopWebServer(webServer);
  if (startupAttempted) {
    // это отдельный проект docflow-e2e: рабочая база и документы не затрагиваются.
    const cleanup = run('docker', [...composeArgs, 'down', '--volumes', '--remove-orphans'], root, composeEnv);
    if (cleanup !== 0) exitCode = 1;
  }
}

process.exitCode = exitCode;
