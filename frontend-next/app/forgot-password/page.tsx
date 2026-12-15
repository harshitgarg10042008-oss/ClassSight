'use client';

import React, { useState } from 'react';
import Link from 'next/link';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/FormControls';
import { api } from '@/lib/api';
import { MailpitHint } from '@/components/auth/MailpitHint';
import { CheckIcon } from '@/components/ui/Icons';
import { useI18n } from '@/lib/i18n';

export default function ForgotPasswordPage() {
  const { t } = useI18n();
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
      setError(reason instanceof Error ? reason.message : t('authEmailSendFail'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthShell
      badge={t('fpBadge')}
      title={t('fpTitle')}
      subtitle={t('fpSubtitle')}
      footerLink={{
        text: t('fpRemember'),
        href: '/login',
        actionText: t('authBackSignIn'),
      }}
    >
      <MailpitHint />

      <div style={{ marginTop: '20px' }}>
        {submitted ? (
          <div style={{ textAlign: 'center', padding: '16px 0' }}>
            <div style={{ display: 'inline-flex', padding: 10, borderRadius: 999, background: 'var(--success-bg)', color: 'var(--primary, #047857)', marginBottom: 12 }} aria-hidden="true">
              <CheckIcon size={24} />
            </div>
            <h2 style={{ fontSize: '18px', fontWeight: '800', marginBottom: '8px' }}>{t('fpInstructionsSent')}</h2>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '16px' }}>
              {t('fpSentBody')}
            </p>
            <Link href="/login" className="cs-button button-primary button-wide">
              {t('authReturnSignIn')}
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
              label={t('fpOfficialEmail')}
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder={t('signupEmailPlaceholder')}
              required
              disabled={busy}
            />
            <Button type="submit" variant="primary" size="md" className="button-wide" loading={busy}>
              {t('fpSend')}
            </Button>
          </form>
        )}
      </div>
    </AuthShell>
  );
}
