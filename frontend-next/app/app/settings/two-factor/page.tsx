'use client';

import React, { FormEvent, useEffect, useState } from 'react';
import Link from 'next/link';
import { PageLayout } from '@/components/PageLayout';
import { api } from '@/lib/api';

type FactorStatus = { enabled: boolean; requiredForAdmin: boolean };

export default function TwoFactorSettingsPage() {
  const [status, setStatus] = useState<FactorStatus | null>(null);
  const [isAdmin, setIsAdmin] = useState(false);
  const [enrollment, setEnrollment] = useState<{ secret: string; otpauthUri: string } | null>(null);
  const [recoveryCodes, setRecoveryCodes] = useState<string[]>([]);
  const [code, setCode] = useState('');
  const [password, setPassword] = useState('');
  const [required, setRequired] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [loading, setLoading] = useState(true);

  async function refresh() {
    const [me, factorStatus] = await Promise.all([api.getMe(), api.getTwoFactorStatus()]);
    setIsAdmin(me.role === 'INSTITUTION_ADMIN');
    setStatus(factorStatus);
    setRequired(factorStatus.requiredForAdmin);
  }

  useEffect(() => {
    refresh()
      .catch((reason) => setError(reason instanceof Error ? reason.message : 'Could not load security settings.'))
      .finally(() => setLoading(false));
  }, []);

  async function startEnrollment() {
    setBusy(true);
    setError('');
    setMessage('');
    try {
      setEnrollment(await api.startTwoFactorEnrollment());
      setRecoveryCodes([]);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Could not begin two-factor setup.');
    } finally {
      setBusy(false);
    }
  }

  async function confirmEnrollment(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError('');
    try {
      const result = await api.confirmTwoFactorEnrollment(code);
      setEnrollment(null);
      setCode('');
      setRecoveryCodes(result.recoveryCodes);
      await refresh();
      setMessage('Two-factor authentication is enabled. Save the recovery codes now; they will not be shown again.');
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'The code was not accepted.');
    } finally {
      setBusy(false);
    }
  }

  async function disable(event: FormEvent) {
    event.preventDefault();
    setBusy(true);
    setError('');
    try {
      await api.disableTwoFactor(password, code);
      setPassword('');
      setCode('');
      setRecoveryCodes([]);
      setMessage('Two-factor authentication has been disabled.');
      await refresh();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Could not disable two-factor authentication.');
    } finally {
      setBusy(false);
    }
  }

  async function saveRequirement(next: boolean) {
    setBusy(true);
    setError('');
    try {
      const result = await api.updateTwoFactorRequirement(next);
      setRequired(result.required);
      setMessage(result.required ? 'Two-factor authentication is now required for institution administrators.' : 'The administrator two-factor requirement is disabled.');
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Could not update the administrator requirement.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <PageLayout title="Two-factor authentication" crumbs={[
      { label: 'Workspace', href: '/app' }, { label: 'Settings', href: '/app/settings' }, { label: 'Two-factor authentication' },
    ]}>
      <div className="section-card" style={{ maxWidth: 760 }}>
        <p style={{ color: 'var(--text-muted)' }}>
          Protect sign-ins with a time-based authenticator code. Recovery codes are single-use; store them somewhere private.
        </p>
        {loading && <p role="status">Loading security status…</p>}
        {error && <div role="alert" className="alert alert-error">{error}</div>}
        {message && <div role="status" className="alert alert-success">{message}</div>}

        {!loading && status && (
          <section aria-labelledby="personal-2fa-heading" style={{ marginTop: 24 }}>
            <h2 id="personal-2fa-heading">Your account</h2>
            <p>{status.enabled ? 'Two-factor authentication is enabled.' : 'Two-factor authentication is not enabled.'}</p>

            {!status.enabled && !enrollment && (
              <button type="button" className="button-primary cs-button" disabled={busy} onClick={startEnrollment}>
                Set up authenticator
              </button>
            )}

            {enrollment && (
              <div style={{ marginTop: 20 }}>
                <h3>Connect your authenticator app</h3>
                <p>Scan the setup URI in your authenticator app or enter this key manually:</p>
                <code style={{ display: 'block', padding: 12, overflowWrap: 'anywhere', background: 'var(--surface-raised)' }}>
                  {enrollment.secret}
                </code>
                <details style={{ marginTop: 12 }}>
                  <summary>Show setup URI</summary>
                  <code style={{ display: 'block', padding: 12, overflowWrap: 'anywhere' }}>{enrollment.otpauthUri}</code>
                </details>
                <form onSubmit={confirmEnrollment} style={{ display: 'grid', gap: 12, maxWidth: 400, marginTop: 16 }}>
                  <label htmlFor="enrollment-code">Enter the 6-digit code from the app</label>
                  <input id="enrollment-code" className="cs-input" value={code} onChange={(event) => setCode(event.target.value)}
                    inputMode="numeric" autoComplete="one-time-code" maxLength={6} required />
                  <button className="button-primary cs-button" disabled={busy || code.length !== 6}>Verify and enable</button>
                </form>
              </div>
            )}

            {status.enabled && (
              <form onSubmit={disable} style={{ display: 'grid', gap: 12, maxWidth: 400, marginTop: 18 }}>
                <h3>Disable two-factor authentication</h3>
                {status.requiredForAdmin && <p role="status">Your institution requires 2FA for administrators. Contact your institution administrator to change this policy.</p>}
                <label htmlFor="disable-password">Current password</label>
                <input id="disable-password" type="password" className="cs-input" value={password}
                  onChange={(event) => setPassword(event.target.value)} autoComplete="current-password" required />
                <label htmlFor="disable-code">Authenticator or unused recovery code</label>
                <input id="disable-code" className="cs-input" value={code} onChange={(event) => setCode(event.target.value)}
                  autoComplete="one-time-code" required />
                <button className="button-secondary cs-button" disabled={busy || !password || !code || status.requiredForAdmin}>Disable 2FA</button>
              </form>
            )}
          </section>
        )}

        {recoveryCodes.length > 0 && (
          <section aria-labelledby="recovery-codes-heading" style={{ marginTop: 24, padding: 16, border: '1px solid var(--line)', borderRadius: 8 }}>
            <h2 id="recovery-codes-heading">Save your recovery codes</h2>
            <p>Each code can be used once. This list will disappear when you leave or refresh the page.</p>
            <ul>{recoveryCodes.map((item) => <li key={item}><code>{item}</code></li>)}</ul>
            <button type="button" className="button-secondary cs-button" onClick={() => navigator.clipboard?.writeText(recoveryCodes.join('\n'))}>
              Copy codes
            </button>
            <button type="button" className="button-ghost cs-button" onClick={() => setRecoveryCodes([])} style={{ marginLeft: 8 }}>
              I saved these codes
            </button>
          </section>
        )}

        {isAdmin && (
          <section aria-labelledby="admin-policy-heading" style={{ marginTop: 28, paddingTop: 20, borderTop: '1px solid var(--line)' }}>
            <h2 id="admin-policy-heading">Institution policy</h2>
            <label style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
              <input type="checkbox" checked={required} disabled={busy || !status?.enabled}
                onChange={(event) => saveRequirement(event.target.checked)} />
              Require two-factor authentication for institution administrators
            </label>
            {!status?.enabled && <p style={{ color: 'var(--text-muted)' }}>Enable 2FA on your account before setting this policy.</p>}
          </section>
        )}
        <p style={{ marginTop: 24 }}><Link href="/app/settings">Back to settings</Link></p>
      </div>
    </PageLayout>
  );
}
