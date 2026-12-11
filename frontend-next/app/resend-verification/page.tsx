'use client';

import React, { useState } from 'react';
import Link from 'next/link';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/FormControls';
import { api } from '@/lib/api';
import { MailpitHint } from '@/components/auth/MailpitHint';

export default function ResendVerificationPage() {
  const [email, setEmail] = useState('');
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const [error, setError] = useState('');

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      await api.resendVerification(email.trim());
      setDone(true);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to send the email right now. Please try again later.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthShell
      badge="Identity Verification"
      title="Resend verification email"
      subtitle="Enter your institutional email and we will send a new verification link."
      footerLink={{
        text: 'Already verified?',
        href: '/login',
        actionText: 'Sign In',
      }}
    >
      <MailpitHint />

      <div style={{ marginTop: '20px' }}>
        {done ? (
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
          <form onSubmit={handleSubmit}>
            {error && (
              <div className="cs-banner cs-banner-error" role="alert" style={{ borderRadius: '6px', marginBottom: '16px' }}>
                <span>{error}</span>
              </div>
            )}
            <Input
              id="resend-email"
              type="email"
              label="Institutional Email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="faculty@university.edu"
              required
              disabled={busy}
            />
            <Button type="submit" variant="primary" className="button-wide" loading={busy}>
              Send verification link
            </Button>
          </form>
        )}
      </div>
    </AuthShell>
  );
}
