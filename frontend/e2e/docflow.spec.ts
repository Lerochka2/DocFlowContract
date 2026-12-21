import { expect, test, type BrowserContext, type Page } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

const fixture = resolve('e2e/fixtures/ambiguous-note.pdf');
const riskPageFixture = resolve('e2e/fixtures/risk-page-contract.pdf');
const revisedRiskFixture = resolve('e2e/fixtures/risk-page-contract-v2.pdf');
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
    const response = await route.fetch({
      url: target,
      headers: { ...route.request().headers(), origin: 'http://localhost:4200' },
    });
    await route.fulfill({
      response,
      headers: { ...response.headers(), 'access-control-allow-origin': testWebOrigin },
    });
  });
}

async function signIn(page: Page, login: string, password: string): Promise<void> {
  await page.goto('/login');
  await page.getByLabel('Логин').fill(login);
  await page.locator('#password').fill(password);
  await page.getByRole('button', { name: 'Войти' }).click();
  await expect(page).toHaveURL(/\/home$/);
}

test.beforeEach(async ({ context }) => {
  await useIsolatedApi(context);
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
