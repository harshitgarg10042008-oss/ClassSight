'use client';

import React, { Suspense, useState } from 'react';
import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { PasswordInput } from '@/components/ui/PasswordInput';
import { api } from '@/lib/api';
import { MailpitHint } from '@/components/auth/MailpitHint';
import { LockIcon } from '@/components/ui/Icons';
import { useI18n } from '@/lib/i18n';

function ResetPasswordContent() {
  const { t } = useI18n();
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
      setError(reason instanceof Error ? reason.message : t('rpUpdateFail'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthShell
      badge={t('rpBadge')}
      title={t('rpTitle')}
      subtitle={t('rpSubtitle')}
      footerLink={{
        text: t('rpReady'),
        href: '/login',
        actionText: t('authBackSignIn'),
      }}
    >
      <MailpitHint />

      <div style={{ marginTop: '20px' }}>
        {done ? (
          <div style={{ textAlign: 'center', padding: '16px 0' }}>
            <div style={{ display: 'inline-flex', padding: 10, borderRadius: 999, background: 'var(--success-bg)', color: 'var(--primary, #047857)', marginBottom: 12 }} aria-hidden="true">
              <LockIcon size={24} />
            </div>
            <h2 style={{ fontSize: '18px', fontWeight: '800', marginBottom: '8px' }}>{t('rpUpdated')}</h2>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '20px' }}>
              {t('rpUpdatedBody')}
            </p>
            <Link href="/login" className="cs-button button-primary button-wide">
              {t('authProceedSignIn')}
            </Link>
          </div>
        ) : !token ? (
          <div style={{ textAlign: 'center', padding: '16px 0' }}>
            <div className="cs-banner cs-banner-warning" role="alert" style={{ borderRadius: '6px', marginBottom: '16px' }}>
              <span>{t('rpInvalidLink')}</span>
            </div>
            <Link href="/forgot-password" className="cs-button button-primary button-wide">
              {t('rpRequestNew')}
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
              label={t('rpNewPassword')}
              value={password}
              onChange={setPassword}
              autoComplete="new-password"
              showStrength
              required
              disabled={busy}
            />
            <PasswordInput
              id="reset-confirm-pw"
              label={t('rpConfirmNew')}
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
              {t('rpUpdate')}
            </Button>
          </form>
        )}
      </div>
    </AuthShell>
  );
}

export default function ResetPasswordPage() {
  const { t } = useI18n();
  return (
    <Suspense fallback={<div className="empty-state" style={{ minHeight: '60vh', display: 'flex', alignItems: 'center', justifyContent: 'center' }}><div className="spinner" style={{ width: 28, height: 28, margin: '0 auto 12px' }} /><p>{t('commonLoading')}</p></div>}>
      <ResetPasswordContent />
    </Suspense>
  );
}
