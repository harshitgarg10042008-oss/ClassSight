'use client';

import React from 'react';
import { OwnerProfitPanel } from '@/components/owner/OwnerProfitPanel';
import { useI18n } from '@/lib/i18n';

/** Profit view reuses the existing owner-only profit panel. */
export default function OwnerProfitPage() {
  const { t } = useI18n();
  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <span className="oc-eyebrow">{t('ocPlatformConsole')}</span>
          <h1>{t('ocNavProfit')}</h1>
          <p className="oc-sub">{t('ocProfitSub')}</p>
        </div>
      </header>
      <OwnerProfitPanel />
    </div>
  );
}
