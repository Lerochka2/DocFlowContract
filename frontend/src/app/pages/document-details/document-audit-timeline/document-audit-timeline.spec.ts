import { describe, expect, it } from 'vitest';
import { DocumentAuditTimelineComponent } from './document-audit-timeline';

describe('история правок PDF', () => {
  it('показывает понятные названия решений по правкам', () => {
    const timeline = new DocumentAuditTimelineComponent();
    expect(timeline.getEventLabel('CHANGE_PROPOSED')).toBe('Правка предложена');
    expect(timeline.getEventLabel('CHANGE_ACCEPTED')).toBe('Правка принята');
    expect(timeline.getEventLabel('CHANGE_REJECTED')).toBe('Правка отклонена');
  });
});
