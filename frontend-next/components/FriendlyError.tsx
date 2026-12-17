'use client';

import React from 'react';
import Link from 'next/link';
import { useI18n } from '@/lib/i18n';
import { LockIcon, WarningIcon } from '@/components/ui/Icons';

/** Friendly error panel for workspace pages — replaces bare "Forbidden" text. */
export function FriendlyError({ message, onRetry }: { message: string; onRetry?: () => void }) {
  const { t } = useI18n();
  const denied = /\b(403|forbidden|not allowed|unauthorized|401)\b/i.test(message);
  return (
    <div className="route-state-error" role="alert">
      <div className="route-state-error-icon" aria-hidden="true">
        {denied ? <LockIcon size={28} /> : <WarningIcon size={28} />}
      </div>
      <h2>{denied ? t('feDeniedTitle') : t('feErrorTitle')}</h2>
      <p>{denied
        ? t('feDeniedBody')
        : message || t('feErrorBody')}</p>
      <div style={{ display: 'flex', gap: 10, justifyContent: 'center', flexWrap: 'wrap' }}>
        <Link className="button button-primary" href="/app">{t('feBack')}</Link>
        {onRetry && <button type="button" className="button button-secondary" onClick={onRetry}>{t('feTryAgain')}</button>}
      </div>
    </div>
  );
}
