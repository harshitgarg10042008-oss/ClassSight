'use client';

import React, { Suspense, useEffect, useRef, useState } from 'react';
import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/FormControls';
import { api } from '@/lib/api';
import { MailpitHint } from '@/components/auth/MailpitHint';

type VerifyState = 'verifying' | 'verified' | 'failed' | 'no-token';

function VerifyEmailContent() {
  const searchParams = useSearchParams();
  const token = searchParams.get('token') || '';

  const [state, setState] = useState<VerifyState>(token ? 'verifying' : 'no-token');
  const [email, setEmail] = useState('');
  const [resendBusy, setResendBusy] = useState(false);
  const [resendDone, setResendDone] = useState(false);
  const [error, setError] = useState('');
  const started = useRef(false);

  useEffect(() => {
    if (!token || started.current) return;
    started.current = true;
    let active = true;
    api.verifyEmail(token)
      .then(() => { if (active) setState('verified'); })
      .catch(() => { if (active) setState('failed'); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function handleResend(e: React.FormEvent) {
    e.preventDefault();
    setError('');
    setResendBusy(true);
    try {
      await api.resendVerification(email.trim());
      setResendDone(true);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to send the email right now. Please try again later.');
    } finally {
      setResendBusy(false);
    }
  }

  return (
    <AuthShell
      badge="Identity Verification"
      title="Verify your email"
      subtitle="Open the verification link we sent to your institutional inbox to activate your account."
      footerLink={{
        text: 'Wrong email address?',
        href: '/resend-verification',
        actionText: 'Resend verification email',
      }}
    >
      <MailpitHint />

      <div style={{ marginTop: '20px' }}>
        {state === 'verifying' && (
          <div style={{ textAlign: 'center', padding: '16px 0' }} role="status">
            <div className="spinner" style={{ width: 28, height: 28, margin: '0 auto 12px' }} />
            <p style={{ fontSize: '14px', color: 'var(--text-muted)' }}>Verifying your email…</p>
          </div>
        )}

        {state === 'verified' && (
          <div style={{ textAlign: 'center', padding: '16px 0' }}>
            <div style={{ fontSize: '32px', marginBottom: '12px' }}>✅</div>
            <h2 style={{ fontSize: '18px', fontWeight: '800', marginBottom: '8px' }}>Email verified</h2>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '20px' }}>
              Your account is active. You can now sign in.
            </p>
            <Link href="/login" className="cs-button button-primary button-wide">
              Proceed to Sign In
            </Link>
          </div>
        )}

        {(state === 'failed' || state === 'no-token') && (
          <div>
            <div className="cs-banner cs-banner-warning" role="alert" style={{ borderRadius: '6px', marginBottom: '16px' }}>
              <span>
                {state === 'failed'
                  ? 'This verification link is invalid or has expired. You can request a new one below.'
                  : 'Enter your institutional email to receive a new verification link.'}
              </span>
            </div>

            {error && (
              <div className="cs-banner cs-banner-error" role="alert" style={{ borderRadius: '6px', marginBottom: '16px' }}>
                <span>{error}</span>
              </div>
            )}

            {resendDone ? (
              <div style={{ textAlign: 'center', padding: '16px 0' }}>
                <div style={{ fontSize: '32px', marginBottom: '12px' }}>✉️</div>
                <h2 style={{ fontSize: '18px', fontWeight: '800', marginBottom: '8px' }}>Check your email</h2>
                <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '16px' }}>
                  If an unverified account exists for that address, a new verification link has been sent.
                </p>
                <Link href="/login" className="cs-button button-primary button-wide">
                  Back to Sign In
                </Link>
                <MailpitHint />
              </div>
            ) : (
              <form onSubmit={handleResend}>
                <Input
                  id="verify-resend-email"
                  type="email"
                  label="Institutional Email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="faculty@university.edu"
                  required
                  disabled={resendBusy}
                />
                <Button type="submit" variant="primary" className="button-wide" loading={resendBusy}>
                  Send a new verification link
                </Button>
              </form>
            )}
          </div>
        )}
      </div>
    </AuthShell>
  );
}

export default function VerifyEmailPage() {
  return (
    <Suspense fallback={<div className="empty-state" style={{ minHeight: '60vh', display: 'flex', alignItems: 'center', justifyContent: 'center' }}><div className="spinner" style={{ width: 28, height: 28, margin: '0 auto 12px' }} /><p>Loading…</p></div>}>
      <VerifyEmailContent />
    </Suspense>
  );
}
