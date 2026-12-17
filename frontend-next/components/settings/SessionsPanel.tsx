'use client';

import { useCallback, useEffect, useState } from 'react';
import { api, type AuthSessionInfo } from '@/lib/api';

function describeAgent(userAgent: string): string {
  if (!userAgent) return 'Unknown device';
  const browser = /Edg\//.test(userAgent) ? 'Edge'
    : /Chrome\//.test(userAgent) ? 'Chrome'
    : /Firefox\//.test(userAgent) ? 'Firefox'
    : /Safari\//.test(userAgent) ? 'Safari' : 'Browser';
  const os = /Windows/.test(userAgent) ? 'Windows'
    : /Mac OS/.test(userAgent) ? 'macOS'
    : /Android/.test(userAgent) ? 'Android'
    : /iPhone|iPad/.test(userAgent) ? 'iOS'
    : /Linux/.test(userAgent) ? 'Linux' : '';
  return os ? `${browser} on ${os}` : browser;
}

/** Lists active sign-in sessions and allows revoking individual devices. */
export function SessionsPanel() {
  const [sessions, setSessions] = useState<AuthSessionInfo[] | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState('');
  const [collapsingId, setCollapsingId] = useState('');

  const load = useCallback(() => {
    setError('');
    api.listAuthSessions()
      .then(setSessions)
      .catch((reason) => setError(reason instanceof Error ? reason.message : 'Could not load sessions.'));
  }, []);

  useEffect(load, [load]);

  async function revoke(familyId: string) {
    setBusy(familyId);
    setError('');
    try {
      await api.revokeAuthSession(familyId);
      setCollapsingId(familyId);
      window.setTimeout(() => {
        setCollapsingId('');
        load();
      }, 200);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Could not revoke session.');
    } finally {
      setBusy('');
    }
  }

  return (
    <div style={{ padding: 14, border: '1px solid var(--line)', borderRadius: 8, background: 'var(--surface-raised)' }}>
      <div style={{ fontWeight: 700, fontSize: 13 }}>Active sessions</div>
      <p style={{ fontSize: 12, color: 'var(--text-muted)', margin: '4px 0 10px' }}>
        Devices currently signed in to your account. Revoke any you do not recognise.
      </p>
      {error && <div role="alert" className="alert alert-error" style={{ marginBottom: 10 }}>{error}</div>}
      {sessions === null && !error && <p role="status" style={{ fontSize: 13 }}>Loading sessions…</p>}
      {sessions !== null && sessions.length === 0 && (
        <p style={{ fontSize: 13, color: 'var(--text-muted)' }}>No active sessions found.</p>
      )}
      {sessions !== null && sessions.length > 0 && (
        <ul style={{ listStyle: 'none', margin: 0, padding: 0, display: 'grid', gap: 8 }}>
          {sessions.map((s) => (
            <li
              key={s.familyId}
              className={collapsingId === s.familyId ? 'cs-delete-collapsing' : undefined}
              style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12, fontSize: 13 }}
            >
              <div>
                <div style={{ fontWeight: 600 }}>
                  {describeAgent(s.userAgent)}
                  {s.current && <span className="badge" style={{ marginLeft: 8 }}>This device</span>}
                </div>
                <div style={{ color: 'var(--text-muted)', fontSize: 12 }}>
                  {s.ip || 'unknown ip'} · signed in {new Date(s.issuedAt).toLocaleString()}
                </div>
              </div>
              {!s.current && (
                <button
                  type="button"
                  className="button-ghost cs-button"
                  disabled={busy === s.familyId}
                  onClick={() => revoke(s.familyId)}
                >
                  {busy === s.familyId ? 'Revoking…' : 'Sign out'}
                </button>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
