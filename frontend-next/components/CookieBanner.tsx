'use client';

import { useEffect, useState } from 'react';

const STORAGE_KEY = 'classsight-cookie-notice-seen';

export function CookieBanner() {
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
    <p>ClassSight uses essential browser storage for session and consent preferences. No advertising cookies are used.</p>
    <button className="button button-primary" onClick={() => {
      try { window.localStorage.setItem(STORAGE_KEY, '1'); } catch { /* optional */ }
      setVisible(false);
    }}>Understand</button>
  </aside>;
}
