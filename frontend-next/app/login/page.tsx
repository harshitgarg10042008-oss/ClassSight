'use client';

import React, { FormEvent, useEffect, useState } from 'react';
import Link from 'next/link';
import { AuthShell } from '@/components/shell/AuthShell';
import { PasswordInput } from '@/components/ui/PasswordInput';
import { Button } from '@/components/ui/Button';
import { Input, Checkbox } from '@/components/ui/FormControls';
import { ApiClient } from '@/lib/api';
import { useI18n } from '@/lib/i18n';

export default function LoginPage() {
  const { t } = useI18n();
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [remember, setRemember] = useState(false);

  useEffect(() => {
    try {
      const savedUser = localStorage.getItem('classsight_username');
      if (savedUser) {
        setUsername(savedUser);
        setRemember(true);
      }
    } catch {
      /* optional browser storage */
    }
  }, []);

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setError('');
    setBusy(true);

    try {
      if (remember) {
        try {
          localStorage.setItem('classsight_username', username);
        } catch {
          /* optional browser storage */
        }
      } else {
        try {
          localStorage.removeItem('classsight_username');
        } catch {}
      }

      const auth = await new ApiClient().login(username, password);
      if ('challengeToken' in auth) {
        if (auth.status === 'PASSWORD_CHANGE_REQUIRED') {
          try {
            sessionStorage.setItem('classsight_pwd_challenge', auth.challengeToken);
          } catch {
            setError(t('loginChallengeStorageError'));
            return;
          }
          window.location.assign('/change-password');
          return;
        }
        if (auth.status === 'TWO_FACTOR_ENROLL_REQUIRED') {
          try {
            sessionStorage.setItem('classsight_2fa_enroll_challenge', auth.challengeToken);
          } catch {
            setError(t('loginChallengeStorageError'));
            return;
          }
          window.location.assign('/two-factor-setup');
          return;
        }
        try {
          sessionStorage.setItem('classsight_2fa_challenge', auth.challengeToken);
          const nextParam = new URLSearchParams(window.location.search).get('next');
          if (nextParam && nextParam.startsWith('/') && !nextParam.startsWith('//')) {
            sessionStorage.setItem('classsight_2fa_next', nextParam);
          } else {
            sessionStorage.removeItem('classsight_2fa_next');
          }
        } catch {
          setError(t('loginChallengeStorageError'));
          return;
        }
        window.location.assign('/two-factor');
        return;
      }
      try {
        localStorage.setItem('classsight_full_name', auth.fullName || auth.username);
        localStorage.setItem('classsight_role', auth.role);
        localStorage.setItem('classsight_authenticated', 'true');
      } catch {
        /* optional browser storage */
      }
      const nextParam = new URLSearchParams(window.location.search).get('next');
      const fallback = auth.role === 'PLATFORM_OWNER' ? '/owner' : '/app';
      const target = nextParam && nextParam.startsWith('/') && !nextParam.startsWith('//') ? nextParam : fallback;
      window.location.assign(target);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : t('loginFailed'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthShell
      badge={t('authEyebrow')}
      title={t('loginTitle')}
      subtitle={t('loginSubtitle')}
      footerLink={{
        text: t('noAccount'),
        href: "/signup",
        actionText: t('createAccount'),
      }}
    >
      {error && (
        <div
          className="cs-banner cs-banner-error cs-form-shake"
          role="alert"
          aria-live="assertive"
          style={{
            backgroundColor: 'var(--tier-absent-bg)',
            color: 'var(--tier-absent-text)',
            borderRadius: '6px',
            marginBottom: '16px',
            border: '1px solid var(--tier-absent-border)',
          }}
        >
          <span>{error}</span>
        </div>
      )}

      <form onSubmit={handleSubmit} noValidate>
        <Input
          id="login-username"
          label={t('loginUsernameOrEmail')}
          type="text"
          value={username}
          onChange={(e) => setUsername(e.target.value)}
          autoComplete="username"
          required
          placeholder={t('loginUsernamePlaceholder')}
          disabled={busy}
        />

        <PasswordInput
          id="login-password"
          label={t('passwordLabel')}
          value={password}
          onChange={setPassword}
          autoComplete="current-password"
          required
          placeholder={t('loginPasswordPlaceholder')}
          disabled={busy}
        />

        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '20px' }}>
          <Checkbox
            id="remember-user"
            label={t('rememberUsername')}
            hint={t('loginRememberHint')}
            checked={remember}
            onChange={(e) => setRemember(e.target.checked)}
          />
          <Link
            href="/forgot-password"
            className="cs-auth-footer-link"
            style={{ fontSize: '12px' }}
          >
            {t('forgotPassword')}
          </Link>
        </div>

        <Button
          type="submit"
          variant="primary"
          size="md"
          loading={busy}
          className="button-wide"
        >
          {busy ? t('loginVerifying') : t('signInButton')}
        </Button>
      </form>

      <div style={{ marginTop: '20px', textAlign: 'center', fontSize: '12px', color: 'var(--text-muted)' }}>
        <span>{t('loginReviewNote')}</span>
      </div>
      <div style={{ marginTop: '12px', textAlign: 'center', fontSize: '12px' }}>
        <Link href="/join-institution" className="cs-auth-footer-link">
          {t('loginJoinExisting')}
        </Link>
      </div>
    </AuthShell>
  );
}
