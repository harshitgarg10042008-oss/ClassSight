'use client';

import React, { Suspense, useEffect, useRef, useState } from 'react';
import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/FormControls';
import { CheckmarkDraw } from '@/components/ui/MotionPrimitives';
import { MailIcon } from '@/components/ui/Icons';
import { api } from '@/lib/api';
import { MailpitHint } from '@/components/auth/MailpitHint';
import { useI18n } from '@/lib/i18n';

type VerifyState = 'verifying' | 'verified' | 'failed' | 'no-token';

function VerifyEmailContent() {
  const { t } = useI18n();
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
      setError(reason instanceof Error ? reason.message : t('authEmailSendFail'));
    } finally {
      setResendBusy(false);
    }
  }

  return (
    <AuthShell
      badge={t('veBadge')}
      title={t('veTitle')}
      subtitle={t('veSubtitle')}
      footerLink={{
        text: t('veWrongEmail'),
        href: '/resend-verification',
        actionText: t('resendVerification'),
      }}
    >
      <MailpitHint />

      <div style={{ marginTop: '20px' }}>
        {state === 'verifying' && (
          <div style={{ textAlign: 'center', padding: '16px 0' }} role="status">
            <div className="spinner" style={{ width: 28, height: 28, margin: '0 auto 12px' }} />
            <p style={{ fontSize: '14px', color: 'var(--text-muted)' }}>{t('veVerifying')}</p>
          </div>
        )}

        {state === 'verified' && (
          <div style={{ textAlign: 'center', padding: '16px 0' }}>
            <div style={{ color: 'var(--lagoon-600)', marginBottom: '12px', display: 'inline-flex' }}>
              <CheckmarkDraw size={36} />
            </div>
            <h2 style={{ fontSize: '18px', fontWeight: '800', marginBottom: '8px' }}>{t('veVerified')}</h2>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '20px' }}>
              {t('veVerifiedBody')}
            </p>
            <Link href="/login" className="cs-button button-primary button-wide">
              {t('authProceedSignIn')}
            </Link>
          </div>
        )}

        {(state === 'failed' || state === 'no-token') && (
          <div>
            <div className="cs-banner cs-banner-warning" role="alert" style={{ borderRadius: '6px', marginBottom: '16px' }}>
              <span>
                {state === 'failed'
                  ? t('veFailedLink')
                  : t('veNoTokenPrompt')}
              </span>
            </div>

            {error && (
              <div className="cs-banner cs-banner-error" role="alert" style={{ borderRadius: '6px', marginBottom: '16px' }}>
                <span>{error}</span>
              </div>
            )}

            {resendDone ? (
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
              <form onSubmit={handleResend}>
                <Input
                  id="verify-resend-email"
                  type="email"
                  label={t('signupInstitutionalEmail')}
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder={t('signupEmailPlaceholder')}
                  required
                  disabled={resendBusy}
                />
                <Button type="submit" variant="primary" className="button-wide" loading={resendBusy}>
                  {t('veSendLink')}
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
  const { t } = useI18n();
  return (
    <Suspense fallback={<div className="empty-state" style={{ minHeight: '60vh', display: 'flex', alignItems: 'center', justifyContent: 'center' }}><div className="spinner" style={{ width: 28, height: 28, margin: '0 auto 12px' }} /><p>{t('commonLoading')}</p></div>}>
      <VerifyEmailContent />
    </Suspense>
  );
}
