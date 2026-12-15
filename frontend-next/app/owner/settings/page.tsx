'use client';

import React, { Suspense, useCallback, useEffect, useState } from 'react';
import { useSearchParams } from 'next/navigation';
import {
  api,
  type AuthSessionInfo,
  type LoginHistoryEntry,
  type OwnerProfileInfo,
} from '@/lib/api';
import { Input, PasswordInput, Switch } from '@/components/ui';
import { useI18n } from '@/lib/i18n';
import { notifyOwnerToast } from '@/components/owner/ownerUi';

type Section = 'profile' | 'password' | 'two-factor' | 'sessions' | 'history' | 'preferences';

function describeAgent(userAgent: string): string {
  if (!userAgent) return 'Browser session';
  const browser = /Edg\//.test(userAgent) ? 'Edge'
    : /Chrome\//.test(userAgent) ? 'Chrome'
    : /Firefox\//.test(userAgent) ? 'Firefox'
    : /Safari\//.test(userAgent) ? 'Safari' : 'Browser';
  const os = /Windows/.test(userAgent) ? 'Windows'
    : /Mac OS/.test(userAgent) ? 'macOS'
    : /Android/.test(userAgent) ? 'Android'
    : /iPhone|iPad/.test(userAgent) ? 'iOS'
    : /Linux/.test(userAgent) ? 'Linux' : '';
  return os ? `${browser} on ${os}` : browser;
}

function OwnerSettingsContent() {
  const { t, lang, switchLang } = useI18n();
  const searchParams = useSearchParams();
  const initialSection = (searchParams.get('section') as Section) || 'profile';
  const [section, setSection] = useState<Section>(
    ['profile', 'password', 'two-factor', 'sessions', 'history', 'preferences'].includes(initialSection)
      ? initialSection
      : 'profile'
  );

  useEffect(() => {
    const param = searchParams.get('section') as Section | null;
    if (param && ['profile', 'password', 'two-factor', 'sessions', 'history', 'preferences'].includes(param)) {
      setSection(param);
    }
  }, [searchParams]);

  const [profile, setProfile] = useState<OwnerProfileInfo | null>(null);
  const [displayName, setDisplayName] = useState('');
  const [profilePassword, setProfilePassword] = useState('');

  const [sessions, setSessions] = useState<AuthSessionInfo[]>([]);
  const [historyItems, setHistoryItems] = useState<LoginHistoryEntry[]>([]);
  const [failedAttempts, setFailedAttempts] = useState(0);
  const [factor, setFactor] = useState<{ enabled: boolean; required?: boolean } | null>(null);

  const [pwCurrent, setPwCurrent] = useState('');
  const [pwNew, setPwNew] = useState('');
  const [pwConfirm, setPwConfirm] = useState('');

  // Re-auth for regenerating recovery codes or starting TOTP re-enrol
  const [regenPassword, setRegenPassword] = useState('');
  const [regenCode, setRegenCode] = useState('');
  const [reenrollPassword, setReenrollPassword] = useState('');
  const [reenrollCode, setReenrollCode] = useState('');
  const [newTotpCode, setNewTotpCode] = useState('');
  const [enrollment, setEnrollment] = useState<{ secret: string; otpauthUri: string; isReenroll: boolean } | null>(null);
  const [recoveryCodes, setRecoveryCodes] = useState<string[]>([]);

  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [busy, setBusy] = useState(false);
  const [darkTheme, setDarkTheme] = useState(false);

  const loadAll = useCallback(async () => {
    try {
      const [p, s, f, h] = await Promise.all([
        api.ownerSettingsProfile(),
        api.ownerListSessions(),
        api.ownerTwoFactorStatus(),
        api.ownerLoginHistory(),
      ]);
      setProfile(p);
      setDisplayName(p.fullName || '');
      setSessions(s);
      setFactor(f);
      setHistoryItems(h.items || []);
      setFailedAttempts(h.failedAttempts || 0);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : t('ocLoadFail'));
    }
  }, [t]);

  useEffect(() => {
    setDarkTheme(document.documentElement.classList.contains('dark'));
    void loadAll();
  }, [loadAll]);

  function showOk(msg: string) {
    setError('');
    setMessage(msg);
    notifyOwnerToast(msg, 'ok');
  }

  function showErr(msg: string) {
    setMessage('');
    setError(msg);
    notifyOwnerToast(msg, 'error');
  }

  async function saveProfile(event: React.FormEvent) {
    event.preventDefault();
    setBusy(true);
    try {
      const updated = await api.ownerUpdateProfile(displayName, profilePassword);
      setProfile(updated);
      setProfilePassword('');
      try { localStorage.setItem('classsight_full_name', updated.fullName || ''); } catch {}
      showOk(t('ocSetProfileSaved'));
    } catch (reason) {
      showErr(reason instanceof Error ? reason.message : t('ocLoadFail'));
    } finally {
      setBusy(false);
    }
  }

  async function changePassword(event: React.FormEvent) {
    event.preventDefault();
    if (pwNew !== pwConfirm) {
      showErr(t('ocSetPwMismatch'));
      return;
    }
    setBusy(true);
    try {
      await api.ownerChangePassword(pwCurrent, pwNew);
      setPwCurrent('');
      setPwNew('');
      setPwConfirm('');
      showOk(t('ocSetPwSuccess'));
      setSessions(await api.ownerListSessions());
    } catch (reason) {
      showErr(reason instanceof Error ? reason.message : t('ocLoadFail'));
    } finally {
      setBusy(false);
    }
  }

  async function regenerateRecoveryCodes(event: React.FormEvent) {
    event.preventDefault();
    setBusy(true);
    try {
      const res = await api.ownerRegenerateRecoveryCodes(regenPassword, regenCode);
      setRecoveryCodes(res.recoveryCodes);
      setRegenPassword('');
      setRegenCode('');
      showOk(t('ocSet2faRegenSuccess'));
    } catch (reason) {
      showErr(reason instanceof Error ? reason.message : t('ocLoadFail'));
    } finally {
      setBusy(false);
    }
  }

  async function startInitialTotp() {
    setBusy(true);
    try {
      const res = await api.startTwoFactorEnrollment();
      setEnrollment({ ...res, isReenroll: false });
      setRecoveryCodes([]);
    } catch (reason) {
      showErr(reason instanceof Error ? reason.message : t('ocLoadFail'));
    } finally {
      setBusy(false);
    }
  }

  async function startReEnrollTotp(event: React.FormEvent) {
    event.preventDefault();
    setBusy(true);
    try {
      const res = await api.ownerStartTotpReEnroll(reenrollPassword, reenrollCode);
      setEnrollment({ ...res, isReenroll: true });
      setReenrollPassword('');
      setReenrollCode('');
      setRecoveryCodes([]);
    } catch (reason) {
      showErr(reason instanceof Error ? reason.message : t('ocLoadFail'));
    } finally {
      setBusy(false);
    }
  }

  async function confirmTotp(event: React.FormEvent) {
    event.preventDefault();
    setBusy(true);
    try {
      const result = enrollment?.isReenroll
        ? await api.ownerConfirmTotpReEnroll(newTotpCode)
        : await api.confirmTwoFactorEnrollment(newTotpCode);
      setEnrollment(null);
      setNewTotpCode('');
      setRecoveryCodes(result.recoveryCodes);
      setFactor({ enabled: true });
      showOk(t('ocSet2faReenrollSuccess'));
    } catch (reason) {
      showErr(reason instanceof Error ? reason.message : t('ocLoadFail'));
    } finally {
      setBusy(false);
    }
  }

  async function revokeSession(familyId: string) {
    setBusy(true);
    try {
      await api.ownerRevokeSession(familyId);
      setSessions((items) => items.filter((item) => item.familyId !== familyId));
      showOk(t('ocSetSessionsRevoked'));
    } catch (reason) {
      showErr(reason instanceof Error ? reason.message : t('ocLoadFail'));
    } finally {
      setBusy(false);
    }
  }

  async function signOutElsewhere() {
    setBusy(true);
    try {
      await api.ownerRevokeOtherSessions();
      setSessions((items) => items.filter((item) => item.current));
      showOk(t('ocSetSessionsOthersRevoked'));
    } catch (reason) {
      showErr(reason instanceof Error ? reason.message : t('ocLoadFail'));
    } finally {
      setBusy(false);
    }
  }

  const sections: { id: Section; label: string }[] = [
    { id: 'profile', label: t('ocSetSecProfile') },
    { id: 'password', label: t('ocSetSecPassword') },
    { id: 'two-factor', label: t('ocSetSecTwoFactor') },
    { id: 'sessions', label: t('ocSetSecSessions') },
    { id: 'history', label: t('ocSetSecHistory') },
    { id: 'preferences', label: t('ocSetSecPreferences') },
  ];

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <h1>{t('ocNavSettings')}</h1>
          <p className="oc-sub">{t('ocSettingsSub')}</p>
        </div>
      </header>

      <div className="oc-settings-layout">
        <nav className="oc-settings-list" aria-label={t('ocNavSettings')}>
          {sections.map((item) => (
            <button
              key={item.id}
              type="button"
              className={section === item.id ? 'is-active' : ''}
              aria-current={section === item.id ? 'page' : undefined}
              onClick={() => { setSection(item.id); setError(''); setMessage(''); }}
            >
              {item.label}
            </button>
          ))}
        </nav>

        <section className="oc-settings-panel">
          {error && <div role="alert" className="oc-banner oc-banner-error">{error}</div>}
          {message && <div role="status" className="oc-banner oc-banner-success">{message}</div>}

          {section === 'profile' && (
            <form onSubmit={saveProfile} style={{ display: 'grid', gap: 12, maxWidth: 560 }}>
              <h2>{t('ocSetSecProfile')}</h2>
              <Input
                id="owner-profile-name"
                label={t('ocSetDisplayName')}
                value={displayName}
                onChange={(e) => setDisplayName(e.target.value)}
                required
              />
              <Input
                id="owner-profile-email"
                label={t('ocSetOwnerEmail')}
                value={profile?.email || ''}
                readOnly
              />
              <Input
                id="owner-profile-role"
                label={t('ocSetRole')}
                value={profile?.roleLabel || t('ocSetRoleOwner')}
                readOnly
              />
              <PasswordInput
                id="owner-profile-pw"
                label={t('ocSetCurrentPw')}
                value={profilePassword}
                onChange={setProfilePassword}
                autoComplete="current-password"
                required
              />
              <div>
                <button type="submit" className="oc-button" disabled={busy || !displayName.trim() || !profilePassword}>
                  {t('ocSetSaveProfile')}
                </button>
              </div>
            </form>
          )}

          {section === 'password' && (
            <form onSubmit={changePassword} style={{ maxWidth: 560, display: 'grid', gap: 12 }}>
              <h2>{t('ocSetSecPassword')}</h2>
              <PasswordInput
                id="owner-pw-current"
                label={t('ocSetCurrentPw')}
                value={pwCurrent}
                onChange={setPwCurrent}
                autoComplete="current-password"
                required
              />
              <PasswordInput
                id="owner-pw-new"
                label={t('ocSetNewPw')}
                value={pwNew}
                onChange={setPwNew}
                autoComplete="new-password"
                required
                showStrength
              />
              <PasswordInput
                id="owner-pw-confirm"
                label={t('ocSetConfirmPw')}
                value={pwConfirm}
                onChange={setPwConfirm}
                autoComplete="new-password"
                required
                confirmValue={pwNew}
              />
              <div>
                <button type="submit" className="oc-button" disabled={busy}>
                  {t('ocSetChangePwBtn')}
                </button>
              </div>
            </form>
          )}

          {section === 'two-factor' && (
            <div style={{ maxWidth: 640, display: 'grid', gap: 20 }}>
              <div>
                <h2>{t('ocSet2faTitle')}</h2>
                <p>{factor?.enabled ? t('ocSet2faEnabled') : t('ocSet2faDisabled')}</p>
                {!factor?.enabled && !enrollment && (
                  <button type="button" className="oc-button" onClick={startInitialTotp} disabled={busy}>
                    {t('ocSet2faSetupBtn')}
                  </button>
                )}
              </div>

              {enrollment && (
                <form onSubmit={confirmTotp} style={{ display: 'grid', gap: 12, padding: 14, border: '1px solid var(--line)', borderRadius: 10 }}>
                  <code style={{ overflowWrap: 'anywhere', padding: 8, background: 'var(--surface-raised)', borderRadius: 6 }}>{enrollment.secret}</code>
                  <details>
                    <summary>otpauth URI</summary>
                    <code style={{ overflowWrap: 'anywhere', fontSize: 12 }}>{enrollment.otpauthUri}</code>
                  </details>
                  <Input
                    id="owner-totp-confirm-code"
                    label={t('ocSet2faCodeLabel')}
                    value={newTotpCode}
                    onChange={(event) => setNewTotpCode(event.target.value)}
                    inputMode="numeric"
                    maxLength={6}
                    required
                  />
                  <div style={{ display: 'flex', gap: 8 }}>
                    <button type="submit" className="oc-button" disabled={busy || newTotpCode.length !== 6}>
                      {enrollment.isReenroll ? t('ocSet2faReenrollConfirmBtn') : t('ocSet2faVerifyEnableBtn')}
                    </button>
                    <button type="button" className="oc-link" onClick={() => setEnrollment(null)}>
                      {t('commonCancel')}
                    </button>
                  </div>
                </form>
              )}

              {recoveryCodes.length > 0 && (
                <div style={{ padding: 16, border: '1px solid var(--line)', borderRadius: 10, background: 'var(--surface-raised)' }}>
                  <h3 style={{ marginTop: 0 }}>{t('ocSet2faRecoveryHeading')}</h3>
                  <ul style={{ columns: 2, listStyle: 'none', padding: 0, margin: '8px 0 14px', gap: 8 }}>
                    {recoveryCodes.map((code) => <li key={code} style={{ marginBottom: 4 }}><code>{code}</code></li>)}
                  </ul>
                  <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
                    <button
                      type="button"
                      className="oc-button"
                      onClick={() => {
                        navigator.clipboard?.writeText(recoveryCodes.join('\n'));
                        notifyOwnerToast(t('ocSet2faCopiedCodes'));
                      }}
                    >
                      {t('ocSet2faCopyCodes')}
                    </button>
                    <button
                      type="button"
                      className="oc-button"
                      onClick={() => {
                        const blob = new Blob([recoveryCodes.join('\n')], { type: 'text/plain' });
                        const link = document.createElement('a');
                        link.href = URL.createObjectURL(blob);
                        link.download = 'classsight-owner-recovery-codes.txt';
                        link.click();
                        URL.revokeObjectURL(link.href);
                      }}
                    >
                      {t('ocSet2faDownloadCodes')}
                    </button>
                  </div>
                </div>
              )}

              {factor?.enabled && (
                <>
                  <form onSubmit={regenerateRecoveryCodes} style={{ display: 'grid', gap: 10, paddingTop: 14, borderTop: '1px solid var(--line)' }}>
                    <h3 style={{ margin: 0 }}>{t('ocSet2faRegenTitle')}</h3>
                    <p className="oc-muted" style={{ margin: 0 }}>{t('ocSet2faRegenHint')}</p>
                    <PasswordInput
                      id="owner-regen-pw"
                      label={t('ocSetCurrentPw')}
                      value={regenPassword}
                      onChange={setRegenPassword}
                      autoComplete="current-password"
                      required
                    />
                    <Input
                      id="owner-regen-code"
                      label={t('ocSet2faCodeLabel')}
                      value={regenCode}
                      onChange={(e) => setRegenCode(e.target.value)}
                      inputMode="numeric"
                      maxLength={6}
                      required
                    />
                    <div>
                      <button type="submit" className="oc-button" disabled={busy || !regenPassword || regenCode.length !== 6}>
                        {t('ocSet2faRegenBtn')}
                      </button>
                    </div>
                  </form>

                  <form onSubmit={startReEnrollTotp} style={{ display: 'grid', gap: 10, paddingTop: 14, borderTop: '1px solid var(--line)' }}>
                    <h3 style={{ margin: 0 }}>{t('ocSet2faReenrollTitle')}</h3>
                    <p className="oc-muted" style={{ margin: 0 }}>{t('ocSet2faReenrollHint')}</p>
                    <PasswordInput
                      id="owner-reenroll-pw"
                      label={t('ocSetCurrentPw')}
                      value={reenrollPassword}
                      onChange={setReenrollPassword}
                      autoComplete="current-password"
                      required
                    />
                    <Input
                      id="owner-reenroll-code"
                      label={t('ocSet2faCodeLabel')}
                      value={reenrollCode}
                      onChange={(e) => setReenrollCode(e.target.value)}
                      inputMode="numeric"
                      maxLength={6}
                      required
                    />
                    <div>
                      <button type="submit" className="oc-button" disabled={busy || !reenrollPassword || reenrollCode.length !== 6}>
                        {t('ocSet2faReenrollBtn')}
                      </button>
                    </div>
                  </form>
                </>
              )}
            </div>
          )}

          {section === 'sessions' && (
            <div>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 12, flexWrap: 'wrap', marginBottom: 12 }}>
                <h2 style={{ margin: 0 }}>{t('ocSetSecSessions')}</h2>
                <button type="button" className="oc-button" onClick={signOutElsewhere} disabled={busy}>
                  {t('ocSetSessionsSignOutOthers')}
                </button>
              </div>
              <ul className="oc-list">
                {sessions.map((item) => (
                  <li key={item.familyId}>
                    <div>
                      <strong>{describeAgent(item.userAgent)}</strong>
                      <span className="oc-muted"> · {item.ip || '—'} · {new Date(item.issuedAt).toLocaleString()}</span>
                    </div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                      {item.current && <span className="oc-chip oc-chip-ok">{t('ocSetSessionsCurrent')}</span>}
                      <button
                        type="button"
                        className="oc-link"
                        onClick={() => revokeSession(item.familyId)}
                        disabled={busy || item.current}
                      >
                        {t('ocSetSessionsRevoke')}
                      </button>
                    </div>
                  </li>
                ))}
                {sessions.length === 0 && <li className="oc-muted">{t('ocSetSessionsEmpty')}</li>}
              </ul>
            </div>
          )}

          {section === 'history' && (
            <div>
              <h2>{t('ocSetSecHistory')}</h2>
              <p className="oc-muted">{t('ocSetHistoryNote')}</p>
              <div className="oc-banner" style={{ border: '1px solid var(--line)', marginBottom: 12 }}>
                <strong>{t('ocSetHistoryFailedCount', { count: failedAttempts })}</strong>
              </div>
              <ul className="oc-list">
                {historyItems.slice(0, 20).map((item) => (
                  <li key={item.id}>
                    <div>
                      <strong>{describeAgent(item.userAgent)}</strong>
                      <span className="oc-muted"> · {item.maskedIp} · {item.createdAt ? new Date(item.createdAt).toLocaleString() : '—'}</span>
                    </div>
                    <span className="oc-chip oc-chip-ok">{t('ocSetHistorySignedIn')}</span>
                  </li>
                ))}
                {historyItems.length === 0 && <li className="oc-muted">{t('ocSetHistoryEmpty')}</li>}
              </ul>
            </div>
          )}

          {section === 'preferences' && (
            <div style={{ maxWidth: 560, display: 'grid', gap: 16 }}>
              <h2>{t('ocSetSecPreferences')}</h2>
              <label style={{ display: 'grid', gap: 6 }}>
                <span className="cs-label">{t('ocSetPrefLang')}</span>
                <select
                  className="oc-input"
                  value={lang}
                  onChange={(event) => {
                    const next = event.target.value as 'en' | 'hi';
                    switchLang(next);
                    showOk(t('ocSetPrefSaved'));
                  }}
                >
                  <option value="en">English</option>
                  <option value="hi">हिन्दी (Hindi)</option>
                </select>
              </label>
              <Switch
                id="owner-pref-theme"
                label={t('ocSetPrefTheme')}
                checked={darkTheme}
                onChange={(event) => {
                  const next = event.target.checked;
                  setDarkTheme(next);
                  document.documentElement.classList.toggle('dark', next);
                  document.documentElement.setAttribute('data-theme', next ? 'dark' : 'light');
                  localStorage.setItem('classsight-theme', next ? 'dark' : 'light');
                  showOk(t('ocSetPrefSaved'));
                }}
              />
            </div>
          )}
        </section>
      </div>
    </div>
  );
}

export default function OwnerSettingsPage() {
  return (
    <Suspense fallback={<div className="oc-loading" role="status">Loading…</div>}>
      <OwnerSettingsContent />
    </Suspense>
  );
}
