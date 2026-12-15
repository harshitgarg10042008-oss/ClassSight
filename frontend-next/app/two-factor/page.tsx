'use client';

import React, { useEffect, useState } from 'react';
import Link from 'next/link';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { OtpInput } from '@/components/ui/OtpInput';
import { ApiClient } from '@/lib/api';

export default function TwoFactorPage() {
  const [challenge, setChallenge] = useState('');
  const [code, setCode] = useState('');
  const [useRecovery, setUseRecovery] = useState(false);
  const [recoveryCode, setRecoveryCode] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    try {
      const saved = sessionStorage.getItem('classsight_2fa_challenge');
      if (!saved) {
        window.location.replace('/login');
        return;
      }
      setChallenge(saved);
    } catch {
      setError('Sign-in challenge could not be read. Return to the login page and try again.');
    }
  }, []);

  async function handleVerify(event: React.FormEvent) {
    event.preventDefault();
    if (!challenge) return;
    setBusy(true);
    setError('');
    try {
      const auth = await new ApiClient().verifyTwoFactor(challenge, useRecovery ? recoveryCode : code);
      try {
        sessionStorage.removeItem('classsight_2fa_challenge');
        const next = sessionStorage.getItem('classsight_2fa_next');
        sessionStorage.removeItem('classsight_2fa_next');
        const fallback = auth.role === 'PLATFORM_OWNER' ? '/owner' : '/app';
        const target = next && next.startsWith('/') && !next.startsWith('//') ? next : fallback;
        window.location.assign(target);
      } catch {
        window.location.assign(auth.role === 'PLATFORM_OWNER' ? '/owner' : '/app');
      }
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Verification failed. Try again.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthShell
      badge="Two-Factor Security"
      title="Second-factor authentication"
      subtitle="Enter the code from your institutional authenticator app."
      footerLink={{ text: 'Need help?', href: '/contact', actionText: 'Contact IT Support' }}
    >
      {error && <div role="alert" className="cs-banner cs-banner-error" style={{ marginBottom: 16 }}>{error}</div>}
      <form onSubmit={handleVerify} style={{ marginTop: 20 }}>
        {!useRecovery ? (
          <div style={{ marginBottom: 20 }}>
            <span className="cs-label" style={{ display: 'block', textAlign: 'center', marginBottom: 8 }}>
              6-Digit Authenticator Code
            </span>
            <OtpInput value={code} onChange={setCode} disabled={busy} />
            <button type="button" className="cs-button button-ghost button-sm"
              style={{ display: 'block', margin: '12px auto 0' }} onClick={() => setUseRecovery(true)}>
              Use a recovery code instead
            </button>
          </div>
        ) : (
          <div style={{ marginBottom: 20 }}>
            <label className="cs-label" htmlFor="recovery-code">Recovery code</label>
            <input id="recovery-code" type="text" value={recoveryCode}
              onChange={(event) => setRecoveryCode(event.target.value)} autoComplete="one-time-code"
              placeholder="XXXX-XXXX-XXXX" className="cs-input" style={{ marginTop: 6 }} />
            <button type="button" className="cs-button button-ghost button-sm"
              style={{ display: 'block', margin: '12px auto 0' }} onClick={() => setUseRecovery(false)}>
              Use an authenticator code
            </button>
          </div>
        )}
        <Button type="submit" variant="primary" className="button-wide" loading={busy}
          disabled={!challenge || (useRecovery ? !recoveryCode.trim() : code.length !== 6)}>
          Verify &amp; Sign In
        </Button>
      </form>
      <p style={{ marginTop: 18, textAlign: 'center', fontSize: 12, color: 'var(--text-muted)' }}>
        <Link href="/login">Return to sign in</Link>
      </p>
    </AuthShell>
  );
}
