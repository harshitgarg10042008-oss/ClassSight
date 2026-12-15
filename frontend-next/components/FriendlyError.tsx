'use client';

import React from 'react';
import Link from 'next/link';

/** Friendly error panel for workspace pages — replaces bare "Forbidden" text. */
export function FriendlyError({ message, onRetry }: { message: string; onRetry?: () => void }) {
  const denied = /\b(403|forbidden|not allowed|unauthorized|401)\b/i.test(message);
  return (
    <div className="route-state-error" role="alert">
      <div className="route-state-error-icon" aria-hidden="true">{denied ? '🔒' : '⚠️'}</div>
      <h2>{denied ? 'You do not have access to this area.' : 'Something went wrong.'}</h2>
      <p>{denied
        ? 'Your role does not include this workspace feature. If you think this is a mistake, ask your institution admin.'
        : message || 'The request could not be completed. Try again.'}</p>
      <div style={{ display: 'flex', gap: 10, justifyContent: 'center', flexWrap: 'wrap' }}>
        <Link className="button button-primary" href="/app">Back to workspace</Link>
        {onRetry && <button type="button" className="button button-secondary" onClick={onRetry}>Try again</button>}
      </div>
    </div>
  );
}
