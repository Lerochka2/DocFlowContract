import { expect, test, type BrowserContext, type Page } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';

const apiOrigin = 'http://localhost:8080';
const testApiOrigin = 'http://127.0.0.1:8081';
const testWebOrigin = 'http://127.0.0.1:4210';

async function isolatedApi(context: BrowserContext): Promise<void> {
  await context.route(`${apiOrigin}/api/**`, async route => {
    if (route.request().method() === 'OPTIONS') {
      await route.fulfill({ status: 204, headers: {
        'access-control-allow-origin': testWebOrigin,
        'access-control-allow-methods': 'GET,POST,PUT,PATCH,DELETE,OPTIONS',
        'access-control-allow-headers': 'Authorization,Content-Type,Accept'
      } });
      return;
    }
    const response = await route.fetch({
      url: route.request().url().replace(apiOrigin, testApiOrigin),
      headers: { ...route.request().headers(), origin: 'http://localhost:4200' }
    });
    await route.fulfill({ response, headers: {
      ...response.headers(), 'access-control-allow-origin': testWebOrigin
    } });
  });
}

async function signIn(page: Page, login: string, password: string): Promise<string> {
  await page.goto('/login');
  await page.getByLabel('Логин').fill(login);
  await page.locator('#password').fill(password);
  await page.getByRole('button', { name: 'Войти' }).click();
  await expect(page).toHaveURL(/\/home$/);
  const token = await page.evaluate(() => localStorage.getItem('docflow_access_token')
    ?? sessionStorage.getItem('docflow_access_token'));
  if (!token) throw new Error('Токен входа отсутствует');
  return token;
}

test('профиль, напоминание и фильтр сохраняются после нового входа', async ({ browser, page, context }) => {
  const password = process.env.DOCFLOW_OPERATOR_PASSWORD;
  if (!password) throw new Error('Тестовый пароль не загружен');
  await isolatedApi(context);
  await signIn(page, 'operator', password);
  await page.goto('/profile');
  await page.locator('input[name="phone"]').fill('+375 29 123 45 67');
  await page.locator('input[name="position"]').fill('Специалист по документам');
  await page.getByRole('button', { name: /Сохранить изменения/ }).click();
  await expect(page.getByText('Дополнительные данные сохранены.')).toBeVisible();
  await page.locator('.photo-actions input[type="file"]').setInputFiles({
    name: 'avatar.png', mimeType: 'image/png',
    buffer: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/uV0AAAAASUVORK5CYII=', 'base64')
  });
  await expect(page.locator('.big-avatar img')).toHaveAttribute('src', /^data:image\/png;base64,/);
  await expect(page.locator('.sidebar-user .avatar img')).toHaveAttribute('src', /^data:image\/png;base64,/);
  await expect(page.locator('.current-user .avatar img')).toHaveAttribute('src', /^data:image\/png;base64,/);

  await page.locator('#profile-reminder').fill('Проверить договор после обеда');
  await page.locator('input[name="reminderDueDate"]').fill('2027-01-10');
  await page.locator('input[name="reminderAssignee"]').fill('Оператор');
  await page.getByRole('button', { name: /Добавить/, exact: false }).last().click();
  const reminder = page.locator('.reminder-item').filter({ hasText: 'Проверить договор после обеда' });
  await expect(reminder).toBeVisible();
  await reminder.getByRole('button', { name: 'Отметить выполненной' }).click();
  await expect(reminder.getByRole('button', { name: 'Вернуть задачу в работу' })).toBeVisible();

  await page.goto('/documents');
  await page.locator('input[name="query"]').fill('договор');
  await page.locator('input[name="savedViewName"]').fill('Мой поиск договоров');
  await page.getByRole('button', { name: 'Сохранить', exact: true }).click();
  await expect(page.getByRole('option', { name: 'Мой поиск договоров' })).toBeAttached();

  const second = await browser.newContext();
  await isolatedApi(second);
  const freshPage = await second.newPage();
  await signIn(freshPage, 'operator', password);
  await freshPage.goto('/profile');
  await expect(freshPage.locator('input[name="phone"]')).toHaveValue('+375 29 123 45 67');
  await expect(freshPage.locator('input[name="position"]')).toHaveValue('Специалист по документам');
  await expect(freshPage.locator('.big-avatar img')).toHaveAttribute('src', /^data:image\/png;base64,/);
  await expect(freshPage.locator('.sidebar-user .avatar img')).toHaveAttribute('src', /^data:image\/png;base64,/);
  await expect(freshPage.locator('.current-user .avatar img')).toHaveAttribute('src', /^data:image\/png;base64,/);
  const savedReminder = freshPage.locator('.reminder-item').filter({ hasText: 'Проверить договор после обеда' });
  await expect(savedReminder.getByRole('button', { name: 'Вернуть задачу в работу' })).toBeVisible();
  await expect(savedReminder.locator('input[type="date"]')).toHaveValue('2027-01-10');
  await freshPage.goto('/documents');
  await expect(freshPage.getByRole('option', { name: 'Мой поиск договоров' })).toBeAttached();
  await second.close();
});

test('поиск выдаёт страницы, обсуждение уведомляет коллегу и автора ответа', async ({ browser, page, context }) => {
  const operatorPassword = process.env.DOCFLOW_OPERATOR_PASSWORD;
  const adminPassword = process.env.DOCFLOW_ADMIN_PASSWORD;
  if (!operatorPassword || !adminPassword) throw new Error('Тестовые пароли не загружены');
  await isolatedApi(context);
  const token = await signIn(page, 'operator', operatorPassword);
  const fixture = readFileSync(resolve('e2e/fixtures/ambiguous-note.pdf'));
  const ids: number[] = [];
  for (let index = 0; index < 2; index++) {
    const upload = await page.request.post(`${testApiOrigin}/api/documents/upload`, {
      headers: { Authorization: `Bearer ${token}` },
      multipart: { file: { name: `smoke-${index}.pdf`, mimeType: 'application/pdf',
        buffer: Buffer.concat([fixture, Buffer.from(`\n% improvements-${Date.now()}-${index}\n`)]) } }
    });
    expect(upload.ok()).toBeTruthy();
    ids.push((await upload.json()).documentId);
  }

  const results = await page.request.get(`${testApiOrigin}/api/workspace/documents?page=0&size=1&query=smoke-`, {
    headers: { Authorization: `Bearer ${token}` }
  });
  expect(results.ok()).toBeTruthy();
  const first = await results.json();
  expect(first.total).toBe(2);
  expect(first.items).toHaveLength(1);
  const next = await page.request.get(`${testApiOrigin}/api/workspace/documents?page=1&size=1&query=smoke-`, {
    headers: { Authorization: `Bearer ${token}` }
  });
  expect((await next.json()).items[0].documentId).not.toBe(first.items[0].documentId);

  await page.goto(`/documents/${ids[0]}`);
  await page.getByRole('button', { name: /Обсуждение документа/ }).click();
  await expect(page.getByRole('dialog', { name: 'Обсуждение документа' })).toBeVisible();
  await page.getByLabel('Текст комментария').fill('@admin проверьте страницу 1');
  await page.getByLabel('Номер страницы PDF (необязательно)').fill('1');
  await page.getByRole('button', { name: 'Добавить комментарий' }).click();
  await expect(page.getByRole('dialog', { name: 'Обсуждение документа' })
    .getByText('@admin проверьте страницу 1')).toBeVisible();
  const comments = await page.request.get(`${testApiOrigin}/api/documents/${ids[0]}/comments`, {
    headers: { Authorization: `Bearer ${token}` }
  });
  const parentId = (await comments.json()).find((item: { comment: string }) =>
    item.comment.includes('@admin проверьте страницу 1'))?.id;
  expect(parentId).toBeTruthy();

  const adminContext = await browser.newContext();
  await isolatedApi(adminContext);
  const adminPage = await adminContext.newPage();
  const adminToken = await signIn(adminPage, 'admin', adminPassword);
  const notifications = await adminPage.request.get(`${testApiOrigin}/api/notifications?page=0&size=20`, {
    headers: { Authorization: `Bearer ${adminToken}` }
  });
  const adminNotifications = await notifications.json();
  expect(adminNotifications.content.some((item: { type: string; documentId: number }) =>
    item.type === 'DOCUMENT_COMMENT_MENTION' && item.documentId === ids[0])).toBeTruthy();
  const reply = await adminPage.request.post(`${testApiOrigin}/api/documents/${ids[0]}/comments`, {
    headers: { Authorization: `Bearer ${adminToken}` },
    data: { comment: 'Проверю этот пункт.', parentCommentId: parentId, pageNumber: 1 }
  });
  expect(reply.ok()).toBeTruthy();
  const operatorNotices = await page.request.get(`${testApiOrigin}/api/notifications?page=0&size=20`, {
    headers: { Authorization: `Bearer ${token}` }
  });
  expect((await operatorNotices.json()).content.some((item: { type: string; documentId: number }) =>
    item.type === 'DOCUMENT_COMMENT_REPLY' && item.documentId === ids[0])).toBeTruthy();
  await adminContext.close();
});
