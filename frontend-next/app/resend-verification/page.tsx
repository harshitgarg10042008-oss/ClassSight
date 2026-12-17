'use client';

import React, { useState } from 'react';
import Link from 'next/link';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/FormControls';
import { MailIcon } from '@/components/ui/Icons';
import { api } from '@/lib/api';
import { MailpitHint } from '@/components/auth/MailpitHint';
import { useI18n } from '@/lib/i18n';

export default function ResendVerificationPage() {
  const { t } = useI18n();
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
      setError(reason instanceof Error ? reason.message : t('authEmailSendFail'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthShell
      badge={t('veBadge')}
      title={t('resendVerification')}
      subtitle={t('rvSubtitle')}
      footerLink={{
        text: t('rvAlreadyVerified'),
        href: '/login',
        actionText: t('signInButton'),
      }}
    >
      <MailpitHint />

      <div style={{ marginTop: '20px' }}>
        {done ? (
          <div style={{ textAlign: 'center', padding: '16px 0' }}>
            <div style={{ color: 'var(--lagoon-600)', marginBottom: '12px', display: 'inline-flex' }}>
              <MailIcon size={32} />
            </div>
            <h2 style={{ fontSize: '18px', fontWeight: '800', marginBottom: '8px' }}>{t('signupCheckEmail')}</h2>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '16px' }}>
              {t('veResendSent')}
            </p>
            <Link href="/login" className="cs-button button-primary button-wide">
              {t('authBackSignIn')}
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
              label={t('signupInstitutionalEmail')}
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder={t('signupEmailPlaceholder')}
              required
              disabled={busy}
            />
            <Button type="submit" variant="primary" className="button-wide" loading={busy}>
              {t('rvSendLink')}
            </Button>
          </form>
        )}
      </div>
    </AuthShell>
  );
}
