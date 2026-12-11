'use client';

import React from 'react';
import { useI18n } from '@/lib/i18n';

/**
 * Dev-only hint shown on auth pages that trigger outbound email.
 * Rendered only when NEXT_PUBLIC_DEV_HINTS === 'true' at build time.
 */
export function MailpitHint() {
  const { t } = useI18n();
  if (process.env.NEXT_PUBLIC_DEV_HINTS !== 'true') return null;
  return (
    <p className="hint" role="note" style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '12px' }}>
      {t('mailpitDevHint')}{' '}
      <a href="http://localhost:8025" target="_blank" rel="noreferrer">http://localhost:8025</a>
    </p>
  );
}
