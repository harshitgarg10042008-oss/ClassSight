'use client';

import React, { Suspense, useState } from 'react';
import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { PasswordInput } from '@/components/ui/PasswordInput';
import { api } from '@/lib/api';
import { MailpitHint } from '@/components/auth/MailpitHint';

function ResetPasswordContent() {
  const searchParams = useSearchParams();
  const token = searchParams.get('token') || '';

  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const [failed, setFailed] = useState(false);
  const [error, setError] = useState('');

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      await api.resetPassword(token, password);
      setDone(true);
    } catch (reason) {
      // Invalid/expired tokens and policy failures both surface as a generic
      // failure here; the link itself is single-use.
      setFailed(true);
      setError(reason instanceof Error ? reason.message : 'Unable to update the password right now.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthShell
      badge="Security Update"
      title="Set a new password"
      subtitle="Ensure your new password meets institutional complexity standards."
      footerLink={{
        text: 'Ready to sign in?',
        href: '/login',
        actionText: 'Back to Sign In',
      }}
    >
      <MailpitHint />

      <div style={{ marginTop: '20px' }}>
        {done ? (
          <div style={{ textAlign: 'center', padding: '16px 0' }}>
            <div style={{ fontSize: '32px', marginBottom: '12px' }}>🔒</div>
            <h2 style={{ fontSize: '18px', fontWeight: '800', marginBottom: '8px' }}>Password updated</h2>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '20px' }}>
              Your password has been changed. Sign in with your new password.
            </p>
            <Link href="/login" className="cs-button button-primary button-wide">
              Proceed to Sign In
            </Link>
          </div>
        ) : !token ? (
          <div style={{ textAlign: 'center', padding: '16px 0' }}>
            <div className="cs-banner cs-banner-warning" role="alert" style={{ borderRadius: '6px', marginBottom: '16px' }}>
              <span>This reset link is invalid or has expired. Request a new one from the sign-in page.</span>
            </div>
            <Link href="/forgot-password" className="cs-button button-primary button-wide">
              Request a new reset link
            </Link>
          </div>
        ) : (
          <form onSubmit={handleSubmit}>
            {failed && error && (
              <div className="cs-banner cs-banner-error" role="alert" style={{ borderRadius: '6px', marginBottom: '16px' }}>
                <span>{error}</span>
              </div>
            )}
            <PasswordInput
              id="reset-pw"
              label="New Password"
              value={password}
              onChange={setPassword}
              autoComplete="new-password"
              showStrength
              required
              disabled={busy}
            />
            <PasswordInput
              id="reset-confirm-pw"
              label="Confirm New Password"
              value={confirmPassword}
              onChange={setConfirmPassword}
              autoComplete="new-password"
              confirmValue={password}
              required
              disabled={busy}
            />
            <Button
              type="submit"
              variant="primary"
              className="button-wide"
              loading={busy}
              disabled={!password || password !== confirmPassword}
            >
              Update Password
            </Button>
          </form>
        )}
      </div>
    </AuthShell>
  );
}

export default function ResetPasswordPage() {
  return (
    <Suspense fallback={<div className="empty-state" style={{ minHeight: '60vh', display: 'flex', alignItems: 'center', justifyContent: 'center' }}><div className="spinner" style={{ width: 28, height: 28, margin: '0 auto 12px' }} /><p>Loading…</p></div>}>
      <ResetPasswordContent />
    </Suspense>
  );
}
