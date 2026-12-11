'use client';

import React, { useState } from 'react';
import Link from 'next/link';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/FormControls';
import { api } from '@/lib/api';
import { MailpitHint } from '@/components/auth/MailpitHint';

export default function ForgotPasswordPage() {
  const [email, setEmail] = useState('');
  const [submitted, setSubmitted] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      await api.forgotPassword(email.trim());
      setSubmitted(true);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to send the email right now. Please try again later.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthShell
      badge="Account Recovery"
      title="Reset your password"
      subtitle="Enter your institutional email to receive recovery instructions."
      footerLink={{
        text: 'Remember your password?',
        href: '/login',
        actionText: 'Back to Sign In',
      }}
    >
      <MailpitHint />

      <div style={{ marginTop: '20px' }}>
        {submitted ? (
          <div style={{ textAlign: 'center', padding: '16px 0' }}>
            <div style={{ fontSize: '32px', marginBottom: '12px' }}>✉️</div>
            <h2 style={{ fontSize: '18px', fontWeight: '800', marginBottom: '8px' }}>Instructions sent</h2>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '16px' }}>
              If an account exists for that address, a password reset link has been sent. The link expires after a short time.
            </p>
            <Link href="/login" className="cs-button button-primary button-wide">
              Return to Sign In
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
              id="forgot-email"
              type="email"
              label="Official Institutional Email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="faculty@university.edu"
              required
              disabled={busy}
            />
            <Button type="submit" variant="primary" size="md" className="button-wide" loading={busy}>
              Send Recovery Instructions
            </Button>
          </form>
        )}
      </div>
    </AuthShell>
  );
}
