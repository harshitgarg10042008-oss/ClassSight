'use client';

import React, { useEffect, useState } from 'react';
import Link from 'next/link';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { OtpInput } from '@/components/ui/OtpInput';
import { ApiClient } from '@/lib/api';
import { useI18n } from '@/lib/i18n';

export default function TwoFactorSetupPage() {
  const { t } = useI18n();
  const [challenge, setChallenge] = useState('');
  const [secret, setSecret] = useState('');
  const [otpauthUri, setOtpauthUri] = useState('');
  const [code, setCode] = useState('');
  const [recoveryCodes, setRecoveryCodes] = useState<string[] | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const saved = sessionStorage.getItem('classsight_2fa_enroll_challenge');
        if (!saved) {
          window.location.replace('/login');
          return;
        }
        setChallenge(saved);
        const setup = await new ApiClient().startTwoFactorSetup(saved);
        if (!cancelled) {
          setSecret(setup.secret);
          setOtpauthUri(setup.otpauthUri);
        }
      } catch (reason) {
        if (!cancelled) {
          setError(reason instanceof Error ? reason.message : t('tfSetupStartError'));
        }
      }
    })();
    return () => { cancelled = true; };
  }, []);

  async function handleConfirm(event: React.FormEvent) {
    event.preventDefault();
    if (!challenge || code.length !== 6) return;
    setBusy(true);
    setError('');
    try {
      const auth = await new ApiClient().confirmTwoFactorSetup(challenge, code);
      if (auth.recoveryCodes?.length) {
        setRecoveryCodes(auth.recoveryCodes);
        try {
          sessionStorage.removeItem('classsight_2fa_enroll_challenge');
          localStorage.setItem('classsight_full_name', auth.fullName || auth.username);
          localStorage.setItem('classsight_role', auth.role);
          localStorage.setItem('classsight_authenticated', 'true');
        } catch { /* optional browser storage */ }
        return;
      }
      window.location.assign(auth.role === 'PLATFORM_OWNER' ? '/owner' : '/app');
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : t('tfVerifyFailed'));
    } finally {
      setBusy(false);
    }
  }

  function finish() {
    // Role is stored during confirm; default to the staff workspace.
    let role = '';
    try { role = localStorage.getItem('classsight_role') || ''; } catch { /* optional */ }
    window.location.assign(role === 'PLATFORM_OWNER' ? '/owner' : '/app');
  }

  if (recoveryCodes) {
    return (
      <AuthShell
        badge={t('tfBadge')}
        title={t('tfSaveCodesTitle')}
        subtitle={t('tfSaveCodesSubtitle')}
      >
        <div className="cs-card" style={{ padding: 20, marginBottom: 16 }}>
          <ul style={{ columns: 2, fontFamily: 'monospace', fontSize: 14, lineHeight: 2, margin: 0, paddingLeft: 20 }}>
            {recoveryCodes.map((c) => <li key={c}>{c}</li>)}
          </ul>
        </div>
        <Button variant="primary" className="button-wide" onClick={finish}>
          {t('tfSavedContinue')}
        </Button>
      </AuthShell>
    );
  }

  return (
    <AuthShell
      badge={t('tfBadge')}
      title={t('tfSetupTitle')}
      subtitle={t('tfSetupSubtitle')}
      footerLink={{ text: t('tfNeedHelp'), href: '/contact', actionText: t('tfContactSupport') }}
    >
      {error && <div role="alert" className="cs-banner cs-banner-error" style={{ marginBottom: 16 }}>{error}</div>}
      {secret && (
        <div className="cs-card" style={{ padding: 16, marginBottom: 16, textAlign: 'center' }}>
          <div className="cs-label" style={{ marginBottom: 6 }}>{t('tfManualKey')}</div>
          <code style={{ fontSize: 18, letterSpacing: 2, wordBreak: 'break-all' }}>{secret}</code>
          <div style={{ marginTop: 10, fontSize: 12, color: 'var(--text-muted)', wordBreak: 'break-all' }}>
            {otpauthUri}
          </div>
        </div>
      )}
      {!secret && !error && <p style={{ textAlign: 'center', color: 'var(--text-muted)' }}>{t('tfPreparing')}</p>}
      <form onSubmit={handleConfirm} style={{ marginTop: 8 }}>
        <div style={{ marginBottom: 20 }}>
          <span className="cs-label" style={{ display: 'block', textAlign: 'center', marginBottom: 8 }}>
            {t('tfAppCodeLabel')}
          </span>
          <OtpInput value={code} onChange={setCode} disabled={busy || !secret} />
        </div>
        <Button type="submit" variant="primary" className="button-wide" loading={busy}
          disabled={!challenge || !secret || code.length !== 6}>
          {t('tfVerifyEnable')}
        </Button>
      </form>
      <p style={{ marginTop: 18, textAlign: 'center', fontSize: 12, color: 'var(--text-muted)' }}>
        <Link href="/login">{t('tfReturnLogin')}</Link>
      </p>
    </AuthShell>
  );
}
