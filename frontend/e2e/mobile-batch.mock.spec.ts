import { expect, test } from '@playwright/test';

const operator = {
  userId: 1,
  login: 'operator',
  fullName: 'Оператор',
  email: null,
  role: 'DOCUMENT_OPERATOR'
};

test('пакет остаётся читаемым и управляемым на узком экране', async ({ context, page }) => {
  const token = `header.${Buffer.from(JSON.stringify({ exp: 4102444800 })).toString('base64url')}.signature`;
  await context.addInitScript(({ token, operator }) => {
    localStorage.setItem('docflow_access_token', token);
    localStorage.setItem('docflow_user', JSON.stringify(operator));
  }, { token, operator });

  let batch: {
    id: number;
    createdAt: string;
    completed: number;
    total: number;
    items: Array<{
      id: number;
      name: string;
      documentId: number | null;
      status: string;
      attempts: number;
      message: string;
    }>;
  } | null = null;

  await context.route('http://localhost:8080/api/**', async route => {
    const url = new URL(route.request().url());
    const path = url.pathname;
    const method = route.request().method();
    const headers = {
      'access-control-allow-origin': '*',
      'access-control-allow-methods': 'GET,POST,OPTIONS',
      'access-control-allow-headers': 'Authorization,Content-Type,Accept'
    };
    if (method === 'OPTIONS') {
      await route.fulfill({ status: 204, headers });
      return;
    }
    if (method === 'POST' && path === '/api/document-batches') {
      batch = {
        id: 41, createdAt: '2026-12-27T12:00:00', completed: 2, total: 2,
        items: [
          { id: 1, name: 'договор-с-очень-длинным-названием-для-проверки-узкого-экрана.pdf',
            documentId: 101, status: 'REVIEW', attempts: 1,
            message: 'Анализ завершён; нужна ручная проверка.' },
          { id: 2, name: 'скан-приложения.pdf', documentId: 102, status: 'FAILED', attempts: 1,
            message: 'AI временно недоступен. Повторите анализ.' }
        ]
      };
    }
    if (method === 'POST' && path.endsWith('/retry') && batch) {
      batch.items[1] = { ...batch.items[1], status: 'READY', attempts: 2,
        message: 'Анализ завершён.' };
    }
    const body = path === '/api/auth/me' ? operator
      : path === '/api/notifications/unread-count' ? { unreadCount: 0 }
      : path === '/api/workspace/documents' ? { items: [], total: 0, page: 0, size: 25 }
      : path === '/api/notifications' ? { items: [], total: 0, page: 0, size: 20 }
      : path === '/api/document-batches' ? (method === 'GET' ? (batch ? [batch] : []) : batch)
      : path.startsWith('/api/document-batches/') ? batch
      : [];
    await route.fulfill({ status: 200, headers, contentType: 'application/json', body: JSON.stringify(body) });
  });

  await page.setViewportSize({ width: 375, height: 812 });
  await page.goto('/documents');
  const emptyStatePosition = await page.getByText('Документы не найдены')
    .evaluate(element => element.getBoundingClientRect().left);
  expect(emptyStatePosition).toBeGreaterThanOrEqual(0);
  expect(emptyStatePosition).toBeLessThan(375);
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Загрузить документ' }).click();
  await (await chooser).setFiles([
    { name: 'first.pdf', mimeType: 'application/pdf', buffer: Buffer.from('%PDF-1.7 test') },
    { name: 'second.pdf', mimeType: 'application/pdf', buffer: Buffer.from('%PDF-1.7 test') }
  ]);

  const panel = page.getByRole('region', { name: 'Результаты пакетной загрузки' });
  await expect(panel).toBeVisible();
  await expect(panel.getByText('2 / 2')).toBeVisible();
  await expect(panel.getByRole('progressbar', { name: 'Выполнение пакетной обработки' })).toBeVisible();
  await expect(panel.locator('.batch-row')).toHaveCount(2);
  await expect(panel.getByText('AI временно недоступен. Повторите анализ.')).toBeVisible();
  await expect(panel.getByText('Анализ завершён; нужна ручная проверка.')).toBeVisible();
  await expect(panel.locator('.batch-row-actions').first()).toHaveCSS('display', 'flex');
  for (const width of [320, 375, 768]) {
    await page.setViewportSize({ width, height: 812 });
    const overflow = await panel.evaluate(element => element.scrollWidth - element.clientWidth);
    expect(overflow, `Пакет выходит за пределы карточки при ширине ${width}px`).toBeLessThanOrEqual(1);
  }
  await panel.getByRole('button', { name: 'Повторить анализ' }).click();
  await expect(panel.getByText('Анализ завершён.', { exact: true })).toBeVisible();
});
