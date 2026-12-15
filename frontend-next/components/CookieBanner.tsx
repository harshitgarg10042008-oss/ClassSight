'use client';

import { useEffect, useState } from 'react';
import { useI18n } from '@/lib/i18n';

const STORAGE_KEY = 'classsight-cookie-notice-seen';

export function CookieBanner() {
  const { t } = useI18n();
  const [visible, setVisible] = useState(false);

  useEffect(() => {
    try {
      if (!window.localStorage.getItem(STORAGE_KEY)) setVisible(true);
    } catch {
      setVisible(true);
    }
  }, []);

  if (!visible) return null;
  return <aside className="cookie-banner" role="dialog" aria-label="Cookie notice">
    <p>{t('cookieNotice')}</p>
    <button className="button button-primary" onClick={() => {
      try { window.localStorage.setItem(STORAGE_KEY, '1'); } catch { /* optional */ }
      setVisible(false);
    }}>{t('cookieUnderstand')}</button>
  </aside>;
}
