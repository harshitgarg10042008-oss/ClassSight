'use client';

import React, { FormEvent, useEffect, useState } from 'react';
import Link from 'next/link';
import { AuthShell } from '@/components/shell/AuthShell';
import { PasswordInput } from '@/components/ui/PasswordInput';
import { Button } from '@/components/ui/Button';
import { ApiClient } from '@/lib/api';
import { useI18n } from '@/lib/i18n';

export default function ChangePasswordPage() {
  const { t } = useI18n();
  const [challenge, setChallenge] = useState('');
  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    try {
      const saved = sessionStorage.getItem('classsight_pwd_challenge');
      if (!saved) {
        window.location.replace('/login');
        return;
      }
      setChallenge(saved);
    } catch {
      setError(t('tfChallengeError'));
    }
  }, []);

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setError('');
    if (newPassword !== confirmPassword) {
      setError(t('cpMismatch'));
      return;
    }
    setBusy(true);
    try {
      const auth = await new ApiClient().completePasswordChange(challenge, currentPassword, newPassword);
      try {
        sessionStorage.removeItem('classsight_pwd_challenge');
        localStorage.setItem('classsight_full_name', auth.fullName || auth.username);
        localStorage.setItem('classsight_role', auth.role);
        localStorage.setItem('classsight_authenticated', 'true');
      } catch { /* optional browser storage */ }
      window.location.assign(auth.role === 'PLATFORM_OWNER' ? '/owner' : '/app');
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : t('cpFailed'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthShell
      badge={t('cpBadge')}
      title={t('cpTitle')}
      subtitle={t('cpSubtitle')}
      footerLink={{ text: t('tfNeedHelp'), href: '/contact', actionText: t('tfContactSupport') }}
    >
      {error && <div role="alert" className="cs-banner cs-banner-error" style={{ marginBottom: 16 }}>{error}</div>}
      <form onSubmit={handleSubmit} noValidate>
        <PasswordInput
          id="current-password"
          label={t('cpTempPw')}
          value={currentPassword}
          onChange={setCurrentPassword}
          autoComplete="current-password"
          required
          placeholder={t('cpTempPwPh')}
          disabled={busy}
        />
        <PasswordInput
          id="new-password"
          label={t('cpNewPw')}
          value={newPassword}
          onChange={setNewPassword}
          autoComplete="new-password"
          required
          placeholder={t('cpNewPwPh')}
          disabled={busy}
        />
        <PasswordInput
          id="confirm-password"
          label={t('cpConfirmPw')}
          value={confirmPassword}
          onChange={setConfirmPassword}
          autoComplete="new-password"
          required
          placeholder={t('cpConfirmPh')}
          disabled={busy}
        />
        <Button type="submit" variant="primary" className="button-wide" loading={busy}
          disabled={!challenge || !currentPassword || !newPassword || !confirmPassword}>
          {t('cpSetContinue')}
        </Button>
      </form>
      <p style={{ marginTop: 18, textAlign: 'center', fontSize: 12, color: 'var(--text-muted)' }}>
        <Link href="/login">{t('tfReturnLogin')}</Link>
      </p>
    </AuthShell>
  );
}
