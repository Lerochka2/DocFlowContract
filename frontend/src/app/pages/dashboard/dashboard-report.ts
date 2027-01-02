import {
  WorkspaceActivity,
  WorkspaceDashboard,
  WorkspaceDocument
} from '../../core/workspace/workspace.service';
import { buildDashboardInsights, forecastWeeklyActivity } from './dashboard-insights';

type Color = [number, number, number];

interface PdfDocument {
  addPage(): void;
  addFileToVFS(name: string, data: string): void;
  addFont(name: string, family: string, style: string): void;
  setFont(family: string, style?: string): void;
  setFontSize(size: number): void;
  setTextColor(red: number, green: number, blue: number): void;
  setFillColor(red: number, green: number, blue: number): void;
  setDrawColor(red: number, green: number, blue: number): void;
  setLineWidth(width: number): void;
  roundedRect(x: number, y: number, width: number, height: number, rx: number, ry: number, style: string): void;
  rect(x: number, y: number, width: number, height: number, style: string): void;
  line(x1: number, y1: number, x2: number, y2: number): void;
  text(value: string | string[], x: number, y: number, options?: { align?: 'left' | 'right' | 'center'; maxWidth?: number }): void;
  splitTextToSize(value: string, width: number): string[];
  getTextWidth(value: string): number;
  output(type: 'blob'): Blob;
}

export type PdfConstructor = new (options: { orientation: 'portrait'; unit: 'mm'; format: 'a4'; compress: boolean }) => PdfDocument;

export interface ReportFonts {
  regular: string;
  bold: string;
}

export interface DashboardReportInput {
  dashboard: WorkspaceDashboard;
  documents: WorkspaceDocument[];
  activity: WorkspaceActivity | null;
  activityDays: 30 | 90 | 365;
  role: string;
  userName: string;
  createdAt: Date;
  sections?: DashboardReportSection[];
  filterLabel?: string;
}

export type DashboardReportSection = 'overview' | 'structure' | 'approvals' | 'worklist';
export const DASHBOARD_REPORT_SECTIONS: DashboardReportSection[] = ['overview', 'structure', 'approvals', 'worklist'];

interface ReportRow {
  label: string;
  count: number;
  percent: number;
  color: Color;
}

interface ClassRow extends ReportRow {
  code: string;
}

interface ActivityBar {
  label: string;
  count: number;
}

export interface DashboardReportData {
  scopeLabel: string;
  snapshotTotal: number;
  activityPeriodLabel: string;
  activityTotal: number | null;
  activityBars: ActivityBar[];
  actionableCount: number;
  classifiedCount: number;
  unclassifiedCount: number;
  classCounts: ClassRow[];
  statusRows: ReportRow[];
  stageRows: ReportRow[];
  decisionRows: ReportRow[];
  riskRows: ReportRow[];
}

const NAVY: Color = [18, 47, 91];
const BLUE: Color = [44, 113, 220];
const MID_BLUE: Color = [87, 150, 225];
const LIGHT_BLUE: Color = [227, 238, 252];
const PALE: Color = [246, 249, 253];
const BORDER: Color = [219, 230, 244];
const MUTED: Color = [89, 111, 142];
const RED: Color = [194, 69, 83];
const AMBER: Color = [206, 137, 48];
const GREEN: Color = [45, 143, 119];
const WHITE: Color = [255, 255, 255];
const LEFT = 18;
const RIGHT = 192;
const WIDTH = RIGHT - LEFT;

function percent(count: number, total: number): number {
  return total > 0 ? Math.min(100, Math.round(count / total * 100)) : 0;
}

function activityBars(activity: WorkspaceActivity | null): ActivityBar[] {
  if (!activity?.activity.length) return [];
  const days = activity.activity;
  const groupSize = Math.max(1, Math.ceil(days.length / 12));
  const bars: ActivityBar[] = [];
  for (let index = 0; index < days.length; index += groupSize) {
    const group = days.slice(index, index + groupSize);
    const first = group[0].date;
    bars.push({
      label: `${first.slice(8, 10)}.${first.slice(5, 7)}`,
      count: group.reduce((sum, day) => sum + day.documentCount, 0)
    });
  }
  return bars;
}

/** готовит числа и подписи отчёта из уже ограниченных сервером данных. */
export function buildDashboardReportData(input: DashboardReportInput): DashboardReportData {
  const { dashboard, documents } = input;
  const specialist = input.role === 'LAWYER' || input.role === 'CONTRACT_MANAGER';
  const classified = documents.filter(document => document.documentType !== null);
  const knownTypes = [
    { code: 'CONTRACT', label: 'Договор', color: BLUE },
    { code: 'APPENDIX', label: 'Приложение', color: MID_BLUE },
    { code: 'AMENDMENT_CHANGE', label: 'Доп. соглашение: изменение', color: [128, 105, 189] as Color },
    { code: 'AMENDMENT_PROLONGATION', label: 'Доп. соглашение: продление', color: [114, 172, 198] as Color }
  ];
  const classCounts = knownTypes.map(item => {
    const count = documents.filter(document => document.documentType === item.code).length;
    return { ...item, count, percent: percent(count, classified.length) };
  });
  const otherCount = classified.length - classCounts.reduce((sum, item) => sum + item.count, 0);
  if (otherCount > 0) {
    classCounts.push({ code: 'OTHER', label: 'Другие типы', color: MUTED, count: otherCount, percent: percent(otherCount, classified.length) });
  }
  const activity = input.activity?.days === input.activityDays ? input.activity : null;
  const statusValues = specialist
    ? [
      { label: 'Требуют обработки', count: documents.filter(document => document.status !== 'READY_FOR_SED' && document.status !== 'SENT_TO_SED').length, color: AMBER },
      { label: 'Готовы к СЭД', count: dashboard.readyForSed, color: MID_BLUE },
      { label: 'Отправлены в СЭД', count: dashboard.sentToSed, color: GREEN }
    ]
    : [
      { label: 'Требуют ручной проверки', count: dashboard.reviewRequired, color: AMBER },
      { label: 'Требуют привязки', count: dashboard.linkRequired, color: MID_BLUE },
      { label: 'Отправлены в СЭД', count: dashboard.sentToSed, color: GREEN }
    ];
  const stageValues = [
    { label: 'Доступные документы', count: dashboard.totalDocuments, color: BLUE },
    { label: 'Классифицированы', count: classified.length, color: MID_BLUE },
    { label: 'Проверены', count: dashboard.verified, color: [117, 165, 216] as Color },
    { label: 'Привязаны к договору', count: dashboard.linked, color: [94, 141, 186] as Color },
    { label: 'Отправлены в СЭД', count: dashboard.sentToSed, color: GREEN }
  ];
  const decisionValues = [
    { label: 'Согласовано', count: dashboard.approvalApproved, color: GREEN },
    { label: 'Возвращено на доработку', count: dashboard.approvalReturned, color: AMBER },
    { label: 'Отклонено', count: dashboard.approvalRejected, color: RED }
  ];
  const riskValues = [
    { label: 'Низкий риск', count: dashboard.lowRiskContracts, color: GREEN },
    { label: 'Средний риск', count: dashboard.mediumRiskContracts, color: AMBER },
    { label: 'Высокий риск', count: dashboard.highRiskContracts, color: RED }
  ];
  return {
    scopeLabel: (specialist ? 'Документы, доступные моей роли' : 'Все доступные документы в системе') +
      (input.filterLabel ? ` · ${input.filterLabel}` : ''),
    snapshotTotal: dashboard.totalDocuments,
    activityPeriodLabel: `Последние ${input.activityDays} дней`,
    activityTotal: activity ? activity.activity.reduce((sum, day) => sum + day.documentCount, 0) : null,
    activityBars: activityBars(activity),
    actionableCount: statusValues[0].count,
    classifiedCount: classified.length,
    unclassifiedCount: documents.length - classified.length,
    classCounts,
    statusRows: statusValues.map(item => ({ ...item, percent: percent(item.count, dashboard.totalDocuments) })),
    stageRows: stageValues.map(item => ({ ...item, percent: percent(item.count, dashboard.totalDocuments) })),
    decisionRows: decisionValues.map(item => ({ ...item, percent: percent(item.count, dashboard.approvalCycles) })),
    riskRows: riskValues.map(item => ({ ...item, percent: percent(item.count, dashboard.riskAnalyzedDocuments) }))
  };
}

function fill(pdf: PdfDocument, color: Color): void { pdf.setFillColor(...color); }
function ink(pdf: PdfDocument, color: Color): void { pdf.setTextColor(...color); }
function stroke(pdf: PdfDocument, color: Color): void { pdf.setDrawColor(...color); }

function text(pdf: PdfDocument, value: string, x: number, y: number, size = 9, color: Color = NAVY, bold = false): void {
  pdf.setFont('DejaVu', bold ? 'bold' : 'normal');
  pdf.setFontSize(size);
  ink(pdf, color);
  pdf.text(value, x, y);
}

function cut(pdf: PdfDocument, value: string, width: number, size = 8): string {
  pdf.setFont('DejaVu', 'normal');
  pdf.setFontSize(size);
  if (pdf.getTextWidth(value) <= width) return value;
  let result = value;
  while (result.length > 1 && pdf.getTextWidth(`${result}…`) > width) result = result.slice(0, -1);
  return `${result}…`;
}

function rule(pdf: PdfDocument, y: number): void {
  stroke(pdf, BORDER);
  pdf.setLineWidth(0.25);
  pdf.line(LEFT, y, RIGHT, y);
}

function page(pdf: PdfDocument, number: number, totalPages: number, title: string, subtitle: string): void {
  if (number > 1) pdf.addPage();
  fill(pdf, PALE);
  pdf.rect(0, 0, 210, 54, 'F');
  fill(pdf, NAVY);
  pdf.rect(0, 0, 4, 54, 'F');
  fill(pdf, BLUE);
  pdf.rect(LEFT, 12, 9, 1.1, 'F');
  const shortTitle: Record<string, string> = {
    'Сводка по документам': 'СВОДКА',
    'Типы и этапы': 'СТРУКТУРА',
    'Согласование и риски': 'РЕШЕНИЯ',
    'Документы в работе': 'РАБОТА'
  };
  text(pdf, `${String(number).padStart(2, '0')} / ${shortTitle[title] ?? 'ОТЧЁТ'}`, LEFT, 20, 8, BLUE, true);
  text(pdf, 'DocFlow', RIGHT - 25, 20, 11, NAVY, true);
  text(pdf, title, LEFT, 36, 19, NAVY, true);
  text(pdf, subtitle, LEFT, 46, 8.2, MUTED);
  rule(pdf, 278);
  text(pdf, 'DocFlow  /  Данные на момент выгрузки  /  AI-оценка не является юридическим заключением', LEFT, 285, 7, MUTED);
  pdf.setFont('DejaVu', 'bold');
  pdf.setFontSize(7);
  ink(pdf, BLUE);
  pdf.text(`${number} / ${totalPages}`, RIGHT, 285, { align: 'right' });
}

function section(pdf: PdfDocument, label: string, y: number): void {
  fill(pdf, BLUE);
  pdf.roundedRect(LEFT, y - 4.3, 1.4, 5.2, 0.7, 0.7, 'F');
  text(pdf, label.toUpperCase(), LEFT + 4, y, 9.4, NAVY, true);
}

function metric(pdf: PdfDocument, x: number, y: number, width: number, label: string, value: string, note: string, accent: Color = BLUE): void {
  const featured = accent === BLUE;
  fill(pdf, featured ? NAVY : WHITE);
  pdf.roundedRect(x, y, width, 30, 3, 3, 'F');
  if (!featured) {
    stroke(pdf, BORDER);
    pdf.setLineWidth(0.3);
    pdf.roundedRect(x, y, width, 30, 3, 3, 'S');
  }
  fill(pdf, accent);
  pdf.rect(x + 5, y + 5, 10, 1, 'F');
  text(pdf, cut(pdf, label, width - 10, 7.2), x + 5, y + 12, 7.2, featured ? LIGHT_BLUE : MUTED);
  text(pdf, value, x + 5, y + 23, 17, featured ? WHITE : NAVY, true);
  pdf.setFont('DejaVu', 'normal');
  pdf.setFontSize(7);
  ink(pdf, featured ? LIGHT_BLUE : MUTED);
  pdf.text(note, x + width - 5, y + 24, { align: 'right' });
}

function bar(pdf: PdfDocument, x: number, y: number, width: number, row: ReportRow, max: number, labelWidth = 75): void {
  fill(pdf, row.color);
  pdf.roundedRect(x, y - 3, 2, 2, 1, 1, 'F');
  text(pdf, cut(pdf, row.label, labelWidth - 8, 8.2), x + 5, y, 8.2, NAVY);
  pdf.setFont('DejaVu', 'bold');
  pdf.setFontSize(8.1);
  ink(pdf, NAVY);
  pdf.text(`${row.count}  ·  ${row.percent}%`, x + width, y, { align: 'right' });
  const barX = x + labelWidth;
  const barWidth = width - labelWidth;
  fill(pdf, LIGHT_BLUE);
  pdf.roundedRect(barX, y + 3, barWidth, 2.8, 1.4, 1.4, 'F');
  if (row.count > 0 && max > 0) {
    fill(pdf, row.color);
    pdf.roundedRect(barX, y + 3, Math.max(1.5, barWidth * Math.min(row.count / max, 1)), 2.8, 1.4, 1.4, 'F');
  }
  stroke(pdf, BORDER);
  pdf.setLineWidth(0.18);
  pdf.line(x, y + 8, x + width, y + 8);
}

function note(pdf: PdfDocument, message: string, x: number, y: number, width: number): void {
  fill(pdf, PALE);
  pdf.roundedRect(x, y, width, 16, 2, 2, 'F');
  pdf.setFont('DejaVu', 'normal');
  pdf.setFontSize(7.7);
  ink(pdf, MUTED);
  pdf.text(pdf.splitTextToSize(message, width - 10).slice(0, 2), x + 5, y + 6);
}

function drawOverview(pdf: PdfDocument, input: DashboardReportInput, report: DashboardReportData, number: number, total: number): void {
  page(pdf, number, total, 'Сводка по документам', 'Показатели, сроки и динамика работы с документами');
  const date = input.createdAt.toLocaleString('ru-RU', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });
  text(pdf, cut(pdf, `Подготовлен: ${input.userName || 'Пользователь'}  ·  ${date}`, WIDTH, 8), LEFT, 60, 8, MUTED);
  text(pdf, cut(pdf, `Область данных: ${report.scopeLabel}`, WIDTH, 8), LEFT, 66, 8, MUTED);
  section(pdf, 'Текущий срез', 80);
  const gap = 4;
  const cardWidth = (WIDTH - gap * 2) / 3;
  const first = input.role === 'LAWYER' || input.role === 'CONTRACT_MANAGER';
  metric(pdf, LEFT, 86, cardWidth, first ? 'Доступно моей роли' : 'Всего документов', `${input.dashboard.totalDocuments}`, 'на дату выгрузки');
  metric(pdf, LEFT + cardWidth + gap, 86, cardWidth, first ? 'Требуют обработки' : 'Ручная проверка', `${report.actionableCount}`, 'текущее состояние', AMBER);
  metric(pdf, LEFT + (cardWidth + gap) * 2, 86, cardWidth, 'Готовы к СЭД', `${input.dashboard.readyForSed}`, 'ожидают отправки', MID_BLUE);
  metric(pdf, LEFT, 120, cardWidth, 'Отправлены в СЭД', `${input.dashboard.sentToSed}`, 'успешная передача', GREEN);
  metric(pdf, LEFT + cardWidth + gap, 120, cardWidth, 'Скоро истекают', `${input.dashboard.expiringSoonContracts}`, 'в ближайшие 30 дней', AMBER);
  metric(pdf, LEFT + (cardWidth + gap) * 2, 120, cardWidth, 'Срок истёк', `${input.dashboard.expiredContracts}`, 'на дату выгрузки', RED);
  section(pdf, 'Активность обработки', 166);
  text(pdf, `${report.activityPeriodLabel}. Сводные показатели выше не ограничены этим периодом.`, LEFT, 173, 8, MUTED);
  fill(pdf, PALE);
  pdf.roundedRect(LEFT, 181, WIDTH, 78, 3, 3, 'F');
  if (report.activityTotal === null) {
    text(pdf, 'Данные активности сейчас недоступны.', LEFT + 8, 206, 10, MUTED);
    text(pdf, 'Остальная часть отчёта построена по загруженной сводке.', LEFT + 8, 214, 8, MUTED);
    return;
  }
  fill(pdf, NAVY);
  pdf.roundedRect(LEFT, 181, 43, 78, 3, 3, 'F');
  text(pdf, `${report.activityTotal}`, LEFT + 8, 204, 21, WHITE, true);
  text(pdf, 'документов', LEFT + 8, 214, 8, LIGHT_BLUE);
  text(pdf, 'за период', LEFT + 8, 220, 8, LIGHT_BLUE);
  if (input.activity) {
    text(pdf, `Сегодня: ${input.activity.today}  ·  7 дней: ${input.activity.last7Days}  ·  30 дней: ${input.activity.last30Days}`, LEFT + 51, 195, 7, MUTED);
  }
  const bars = report.activityBars;
  const max = Math.max(1, ...bars.map(item => item.count));
  const chartX = LEFT + 51;
  const chartY = 244;
  const chartWidth = WIDTH - 59;
  const cell = chartWidth / Math.max(bars.length, 1);
  stroke(pdf, BORDER);
  pdf.setLineWidth(0.2);
  [208, 220, 232, 244].forEach(gridY => pdf.line(chartX, gridY, chartX + chartWidth, gridY));
  bars.forEach((item, index) => {
    const height = item.count === 0 ? 0 : Math.max(1.5, item.count / max * 39);
    fill(pdf, item.count ? (index % 3 === 0 ? NAVY : BLUE) : LIGHT_BLUE);
    pdf.roundedRect(chartX + index * cell + 1, chartY - height, Math.max(3, cell - 3), Math.max(0.8, height), 1, 1, 'F');
    if (index % Math.max(1, Math.ceil(bars.length / 6)) === 0) {
      text(pdf, item.label, chartX + index * cell, 252, 6.5, MUTED);
    }
  });
  if (bars.length === 0) text(pdf, 'За период активность не зафиксирована.', LEFT + 51, 220, 9, MUTED);
  const forecast = forecastWeeklyActivity(input.activity?.days === input.activityDays ? input.activity : null);
  if (forecast) {
    note(pdf, `Оценка на 7 дней: ${forecast.expected}. За 4 прошлые недели: ${forecast.low}–${forecast.high}; средняя ошибка: ${forecast.backtestMae}. Статистическая оценка, не прогноз ИИ.`, LEFT, 260, WIDTH);
  }
}

function drawStructure(pdf: PdfDocument, input: DashboardReportInput, report: DashboardReportData, number: number, total: number): void {
  page(pdf, number, total, 'Типы и этапы', 'Классификация AI и текущие состояния документов');
  section(pdf, 'Типы документов', 65);
  text(pdf, `Классифицировано: ${report.classifiedCount} из ${input.dashboard.totalDocuments}`, LEFT, 72, 8, MUTED);
  report.classCounts.forEach((row, index) => bar(pdf, LEFT, 84 + index * 17, WIDTH, row, report.classifiedCount, 91));
  text(pdf, `Без определённого типа: ${report.unclassifiedCount}. Доли рассчитаны среди классифицированных документов.`, LEFT,
    84 + report.classCounts.length * 17 + 8, 7.3, MUTED);
  section(pdf, 'Этапы обработки', 191);
  report.stageRows.forEach((row, index) => bar(pdf, LEFT, 202 + index * 12.5, WIDTH, row, input.dashboard.totalDocuments, 91));
  note(pdf, 'Этапы показывают текущие количества, а не накопленную конверсию: один документ не проходит все строки одновременно.', LEFT, 258, WIDTH);
}

function drawApprovalsAndRisks(pdf: PdfDocument, input: DashboardReportInput, report: DashboardReportData, number: number, total: number): void {
  page(pdf, number, total, 'Согласование и риски', 'Текущие решения и последний сохранённый AI-анализ');
  section(pdf, 'Согласование и SLA', 65);
  const d = input.dashboard;
  metric(pdf, LEFT, 72, 55, 'Этапов согласования', `${d.approvalCycles}`, 'текущий срез');
  metric(pdf, LEFT + 59, 72, 55, 'В ожидании', `${d.approvalPending}`, 'ожидают специалиста', AMBER);
  metric(pdf, LEFT + 118, 72, 56, 'Просрочено', `${d.approvalOverdue}`, 'по сроку решения', RED);
  report.decisionRows.forEach((row, index) => bar(pdf, LEFT, 117 + index * 16, WIDTH, row, d.approvalCycles, 91));
  note(pdf, `В работе: ${d.approvalInProgress} · SLA в срок: ${d.approvalSlaCompliancePercent}% · среднее время: ${d.averageApprovalTimeHours} ч · возвраты: ${d.approvalReturnRatePercent}%. В срок: ${d.approvalCompletedOnTime}, поздно: ${d.approvalCompletedLate}.`, LEFT, 166, WIDTH);
  section(pdf, 'AI-анализ рисков', 196);
  text(pdf, `Проанализировано документов: ${d.riskAnalyzedDocuments}`, LEFT, 204, 8, MUTED);
  pdf.setFont('DejaVu', 'bold');
  pdf.setFontSize(8);
  ink(pdf, NAVY);
  pdf.text(d.riskAnalyzedDocuments ? `Средний риск: ${d.averageRiskScore} / 100` : 'Оценка отсутствует', RIGHT, 204, { align: 'right' });
  if (d.riskAnalyzedDocuments) {
    report.riskRows.forEach((row, index) => bar(pdf, LEFT, 216 + index * 15, WIDTH, row, d.riskAnalyzedDocuments, 91));
  } else {
    text(pdf, 'Показатели появятся после AI-анализа документов.', LEFT, 226, 9, MUTED);
  }
  note(pdf, 'Оценка относится только к документам с сохранённым AI-анализом. Показатели помогают определить приоритет проверки.', LEFT, 260, WIDTH);
}

function documentType(type: string | null): string {
  switch (type) {
    case 'CONTRACT': return 'Договор';
    case 'APPENDIX': return 'Приложение';
    case 'AMENDMENT_CHANGE': return 'Доп. соглашение · изм.';
    case 'AMENDMENT_PROLONGATION': return 'Доп. соглашение · продл.';
    default: return 'Не определён';
  }
}

function status(statusCode: string | null): string {
  const labels: Record<string, string> = {
    UPLOADED: 'Загружен', AI_PROCESSING: 'AI-анализ', REVIEW_REQUIRED: 'Ручная проверка',
    LINK_REQUIRED: 'Привязка', LINKED: 'Привязан', VERIFIED: 'Проверен',
    READY_FOR_SED: 'Готов к СЭД', SENT_TO_SED: 'Отправлен в СЭД',
    APPROVED: 'Согласован', RETURNED_FOR_CORRECTION: 'На доработке', REJECTED: 'Отклонён',
    PROCESSING_FAILED: 'Ошибка обработки', SED_ERROR: 'Ошибка СЭД', ARCHIVED: 'В архиве'
  };
  return statusCode ? labels[statusCode] ?? statusCode : 'Не указан';
}

function shortDate(value: string | null): string {
  if (!value) return 'дата не указана';
  const match = /^(\d{4})-(\d{2})-(\d{2})/.exec(value);
  return match ? `${match[3]}.${match[2]}.${match[1]}` : value;
}

function drawWorklist(pdf: PdfDocument, input: DashboardReportInput, report: DashboardReportData, number: number, total: number): void {
  page(pdf, number, total, 'Документы в работе', 'Текущие задачи и последние доступные документы');
  section(pdf, input.role === 'LAWYER' || input.role === 'CONTRACT_MANAGER' ? 'Состояние моих задач' : 'Состояние обработки', 65);
  report.statusRows.forEach((row, index) => bar(pdf, LEFT, 78 + index * 17, WIDTH, row, input.dashboard.totalDocuments, 91));
  section(pdf, 'Последние документы', 145);
  fill(pdf, LIGHT_BLUE);
  pdf.roundedRect(LEFT, 151, WIDTH, 11, 1.5, 1.5, 'F');
  text(pdf, 'ДОКУМЕНТ', LEFT + 4, 158, 7, NAVY, true);
  text(pdf, 'ТИП', LEFT + 92, 158, 7, NAVY, true);
  text(pdf, 'СТАТУС', LEFT + 133, 158, 7, NAVY, true);
  pdf.setFont('DejaVu', 'normal');
  pdf.setFontSize(7.5);
  input.documents.slice(0, 6).forEach((document, index) => {
    const y = 172 + index * 14;
    if (index % 2 === 0) { fill(pdf, PALE); pdf.rect(LEFT, y - 7.5, WIDTH, 13, 'F'); }
    text(pdf, cut(pdf, document.originalName || `Документ #${document.documentId}`, 83, 7.4), LEFT + 4, y, 7.4, NAVY);
    text(pdf, cut(pdf, `${document.documentNumber ? `№ ${document.documentNumber}` : `ID ${document.documentId}`} · ${shortDate(document.documentDate)}`, 83, 6.8), LEFT + 4, y + 4.2, 6.8, MUTED);
    text(pdf, cut(pdf, documentType(document.documentType), 37, 7), LEFT + 92, y, 7, MUTED);
    text(pdf, cut(pdf, status(document.status), 35, 7), LEFT + 133, y, 7, MUTED);
  });
  if (input.documents.length === 0) text(pdf, 'Доступных документов пока нет.', LEFT + 4, 174, 8, MUTED);
  const insights = buildDashboardInsights(input.dashboard);
  section(pdf, 'Автоматические выводы', 266);
  const message = insights.slice(0, 2).join(' ');
  pdf.setFont('DejaVu', 'normal');
  pdf.setFontSize(7.3);
  ink(pdf, MUTED);
  pdf.text(pdf.splitTextToSize(message, WIDTH).slice(0, 2), LEFT, 272);
}

/** создаёт PDF с текстом и векторными диаграммами без снимков страницы. */
export function createDashboardReport(input: DashboardReportInput, PdfClass: PdfConstructor, fonts: ReportFonts): Blob {
  const pdf = new PdfClass({ orientation: 'portrait', unit: 'mm', format: 'a4', compress: true });
  pdf.addFileToVFS('DejaVuSans.ttf', fonts.regular);
  pdf.addFileToVFS('DejaVuSans-Bold.ttf', fonts.bold);
  pdf.addFont('DejaVuSans.ttf', 'DejaVu', 'normal');
  pdf.addFont('DejaVuSans-Bold.ttf', 'DejaVu', 'bold');
  const report = buildDashboardReportData(input);
  const sections = input.sections === undefined
    ? DASHBOARD_REPORT_SECTIONS
    : DASHBOARD_REPORT_SECTIONS.filter(section => input.sections?.includes(section));
  if (sections.length === 0) throw new Error('Выберите хотя бы один раздел отчёта');
  const draw: Record<DashboardReportSection, typeof drawOverview> = {
    overview: drawOverview, structure: drawStructure,
    approvals: drawApprovalsAndRisks, worklist: drawWorklist
  };
  sections.forEach((section, index) => draw[section](pdf, input, report, index + 1, sections.length));
  return pdf.output('blob');
}

let pdfConstructorPromise: Promise<PdfConstructor> | null = null;

export function loadPdfConstructor(): Promise<PdfConstructor> {
  const host = window as Window & { jspdf?: { jsPDF: PdfConstructor } };
  if (host.jspdf?.jsPDF) return Promise.resolve(host.jspdf.jsPDF);
  if (!pdfConstructorPromise) {
    pdfConstructorPromise = new Promise<PdfConstructor>((resolve, reject) => {
      const script = document.createElement('script');
      script.src = new URL('assets/report/jspdf.umd.min.js', document.baseURI).toString();
      script.onload = () => host.jspdf?.jsPDF ? resolve(host.jspdf.jsPDF) : reject(new Error('Библиотека PDF не загрузилась'));
      script.onerror = () => reject(new Error('Библиотека PDF не загрузилась'));
      document.head.appendChild(script);
    }).catch(error => {
      pdfConstructorPromise = null;
      throw error;
    });
  }
  return pdfConstructorPromise;
}

export async function loadFont(fileName: string): Promise<string> {
  const response = await fetch(new URL(`assets/report/${fileName}`, document.baseURI));
  if (!response.ok) throw new Error(`Не удалось загрузить шрифт отчёта: ${fileName}`);
  const bytes = new Uint8Array(await response.arrayBuffer());
  let binary = '';
  for (let index = 0; index < bytes.length; index += 32768) {
    binary += String.fromCharCode(...bytes.subarray(index, index + 32768));
  }
  return btoa(binary);
}

/** скачивает отчёт по уже загруженным данным дашборда. */
export async function downloadDashboardReport(input: DashboardReportInput): Promise<void> {
  const [PdfClass, regular, bold] = await Promise.all([
    loadPdfConstructor(), loadFont('DejaVuSans.ttf'), loadFont('DejaVuSans-Bold.ttf')
  ]);
  const blob = createDashboardReport(input, PdfClass, { regular, bold });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  const date = [
    input.createdAt.getFullYear(),
    String(input.createdAt.getMonth() + 1).padStart(2, '0'),
    String(input.createdAt.getDate()).padStart(2, '0')
  ].join('-');
  anchor.href = url;
  anchor.download = `DocFlow_отчёт_${date}.pdf`;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 60_000);
}
