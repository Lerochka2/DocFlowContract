import { expect, test, type BrowserContext, type Page } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { spawnSync } from 'node:child_process';

const fixture = resolve('e2e/fixtures/ambiguous-note.pdf');
const riskPageFixture = resolve('e2e/fixtures/risk-page-contract.pdf');
const revisedRiskFixture = resolve('e2e/fixtures/risk-page-contract-v2.pdf');
const contentSearchFixture = resolve('e2e/fixtures/content-search-two-pages.pdf');
const obligationFixture = resolve('e2e/fixtures/obligation-contract.pdf');
const scannedContractFixture = resolve('../ai-service/examples/ocr-scan-contract.pdf');
const apiOrigin = 'http://localhost:8080';
const testApiOrigin = 'http://127.0.0.1:8081';
const testWebOrigin = 'http://127.0.0.1:4210';

async function useIsolatedApi(context: BrowserContext): Promise<void> {
  await context.route(`${apiOrigin}/api/**`, async route => {
    if (route.request().method() === 'OPTIONS') {
      await route.fulfill({
        status: 204,
        headers: {
          'access-control-allow-origin': testWebOrigin,
          'access-control-allow-methods': 'GET,POST,PUT,PATCH,DELETE,OPTIONS',
          'access-control-allow-headers': 'Authorization,Content-Type,Accept',
          'access-control-allow-credentials': 'true',
        },
      });
      return;
    }
    const target = route.request().url().replace(apiOrigin, testApiOrigin);
    try {
      const response = await route.fetch({
        url: target,
        headers: { ...route.request().headers(), origin: 'http://localhost:4200' },
      });
      await route.fulfill({
        response,
        headers: { ...response.headers(), 'access-control-allow-origin': testWebOrigin },
      });
    } catch {
      await route.abort('failed');
    }
  });
}

async function signIn(page: Page, login: string, password: string): Promise<void> {
  await page.goto('/login');
  await page.getByLabel('Логин').fill(login);
  await page.locator('#password').fill(password);
  await page.getByRole('button', { name: 'Войти' }).click();
  await expect(page).toHaveURL(/\/home$/);
}

function controlTestAi(action: 'stop' | 'start'): void {
  const command = action === 'start'
    ? ['up', '--detach', '--wait', '--wait-timeout', '120', 'ai']
    : ['stop', 'ai'];
  const result = spawnSync('docker', ['compose', '-f', '../docker/compose.e2e.yaml',
    '--env-file', '../.env.docker', ...command], { cwd: resolve('.'), encoding: 'utf8' });
  if (result.status !== 0) throw new Error(`Не удалось ${action} тестовый AI: ${result.stderr}`);
}

function restartTestBackend(): void {
  const result = spawnSync('docker', ['compose', '-f', '../docker/compose.e2e.yaml',
    '--env-file', '../.env.docker', 'restart', 'backend'], { cwd: resolve('.'), encoding: 'utf8' });
  if (result.status !== 0) throw new Error(`Не удалось перезапустить тестовый сервер: ${result.stderr}`);
}

test.beforeEach(async ({ context }) => {
  await useIsolatedApi(context);
});

test('поиск находит фразу на второй странице PDF и не раскрывает документ другой роли', async ({ browser, page }) => {
  test.setTimeout(120_000);
  const operatorPassword = process.env.DOCFLOW_OPERATOR_PASSWORD;
  const lawyerPassword = process.env.DOCFLOW_LAWYER_PASSWORD;
  if (!operatorPassword || !lawyerPassword) throw new Error('Тестовые пароли не загружены');

  await signIn(page, 'operator', operatorPassword);
  await page.goto('/documents');
  const analyzed = page.waitForResponse(response =>
    /\/api\/documents\/\d+\/analyze$/.test(response.url()) && response.request().method() === 'POST');
  const uploaded = page.waitForResponse(response =>
    response.url().endsWith('/api/documents/upload') && response.request().method() === 'POST');
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Загрузить документ' }).click();
  await (await chooser).setFiles({ name: 'content-search-two-pages.pdf', mimeType: 'application/pdf',
    buffer: Buffer.concat([readFileSync(contentSearchFixture), Buffer.from(`\n% search-${Date.now()}\n`)]) });
  const { documentId } = await (await uploaded).json();
  expect((await analyzed).ok()).toBeTruthy();

  const search = page.getByRole('textbox', { name: 'Поиск документов' });
  await search.fill('Промежуточное исполнение');
  const match = page.locator('.search-result').filter({ hasText: 'content-search-two-pages.pdf' });
  await expect(match).toContainText('Страница 2 в PDF');
  await expect(match).toContainText('Промежуточное исполнение');
  await page.setViewportSize({ width: 375, height: 800 });
  const fits = await page.locator('.search-dropdown').evaluate(element =>
    element.scrollWidth <= element.clientWidth + 1);
  expect(fits).toBe(true);
  await match.click();
  await expect(page).toHaveURL(new RegExp(`/documents/${documentId}\\?page=2$`));
  await expect(page.locator('iframe.pdf-preview')).toHaveAttribute('src', /#page=2$/);

  const lawyerContext = await browser.newContext();
  try {
    await useIsolatedApi(lawyerContext);
    const lawyerPage = await lawyerContext.newPage();
    await signIn(lawyerPage, 'lawyer', lawyerPassword);
    await lawyerPage.getByRole('textbox', { name: 'Поиск документов' })
      .fill('Промежуточное исполнение');
    await expect(lawyerPage.locator('.search-dropdown')).toContainText('Ничего не найдено');
  } finally {
    await lawyerContext.close();
  }
});

test('специалист подтверждает срок из PDF и отмечает задачу исполненной', async ({ page }) => {
  test.setTimeout(120_000);
  const operatorPassword = process.env.DOCFLOW_OPERATOR_PASSWORD;
  if (!operatorPassword) throw new Error('Тестовый пароль не загружен');
  await signIn(page, 'operator', operatorPassword);
  await page.goto('/documents');
  const analyzed = page.waitForResponse(response =>
    /\/api\/documents\/\d+\/analyze$/.test(response.url()) && response.request().method() === 'POST');
  const uploaded = page.waitForResponse(response =>
    response.url().endsWith('/api/documents/upload') && response.request().method() === 'POST');
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Загрузить документ' }).click();
  await (await chooser).setFiles({ name: 'obligation-contract.pdf', mimeType: 'application/pdf',
    buffer: Buffer.concat([readFileSync(obligationFixture), Buffer.from(`\n% obligations-${Date.now()}\n`)]) });
  const { documentId } = await (await uploaded).json();
  expect((await analyzed).ok()).toBeTruthy();
  await page.goto(`/documents/${documentId}`);
  await page.getByRole('combobox', { name: 'Подтверждённый тип документа' }).selectOption('CONTRACT');
  page.once('dialog', dialog => dialog.accept());
  const reviewed = page.waitForResponse(response =>
    response.url().endsWith(`/api/documents/${documentId}/review`) && response.request().method() === 'POST');
  await page.getByRole('button', { name: 'Подтвердить тип документа' }).click();
  expect((await reviewed).ok()).toBeTruthy();
  const card = page.locator('app-contract-obligations');
  await expect(card).toBeVisible();
  const payment = card.locator('.obligation-item').filter({ hasText: '15.03.2027' });
  await expect(payment).toContainText('стр. 1');
  await payment.getByRole('button', { name: 'Подтвердить' }).click();
  await expect(payment).toContainText('Задача');
  await payment.getByRole('button', { name: 'Отметить исполненным' }).click();
  await expect(payment).toContainText('Исполнено');
});

test('пакет PDF обрабатывается, а классификация объясняется фрагментами текста', async ({ page }) => {
  const operatorPassword = process.env.DOCFLOW_OPERATOR_PASSWORD;
  if (!operatorPassword) throw new Error('Тестовый пароль оператора не загружен из .env.docker');

  await signIn(page, 'operator', operatorPassword);
  await page.goto('/documents');
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Загрузить документ' }).click();
  await (await chooser).setFiles([
    { name: 'batch-ambiguous-note.pdf', mimeType: 'application/pdf',
      buffer: Buffer.concat([readFileSync(fixture), Buffer.from('\n% batch-ambiguous\n')]) },
    { name: 'batch-risk-page-contract.pdf', mimeType: 'application/pdf',
      buffer: Buffer.concat([readFileSync(riskPageFixture), Buffer.from('\n% batch-risk\n')]) },
  ]);

  const batch = page.getByRole('region', { name: 'Результаты пакетной загрузки' });
  await expect(batch).toBeVisible();
  const batchNumber = await batch.locator('h2').textContent();
  await page.reload();
  await expect(batch).toBeVisible();
  await expect(batch.locator('h2')).toHaveText(batchNumber ?? '');
  await expect(batch.getByText('2 / 2')).toBeVisible({ timeout: 90_000 });
  const rows = batch.locator('.batch-row');
  await expect(rows).toHaveCount(2);
  await expect(rows.nth(0)).toContainText('batch-ambiguous-note.pdf');
  await expect(rows.nth(1)).toContainText('batch-risk-page-contract.pdf');
  await expect(rows.nth(0)).toContainText('Анализ завершён');
  await expect(rows.nth(1)).toContainText('Анализ завершён');

  for (const width of [375, 768, 1280]) {
    await page.setViewportSize({ width, height: 900 });
    await expect(batch).toBeVisible();
    const fits = await batch.evaluate(element => element.scrollWidth <= element.clientWidth + 1);
    expect(fits, `Пакет не должен выходить за карточку при ширине ${width}px`).toBe(true);
  }

  await rows.nth(0).getByRole('button', { name: 'Открыть' }).click();
  const explanation = page.getByRole('region', { name: 'Объяснение решения классификатора' });
  await expect(explanation.getByText('Что повлияло на прогноз')).toBeVisible();
  await explanation.locator('.evidence-row summary').first().click();
  await expect(explanation.locator('mark').first()).toBeVisible();
  await expect(explanation.locator('.probability-row')).toHaveCount(4);
});

test('пакет сохраняет результат каждого файла при повреждённом PDF и повторной отправке', async ({ page }) => {
  test.setTimeout(180_000);
  const operatorPassword = process.env.DOCFLOW_OPERATOR_PASSWORD;
  if (!operatorPassword) throw new Error('Тестовый пароль оператора не загружен из .env.docker');

  await signIn(page, 'operator', operatorPassword);
  await page.goto('/documents');
  const validPdfs = Array.from({ length: 8 }, (_, index) => ({
    name: `batch-valid-${index + 1}.pdf`,
    mimeType: 'application/pdf',
    buffer: Buffer.concat([readFileSync(fixture), Buffer.from(`\n% batch-invalid-duplicate-${index}\n`)]),
  }));
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Загрузить документ' }).click();
  await (await chooser).setFiles([
    ...validPdfs,
    { name: 'batch-corrupted.pdf', mimeType: 'application/pdf', buffer: Buffer.from('not a PDF') },
    { name: 'batch-valid-repeat.pdf', mimeType: 'application/pdf', buffer: validPdfs[0]!.buffer },
  ]);

  const batch = page.getByRole('region', { name: 'Результаты пакетной загрузки' });
  await expect(batch).toBeVisible();
  await expect(batch.getByText('10 / 10')).toBeVisible({ timeout: 150_000 });
  const rows = batch.locator('.batch-row');
  await expect(rows).toHaveCount(10);
  for (let index = 0; index < 8; index++) {
    await expect(rows.nth(index)).toContainText('Анализ завершён');
  }
  await expect(rows.nth(8)).toContainText('Файл не прошёл проверку PDF');
  await expect(rows.nth(9)).toContainText('Документ уже существует');
  await expect(rows.nth(8).getByRole('button', { name: 'Открыть' })).toHaveCount(0);

  await page.reload();
  await expect(batch.getByText('10 / 10')).toBeVisible();
  await expect(rows.nth(8)).toContainText('Файл не прошёл проверку PDF');
  await expect(rows.nth(9)).toContainText('Документ уже существует');
});

test('пакет ждёт AI при сбое и завершает обработку после восстановления', async ({ page }) => {
  test.skip(process.env.DOCFLOW_E2E_SCALE === '1', 'При масштабировании проверяется переход на резервный AI.');
  test.setTimeout(150_000);
  const operatorPassword = process.env.DOCFLOW_OPERATOR_PASSWORD;
  if (!operatorPassword) throw new Error('Тестовый пароль оператора не загружен из .env.docker');
  await signIn(page, 'operator', operatorPassword);
  await page.goto('/documents');

  controlTestAi('stop');
  try {
    const chooser = page.waitForEvent('filechooser');
    await page.getByRole('button', { name: 'Загрузить документ' }).click();
    await (await chooser).setFiles([
      { name: 'retry-ambiguous.pdf', mimeType: 'application/pdf',
        buffer: Buffer.concat([readFileSync(fixture), Buffer.from('\n% retry-ambiguous\n')]) },
      { name: 'retry-risk.pdf', mimeType: 'application/pdf',
        buffer: Buffer.concat([readFileSync(riskPageFixture), Buffer.from('\n% retry-risk\n')]) },
    ]);
    const batch = page.getByRole('region', { name: 'Результаты пакетной загрузки' });
    await expect(batch).toBeVisible();
    await expect(batch.getByText('retry-ambiguous.pdf')).toBeVisible();
    const batchNumber = await batch.locator('h2').textContent();
    await expect(batch.getByText('AI временно недоступен; повторим анализ').first()).toBeVisible({ timeout: 35_000 });
    await page.reload();
    await expect(batch).toBeVisible();
    restartTestBackend();
    await expect(batch.locator('h2')).toHaveText(batchNumber ?? '');
  } finally {
    controlTestAi('start');
  }

  const batch = page.getByRole('region', { name: 'Результаты пакетной загрузки' });
  await expect(batch.getByText('2 / 2')).toBeVisible({ timeout: 90_000 });
  await expect(batch.getByText('Анализ завершён')).toHaveCount(2);
});

test('резервный AI обрабатывает пакет при отказе основного', async ({ page }) => {
  test.skip(process.env.DOCFLOW_E2E_SCALE !== '1', 'Требуется тестовый запуск с AI-репликой.');
  test.setTimeout(150_000);
  const operatorPassword = process.env.DOCFLOW_OPERATOR_PASSWORD;
  if (!operatorPassword) throw new Error('Тестовый пароль оператора не загружен из .env.docker');
  await signIn(page, 'operator', operatorPassword);
  await page.goto('/documents');

  controlTestAi('stop');
  try {
    const chooser = page.waitForEvent('filechooser');
    await page.getByRole('button', { name: 'Загрузить документ' }).click();
    await (await chooser).setFiles([
      { name: 'replica-ambiguous.pdf', mimeType: 'application/pdf',
        buffer: Buffer.concat([readFileSync(fixture), Buffer.from('\n% replica-ambiguous\n')]) },
      { name: 'replica-risk.pdf', mimeType: 'application/pdf',
        buffer: Buffer.concat([readFileSync(riskPageFixture), Buffer.from('\n% replica-risk\n')]) },
    ]);
    const batch = page.getByRole('region', { name: 'Результаты пакетной загрузки' });
    await expect(batch.getByText('2 / 2')).toBeVisible({ timeout: 90_000 });
    await expect(batch.getByText('Анализ завершён')).toHaveCount(2);
  } finally {
    controlTestAi('start');
  }
});

test('шаблон PDF-отчёта доступен после входа из нового браузера', async ({ browser, page }) => {
  const operatorPassword = process.env.DOCFLOW_OPERATOR_PASSWORD;
  const managerPassword = process.env.DOCFLOW_MANAGER_PASSWORD;
  if (!operatorPassword || !managerPassword) throw new Error('Тестовые пароли не загружены из .env.docker');

  await signIn(page, 'operator', operatorPassword);
  await page.goto('/dashboard');
  const builder = page.getByRole('region', { name: 'Конструктор PDF-отчёта' });
  await expect(builder).toBeVisible();
  await page.getByRole('button', { name: 'Год' }).click();
  await builder.getByPlaceholder('Название шаблона').fill('Отчёт для проверки сохранения');
  const saved = page.waitForResponse(response =>
    response.url().endsWith('/api/workspace/report-templates') &&
    response.request().method() === 'POST',
  );
  await builder.getByRole('button', { name: 'Сохранить' }).click();
  expect((await saved).ok()).toBeTruthy();

  const freshContext = await browser.newContext();
  try {
    await useIsolatedApi(freshContext);
    const freshPage = await freshContext.newPage();
    await signIn(freshPage, 'operator', operatorPassword);
    await freshPage.goto('/dashboard');
    const freshBuilder = freshPage.getByRole('region', { name: 'Конструктор PDF-отчёта' });
    await expect(freshBuilder.getByRole('option', { name: 'Отчёт для проверки сохранения' })).toBeAttached();
    await freshBuilder.locator('select').selectOption('saved:Отчёт для проверки сохранения');
    await expect(freshPage.getByRole('button', { name: 'Год' })).toHaveClass(/active/);

    const exportButton = freshPage.getByRole('button', { name: 'Скачать PDF-отчёт' });
    await expect(exportButton).toBeEnabled();
    const downloadStarted = freshPage.waitForEvent('download');
    await exportButton.click();
    const download = await downloadStarted;
    expect(download.suggestedFilename()).toMatch(/\.pdf$/i);
    const filePath = await download.path();
    if (!filePath) throw new Error('Не удалось прочитать сформированный PDF-отчёт');
    const pdf = readFileSync(filePath);
    expect(pdf.subarray(0, 5).toString()).toBe('%PDF-');
    expect(pdf.length).toBeGreaterThan(5_000);
  } finally {
    await freshContext.close();
  }

  const managerContext = await browser.newContext();
  try {
    await useIsolatedApi(managerContext);
    const managerPage = await managerContext.newPage();
    await signIn(managerPage, 'manager', managerPassword);
    const loaded = managerPage.waitForResponse(response =>
      response.url().endsWith('/api/workspace/report-templates') &&
      response.request().method() === 'GET',
    );
    await managerPage.goto('/dashboard');
    expect((await loaded).ok()).toBeTruthy();
    const managerBuilder = managerPage.getByRole('region', { name: 'Конструктор PDF-отчёта' });
    await expect(managerBuilder.getByRole('option', { name: 'Отчёт для проверки сохранения' })).toHaveCount(0);
  } finally {
    await managerContext.close();
  }
});

test('гость не может открыть документы без входа', async ({ page }) => {
  await page.goto('/documents');
  await expect(page).toHaveURL(/\/login(?:\?.*)?$/);
  await expect(page.getByLabel('Логин')).toBeVisible();
});

test('ошибочный пароль не создаёт сеанс', async ({ page }) => {
  await page.goto('/login');
  await page.getByLabel('Логин').fill('operator');
  await page.locator('#password').fill('wrong-e2e-password');
  await page.getByRole('button', { name: 'Войти' }).click();
  await expect(page.getByRole('alert')).toBeVisible();
  await expect(page).toHaveURL(/\/login$/);
});

test('оператор загружает PDF, проверяет AI, менеджер согласует документ', async ({ browser, page }) => {
  const operatorPassword = process.env.DOCFLOW_OPERATOR_PASSWORD;
  const managerPassword = process.env.DOCFLOW_MANAGER_PASSWORD;
  if (!operatorPassword || !managerPassword) {
    throw new Error('Тестовые пароли не загружены из .env.docker');
  }

  await signIn(page, 'operator', operatorPassword);
  await page.goto('/documents');

  const uploaded = page.waitForResponse(response =>
    response.url().endsWith('/api/documents/upload') && response.request().method() === 'POST',
  );
  const analyzed = page.waitForResponse(response =>
    /\/api\/documents\/\d+\/analyze$/.test(response.url()) && response.request().method() === 'POST',
  );
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Загрузить документ' }).click();
  await (await chooser).setFiles({
    name: 'ambiguous-note.pdf',
    mimeType: 'application/pdf',
    buffer: readFileSync(fixture),
  });

  const uploadResponse = await uploaded;
  expect(uploadResponse.ok()).toBeTruthy();
  const { documentId, duplicateDetected } = await uploadResponse.json();
  expect(duplicateDetected).toBe(false);
  expect(documentId).toEqual(expect.any(Number));
  expect((await analyzed).ok()).toBeTruthy();

  await page.goto('/review');
  await expect(page.getByRole('heading', { name: 'Ручная проверка' })).toBeVisible();
  const reviewCard = page.locator('.review-card').filter({ hasText: `Документ #${documentId}` });
  await expect(reviewCard).toBeVisible();
  await reviewCard.getByRole('button', { name: /Открыть на проверку/ }).click();
  await expect(page).toHaveURL(new RegExp(`/documents/${documentId}$`));

  await page.getByRole('combobox', { name: 'Подтверждённый тип документа' }).selectOption('CONTRACT');
  page.once('dialog', dialog => dialog.accept());
  const reviewed = page.waitForResponse(response =>
    response.url().endsWith(`/api/documents/${documentId}/review`) && response.request().method() === 'POST',
  );
  await page.getByRole('button', { name: 'Подтвердить тип документа' }).click();
  expect((await reviewed).ok()).toBeTruthy();
  await expect(page.getByText('Договор проверен и маршрутизирован.', { exact: false })).toBeVisible();

  const managerContext = await browser.newContext();
  try {
    await useIsolatedApi(managerContext);
    const managerPage = await managerContext.newPage();
    await signIn(managerPage, 'manager', managerPassword);
    await managerPage.goto('/dashboard');
    const queue = managerPage.getByRole('region', { name: 'Документы, требующие действия' });
    const queuedDocument = queue.locator('.work-item').filter({ hasText: 'ambiguous-note.pdf' });
    await expect(queuedDocument).toBeVisible();
    await queuedDocument.getByRole('button').click();
    await expect(managerPage).toHaveURL(new RegExp(`/documents/${documentId}$`));
    await expect(managerPage.getByRole('button', { name: 'Взять в работу' })).toBeVisible();
    const claimed = managerPage.waitForResponse(response =>
      /\/api\/approval\/steps\/\d+\/claim$/.test(response.url()) && response.request().method() === 'POST',
    );
    await managerPage.getByRole('button', { name: 'Взять в работу' }).click();
    expect((await claimed).ok()).toBeTruthy();

    const approved = managerPage.waitForResponse(response =>
      response.url().endsWith(`/api/documents/${documentId}/decision`) && response.request().method() === 'POST',
    );
    managerPage.once('dialog', dialog => dialog.accept());
    await managerPage.getByRole('button', { name: 'Согласовать', exact: true }).click();
    expect((await approved).ok()).toBeTruthy();
    await expect(managerPage.getByText('Документ согласован.', { exact: false })).toBeVisible();
  } finally {
    await managerContext.close();
  }
});

test('оператор предлагает правку PDF, администратор принимает её и скачивает реестр', async ({ browser, page }) => {
  const operatorPassword = process.env.DOCFLOW_OPERATOR_PASSWORD;
  const adminPassword = process.env.DOCFLOW_ADMIN_PASSWORD;
  if (!operatorPassword || !adminPassword) throw new Error('Тестовые пароли не загружены');
  await signIn(page, 'operator', operatorPassword);
  await page.goto('/documents');
  const uploaded = page.waitForResponse(response =>
    response.url().endsWith('/api/documents/upload') && response.request().method() === 'POST');
  const analyzed = page.waitForResponse(response =>
    /\/api\/documents\/\d+\/analyze$/.test(response.url()) && response.request().method() === 'POST');
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Загрузить документ' }).click();
  await (await chooser).setFiles({
    name: 'change-proposal-contract.pdf', mimeType: 'application/pdf',
    buffer: Buffer.concat([readFileSync(contentSearchFixture), Buffer.from(`\n% change-${Date.now()}\n`)])
  });
  const { documentId } = await (await uploaded).json();
  expect((await analyzed).ok()).toBeTruthy();
  await page.goto(`/documents/${documentId}`);
  const changes = page.locator('app-document-change-proposals');
  await expect(changes.getByRole('button', { name: 'Предложить правку' })).toBeEnabled();
  await changes.getByLabel('Страница PDF').fill('2');
  await changes.getByLabel('Как написано сейчас').fill('Промежуточное исполнение');
  await changes.getByLabel('Предлагаемая формулировка').fill('Промежуточное исполнение по согласованному графику');
  await changes.getByLabel('Почему нужна правка').fill('Уточнение порядка исполнения');
  const created = page.waitForResponse(response =>
    response.url().endsWith(`/api/documents/${documentId}/change-proposals`)
      && response.request().method() === 'POST');
  await changes.getByRole('button', { name: 'Предложить правку' }).click();
  expect((await created).status()).toBe(201);
  await expect(changes.getByText('На рассмотрении')).toBeVisible();
  await changes.getByRole('button', { name: /Версия 1, страница 2/ }).click();
  await expect(page.locator('iframe.pdf-preview')).toHaveAttribute('src', /#page=2$/);
  await page.setViewportSize({ width: 375, height: 800 });
  expect(await changes.evaluate(element => element.scrollWidth <= element.clientWidth + 1)).toBe(true);

  const adminContext = await browser.newContext();
  try {
    await useIsolatedApi(adminContext);
    const adminPage = await adminContext.newPage();
    await signIn(adminPage, 'admin', adminPassword);
    await adminPage.goto(`/documents/${documentId}`);
    const adminChanges = adminPage.locator('app-document-change-proposals');
    await expect(adminChanges.getByText('На рассмотрении')).toBeVisible();
    await adminChanges.getByLabel('Комментарий к решению').fill('Согласовано');
    const decided = adminPage.waitForResponse(response =>
      /\/api\/documents\/\d+\/change-proposals\/\d+\/decision$/.test(response.url())
        && response.request().method() === 'POST');
    await adminChanges.getByRole('button', { name: 'Принять', exact: true }).click();
    expect((await decided).ok()).toBeTruthy();
    await expect(adminChanges.getByText('Принята', { exact: true })).toBeVisible();
    const download = adminPage.waitForEvent('download');
    await adminChanges.getByRole('button', { name: 'Скачать реестр PDF' }).click();
    expect((await download).suggestedFilename()).toMatch(/\.pdf$/);
  } finally {
    await adminContext.close();
  }
});

test('оператор сравнивает PDF-версии, а старый риск не попадает в новую', async ({ browser, page }) => {
  const operatorPassword = process.env.DOCFLOW_OPERATOR_PASSWORD;
  if (!operatorPassword) throw new Error('Тестовый пароль оператора не загружен из .env.docker');

  await signIn(page, 'operator', operatorPassword);
  await page.goto('/documents');

  const uploaded = page.waitForResponse(response =>
    response.url().endsWith('/api/documents/upload') && response.request().method() === 'POST',
  );
  const analyzed = page.waitForResponse(response =>
    /\/api\/documents\/\d+\/analyze$/.test(response.url()) && response.request().method() === 'POST',
  );
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Загрузить документ' }).click();
  await (await chooser).setFiles({
    name: 'risk-page-contract.pdf',
    mimeType: 'application/pdf',
    buffer: readFileSync(riskPageFixture),
  });

  const uploadResponse = await uploaded;
  expect(uploadResponse.ok()).toBeTruthy();
  const { documentId } = await uploadResponse.json();
  expect((await analyzed).ok()).toBeTruthy();

  await page.goto('/review');
  const reviewCard = page.locator('.review-card').filter({ hasText: `Документ #${documentId}` });
  await expect(reviewCard).toBeVisible();
  await reviewCard.getByRole('button', { name: /Открыть на проверку/ }).click();
  await page.getByRole('combobox', { name: 'Подтверждённый тип документа' }).selectOption('CONTRACT');
  page.once('dialog', dialog => dialog.accept());
  const reviewed = page.waitForResponse(response =>
    response.url().endsWith(`/api/documents/${documentId}/review`) && response.request().method() === 'POST',
  );
  await page.getByRole('button', { name: 'Подтвердить тип документа' }).click();
  expect((await reviewed).ok()).toBeTruthy();

  const riskCard = page.locator('app-contract-risk-analysis');
  await expect(riskCard.getByText('Для текущей версии анализ не выполнен')).toBeVisible();
  const riskAnalyzed = page.waitForResponse(response =>
    response.url().endsWith(`/api/documents/${documentId}/risk-analysis`) && response.request().method() === 'POST',
  );
  await riskCard.getByRole('button', { name: 'Провести анализ' }).click();
  expect((await riskAnalyzed).ok()).toBeTruthy();

  await riskCard.getByRole('button', { name: /Открыть страницу 3/ }).click();
  await expect(page.locator('iframe.pdf-preview')).toHaveAttribute('src', /#page=3$/);

  const managerPassword = process.env.DOCFLOW_MANAGER_PASSWORD;
  if (!managerPassword) throw new Error('Тестовый пароль менеджера не загружен из .env.docker');
  const managerContext = await browser.newContext();
  try {
    await useIsolatedApi(managerContext);
    const managerPage = await managerContext.newPage();
    await signIn(managerPage, 'manager', managerPassword);
    await managerPage.goto(`/documents/${documentId}`);
    await managerPage.getByRole('button', { name: 'Взять в работу' }).click();
    await managerPage.locator('.decision-comment-field textarea').fill('Проверьте новую редакцию договора.');
    managerPage.once('dialog', dialog => dialog.accept());
    const returned = managerPage.waitForResponse(response =>
      response.url().endsWith(`/api/documents/${documentId}/decision`) && response.request().method() === 'POST',
    );
    await managerPage.getByRole('button', { name: 'Вернуть на доработку' }).click();
    expect((await returned).ok()).toBeTruthy();
  } finally {
    await managerContext.close();
  }

  await page.reload();
  await page.evaluate(() => { window.confirm = () => true; });
  const revisedPdf = readFileSync(revisedRiskFixture);
  await page.locator('input.version-file-native').setInputFiles({
    name: 'risk-page-contract-v2.pdf',
    mimeType: 'application/pdf',
    buffer: revisedPdf,
  });
  const versionUploaded = page.waitForResponse(response =>
    response.url().endsWith(`/api/documents/${documentId}/versions`) && response.request().method() === 'POST',
  );
  await page.getByRole('button', { name: 'Загрузить новую версию' }).click();
  expect((await versionUploaded).ok()).toBeTruthy();
  await expect(page.getByText('Для новой редакции нет сохранённого AI-результата')).toBeVisible();
  await expect(riskCard.getByText('Для текущей версии анализ не выполнен')).toBeVisible();
  await expect(riskCard.getByRole('button', { name: /Открыть страницу 3/ })).toHaveCount(0);

  const comparison = page.locator('app-document-version-comparison');
  await expect(comparison.getByRole('button', { name: 'Сравнить версии' })).toBeVisible();
  const compared = page.waitForResponse(response =>
    response.url().includes(`/api/documents/${documentId}/versions/compare`) && response.request().method() === 'GET',
  );
  await comparison.getByRole('button', { name: 'Сравнить версии' }).click();
  const comparisonResponse = await compared;
  expect(comparisonResponse.ok()).toBeTruthy();
  const result = await comparisonResponse.json();
  expect(result.changes.some((change: { newPage: number }) => change.newPage === 3)).toBe(true);
  expect(result.metadataChanges.some((change: { field: string }) => change.field === 'amount')).toBe(true);
  expect(result.oldRisk).not.toBeNull();
  expect(result.newRisk).toBeNull();
  const pageLink = comparison.getByRole('button', { name: /Версия 2, стр\. 3/ }).first();
  await expect(pageLink).toBeVisible();
  const popupOpened = page.waitForEvent('popup');
  await pageLink.click();
  const pdfWindow = await popupOpened;
  await expect(pdfWindow).toHaveURL(/#page=3$/);
  await pdfWindow.close();

  const amountSuggestion = comparison.locator('.metadata-change').filter({ hasText: 'Сумма' });
  await amountSuggestion.getByRole('button', { name: 'Перенести в форму' }).click();
  await expect(page.locator('.main-info input[name="amount"]')).toHaveValue('150000');
  await page.locator('.main-info input[name="documentNumber"]').fill('Проверенная редакция');

  const correction = page.locator('.correction-check');
  const previewResponse = page.waitForResponse(response =>
    response.url().endsWith(`/api/documents/${documentId}/versions/current-preview`)
      && response.request().method() === 'GET',
  );
  await correction.getByRole('button', { name: 'Проверить новую редакцию' }).click();
  const checked = await previewResponse;
  expect(checked.ok()).toBeTruthy();
  const currentPreview = await checked.json();
  expect(currentPreview.requiresOcr).toBe(false);
  expect(currentPreview.fileId).toEqual(expect.any(Number));
  await expect(correction.getByText('Результат для текущего PDF')).toBeVisible();
  await correction.getByRole('checkbox', { name: /Сумма:/ }).check();
  await correction.getByRole('button', { name: 'Перенести выбранные в форму' }).click();
  await expect(page.locator('.main-info input[name="documentNumber"]')).toHaveValue('Проверенная редакция');
  await expect(page.locator('.main-info input[name="amount"]')).toHaveValue('150000');
  await expect(correction.getByText('Подсказки перенесены в форму выше', { exact: false })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Сначала проверьте новую редакцию' })).toBeDisabled();

  const savedMetadata = page.waitForResponse(response =>
    response.url().endsWith(`/api/documents/${documentId}/metadata`) && response.request().method() === 'PUT',
  );
  await page.locator('.main-info').getByRole('button', { name: 'Сохранить' }).click();
  expect((await savedMetadata).ok()).toBeTruthy();
  await expect(correction.getByText('Результат для текущего PDF')).toBeVisible();
  await correction.getByRole('combobox', { name: 'Подтвердите тип новой редакции' }).selectOption({ label: 'Приложение' });
  await expect(correction.getByRole('alert')).toContainText('привязать к основному договору');
  await expect(page.getByRole('button', { name: 'Сначала проверьте новую редакцию' })).toBeDisabled();
  await correction.getByRole('combobox', { name: 'Подтвердите тип новой редакции' }).selectOption({ label: 'Договор' });
  await correction.getByRole('checkbox', { name: /тип и реквизиты сверены/ }).check();

  const resubmitted = page.waitForResponse(response =>
    response.url().endsWith(`/api/documents/${documentId}/resubmit-for-review`)
      && response.request().method() === 'POST',
  );
  await page.getByRole('button', { name: 'Повторно направить на проверку' }).click();
  expect((await resubmitted).ok()).toBeTruthy();
  await expect(page.getByText('Документ повторно направлен специалисту на проверку.')).toBeVisible();
  await expect(page.locator('.ai-panel .ai-summary-grid')).toBeVisible();
});

test('исправленный скан распознаётся OCR перед повторной отправкой', async ({ browser, page }) => {
  const operatorPassword = process.env.DOCFLOW_OPERATOR_PASSWORD;
  const managerPassword = process.env.DOCFLOW_MANAGER_PASSWORD;
  if (!operatorPassword || !managerPassword) throw new Error('Тестовые пароли не загружены');

  await signIn(page, 'operator', operatorPassword);
  await page.goto('/documents');
  const uploaded = page.waitForResponse(response =>
    response.url().endsWith('/api/documents/upload') && response.request().method() === 'POST');
  const analyzed = page.waitForResponse(response =>
    /\/api\/documents\/\d+\/analyze$/.test(response.url()) && response.request().method() === 'POST');
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Загрузить документ' }).click();
  const uniqueInitialPdf = Buffer.concat([
    readFileSync(fixture), Buffer.from('\n% e2e scan correction setup\n')
  ]);
  await (await chooser).setFiles({
    name: 'initial-scan-case.pdf', mimeType: 'application/pdf', buffer: uniqueInitialPdf
  });
  const { documentId, duplicateDetected } = await (await uploaded).json();
  expect(duplicateDetected).toBe(false);
  expect((await analyzed).ok()).toBeTruthy();

  await page.goto(`/documents/${documentId}`);
  await page.getByRole('combobox', { name: 'Подтверждённый тип документа' }).selectOption('CONTRACT');
  page.once('dialog', dialog => dialog.accept());
  const reviewed = page.waitForResponse(response =>
    response.url().endsWith(`/api/documents/${documentId}/review`) && response.request().method() === 'POST');
  await page.getByRole('button', { name: 'Подтвердить тип документа' }).click();
  expect((await reviewed).ok()).toBeTruthy();

  const managerContext = await browser.newContext();
  try {
    await useIsolatedApi(managerContext);
    const managerPage = await managerContext.newPage();
    await signIn(managerPage, 'manager', managerPassword);
    await managerPage.goto(`/documents/${documentId}`);
    await managerPage.getByRole('button', { name: 'Взять в работу' }).click();
    await managerPage.locator('.decision-comment-field textarea').fill('Нужна новая редакция PDF.');
    managerPage.once('dialog', dialog => dialog.accept());
    const returned = managerPage.waitForResponse(response =>
      response.url().endsWith(`/api/documents/${documentId}/decision`) && response.request().method() === 'POST');
    await managerPage.getByRole('button', { name: 'Вернуть на доработку' }).click();
    expect((await returned).ok()).toBeTruthy();
  } finally {
    await managerContext.close();
  }

  await page.reload();
  await page.evaluate(() => { window.confirm = () => true; });
  await page.locator('input.version-file-native').setInputFiles({
    name: 'scanned-contract.pdf', mimeType: 'application/pdf', buffer: readFileSync(scannedContractFixture)
  });
  const versionUploaded = page.waitForResponse(response =>
    response.url().endsWith(`/api/documents/${documentId}/versions`) && response.request().method() === 'POST');
  await page.getByRole('button', { name: 'Загрузить новую версию' }).click();
  expect((await versionUploaded).ok()).toBeTruthy();
  await expect(page.getByText('Для новой редакции нет сохранённого AI-результата')).toBeVisible();

  const correction = page.locator('.correction-check');
  await expect(correction.getByRole('button', { name: 'Проверить новую редакцию' })).toBeVisible();
  const previewResponse = page.waitForResponse(response =>
    response.url().endsWith(`/api/documents/${documentId}/versions/current-preview`)
      && response.request().method() === 'GET');
  await correction.getByRole('button', { name: 'Проверить новую редакцию' }).click();
  const preview = await previewResponse;
  expect(preview.ok()).toBeTruthy();
  const data = await preview.json();
  expect(data.ocrUsed).toBe(true);
  expect(data.requiresOcr).toBe(false);
  expect(data.predictedType).toBe('CONTRACT');
  await expect(correction.getByText('OCR выполнен', { exact: false })).toBeVisible();
  await correction.getByRole('checkbox', { name: /тип и реквизиты сверены/ }).check();
  const resubmitted = page.waitForResponse(response =>
    response.url().endsWith(`/api/documents/${documentId}/resubmit-for-review`)
      && response.request().method() === 'POST');
  await page.getByRole('button', { name: 'Повторно направить на проверку' }).click();
  expect((await resubmitted).ok()).toBeTruthy();
  await expect(page.locator('.ai-panel .ai-summary-grid')).toBeVisible();
});
