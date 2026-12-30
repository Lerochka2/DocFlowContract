import { DocumentChangeProposal } from '../../../core/versioning/document-change-proposal.service';
import { PdfConstructor, ReportFonts, loadFont, loadPdfConstructor } from '../../dashboard/dashboard-report';

const INK: [number, number, number] = [19, 47, 86];
const MUTED: [number, number, number] = [91, 112, 142];
const BLUE: [number, number, number] = [46, 115, 218];
const LEFT = 19;
const RIGHT = 191;

/** создаёт читаемый русский реестр предложенных и согласованных правок. */
export function createChangeProposalsReport(documentId: number, items: DocumentChangeProposal[],
                                            PdfClass: PdfConstructor, fonts: ReportFonts): Blob {
  const pdf = new PdfClass({ orientation: 'portrait', unit: 'mm', format: 'a4', compress: true });
  pdf.addFileToVFS('DejaVuSans.ttf', fonts.regular);
  pdf.addFileToVFS('DejaVuSans-Bold.ttf', fonts.bold);
  pdf.addFont('DejaVuSans.ttf', 'DejaVu', 'normal');
  pdf.addFont('DejaVuSans-Bold.ttf', 'DejaVu', 'bold');
  let page = 1;
  let y = 20;

  const color = (rgb: [number, number, number]) => pdf.setTextColor(...rgb);
  const dateTime = (value: string | null) => value
    ? new Date(value).toLocaleString('ru-RU', { dateStyle: 'short', timeStyle: 'short' }) : '—';
  const footer = () => {
    pdf.setFont('DejaVu', 'normal');
    pdf.setFontSize(7.5);
    color(MUTED);
    pdf.text(`Страница ${page}. Предложения не изменяют исходные PDF-файлы.`, LEFT, 289);
  };
  const header = () => {
    pdf.setFont('DejaVu', 'bold');
    pdf.setFontSize(18);
    color(INK);
    pdf.text('DocFlow / Реестр правок', LEFT, 20);
    pdf.setFont('DejaVu', 'normal');
    pdf.setFontSize(9);
    color(MUTED);
    pdf.text(`Документ № ${documentId} · ${items.length} предложений`, LEFT, 29);
    pdf.text(`Сформировано: ${new Date().toLocaleDateString('ru-RU')}`, LEFT, 35);
    pdf.setDrawColor(215, 227, 243);
    pdf.line(LEFT, 40, RIGHT, 40);
    y = 48;
  };
  const nextPage = () => {
    footer();
    pdf.addPage();
    page += 1;
    header();
  };
  const ensure = (height: number) => { if (y + height > 279) nextPage(); };
  const paragraph = (label: string, value: string) => {
    ensure(14);
    pdf.setFont('DejaVu', 'bold');
    pdf.setFontSize(8.5);
    color(BLUE);
    pdf.text(label, LEFT, y);
    y += 5;
    pdf.setFont('DejaVu', 'normal');
    pdf.setFontSize(9.5);
    color(INK);
    for (const line of pdf.splitTextToSize(value || '—', RIGHT - LEFT)) {
      ensure(5);
      pdf.text(line, LEFT, y);
      y += 5;
    }
    y += 3;
  };
  header();
  if (!items.length) paragraph('Правки', 'Предложений пока нет.');
  for (const item of items) {
    ensure(28);
    pdf.setFont('DejaVu', 'bold');
    pdf.setFontSize(11.5);
    color(INK);
    pdf.text(`Правка № ${item.id} · версия ${item.versionNumber}, страница ${item.pageNumber}`, LEFT, y);
    y += 7;
    pdf.setFontSize(9);
    color(MUTED);
    const status = { PENDING: 'На рассмотрении', ACCEPTED: 'Принята', REJECTED: 'Отклонена' }[item.status];
    pdf.text(status, LEFT, y);
    y += 8;
    paragraph('Автор и дата', `${item.authorFullName || 'Не указан'} · ${dateTime(item.createdAt)}`);
    paragraph('Исходный фрагмент', item.originalText);
    paragraph('Предложенная формулировка', item.proposedText);
    paragraph('Причина', item.reason);
    if (item.status !== 'PENDING') {
      paragraph('Рассмотрено', `${item.reviewerFullName || 'Специалист'} · ${dateTime(item.reviewedAt)}`);
    }
    if (item.reviewComment) paragraph('Комментарий специалиста', item.reviewComment);
    y += 6;
    ensure(3);
    pdf.setDrawColor(224, 233, 246);
    pdf.line(LEFT, y, RIGHT, y);
    y += 9;
  }
  footer();
  return pdf.output('blob');
}

/** скачивает реестр с теми же шрифтами, что и отчёт дашборда. */
export async function downloadChangeProposalsReport(documentId: number,
                                                    items: DocumentChangeProposal[]): Promise<void> {
  const [PdfClass, regular, bold] = await Promise.all([
    loadPdfConstructor(), loadFont('DejaVuSans.ttf'), loadFont('DejaVuSans-Bold.ttf')
  ]);
  const blob = createChangeProposalsReport(documentId, items, PdfClass, { regular, bold });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = `DocFlow_правки_${documentId}.pdf`;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 60000);
}
