'use client';

import React, { useState } from 'react';
import Link from 'next/link';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { Input, Select } from '@/components/ui/FormControls';
import { PasswordInput } from '@/components/ui/PasswordInput';
import { Stepper } from '@/components/ui/NavigationAndFeedback';
import { api } from '@/lib/api';
import { MailpitHint } from '@/components/auth/MailpitHint';
import { CheckIcon } from '@/components/ui/Icons';
import { useI18n } from '@/lib/i18n';

export default function SignupPage() {
  const { t } = useI18n();
  const [step, setStep] = useState(0);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  // Form State — only the fields the backend accepts are collected.
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [institution, setInstitution] = useState('');
  const [campusType, setCampusType] = useState('college');
  const [city, setCity] = useState('');
  const [state, setState] = useState('');

  const steps = [
    { id: 'account', label: t('signupStepAccount') },
    { id: 'institution', label: t('signupStepInstitution') },
    { id: 'access', label: t('signupStepAccess') },
    { id: 'pilot', label: t('signupStepPilot') },
    { id: 'verify', label: t('signupStepVerify') },
  ];

  async function handleFinalSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      // Role and plan steps are kept as wizard visuals; the B1c signup endpoint
      // creates an institution + its first INSTITUTION_ADMIN only.
      await api.signup(institution.trim(), name.trim(), email.trim(), password, {
        institutionType: campusType === 'university' ? 'college' : campusType,
        city: city.trim() || undefined,
        state: state.trim() || undefined,
      });
      setStep(4);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : t('signupFailed'));
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthShell
      badge={t('signupBadge')}
      title={t('signupTitle')}
      subtitle={t('signupSubtitle')}
      footerLink={{
        text: t('signupAlreadyAccount'),
        href: '/login',
        actionText: t('signInButton'),
      }}
    >
      <div style={{ marginBottom: '20px' }}>
        <Stepper steps={steps} currentStep={step} />
      </div>

      {error && (
        <div className="cs-banner cs-banner-error" role="alert" style={{ borderRadius: '6px', marginBottom: '16px' }}>
          <span>{error}</span>
        </div>
      )}

      <MailpitHint />

      <div style={{ marginTop: '20px' }}>
        {step === 0 && (
          <form onSubmit={(e) => { e.preventDefault(); setStep(1); }}>
            <Input
              id="signup-name"
              label={t('signupFullName')}
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder={t('signupNamePlaceholder')}
              required
            />
            <Input
              id="signup-email"
              type="email"
              label={t('signupInstitutionalEmail')}
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder={t('signupEmailPlaceholder')}
              hint={t('signupEmailHint')}
              required
            />
            <PasswordInput
              id="signup-password"
              label={t('signupCreatePassword')}
              value={password}
              onChange={setPassword}
              autoComplete="new-password"
              showStrength
              required
            />
            <PasswordInput
              id="signup-confirm"
              label={t('signupConfirmPassword')}
              value={confirmPassword}
              onChange={setConfirmPassword}
              autoComplete="new-password"
              confirmValue={password}
              required
            />
            <Button type="submit" variant="primary" className="button-wide" disabled={!name || !email || !password || password !== confirmPassword}>
              {t('signupNextInstitution')}
            </Button>
          </form>
        )}

        {step === 1 && (
          <form onSubmit={(e) => { e.preventDefault(); setStep(2); }}>
            <Input
              id="signup-inst"
              label={t('signupInstitutionName')}
              value={institution}
              onChange={(e) => setInstitution(e.target.value)}
              placeholder={t('signupInstitutionPlaceholder')}
              required
            />
            <Select
              id="signup-campus-type"
              label={t('signupCampusCategory')}
              value={campusType}
              onChange={(e) => setCampusType(e.target.value)}
              options={[
                { value: 'university', label: t('signupCampusUniversity') },
                { value: 'college', label: t('signupCampusCollege') },
                { value: 'school', label: t('signupCampusSchool') },
                { value: 'coaching', label: t('signupCampusCoaching') },
              ]}
            />
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }}>
              <Input
                id="signup-city"
                label={t('signupCity')}
                value={city}
                onChange={(e) => setCity(e.target.value)}
                placeholder={t('signupCityPlaceholder')}
              />
              <Input
                id="signup-state"
                label={t('signupState')}
                value={state}
                onChange={(e) => setState(e.target.value)}
                placeholder={t('signupStatePlaceholder')}
              />
            </div>
            <div style={{ display: 'flex', gap: '10px', marginTop: '16px' }}>
              <Button type="button" variant="outline" onClick={() => setStep(0)}>
                {t('signupBack')}
              </Button>
              <Button type="submit" variant="primary" style={{ flex: 1 }} disabled={!institution.trim()}>
                {t('signupNextAccess')}
              </Button>
            </div>
          </form>
        )}

        {step === 2 && (
          <form onSubmit={(e) => { e.preventDefault(); setStep(3); }}>
            <div className="section-card" style={{ marginBottom: '8px' }}>
              <h3 style={{ marginTop: 0 }}>{t('signupWhoSigns')}</h3>
              <p style={{ fontSize: '13px', color: 'var(--text-muted)' }}>
                {t('signupWhoP1a')} <strong>{t('signupWhoP1b')}</strong> {t('signupWhoP1c')}{' '}
                <strong>{t('signupWhoP1d')}</strong>{t('signupWhoP1e')}
              </p>
              <p style={{ fontSize: '13px', color: 'var(--text-muted)' }}>
                {t('signupWhoP2a')} <strong>{t('signupWhoP2b')}</strong> {t('signupWhoP2c')}
              </p>
              <p style={{ fontSize: '13px', color: 'var(--text-muted)' }}>
                {t('signupWhoP3a')}{' '}
                <Link href="/join-institution">{t('signupWhoP3b')}</Link> {t('signupWhoP3c')}
              </p>
            </div>
            <div style={{ display: 'flex', gap: '10px', marginTop: '16px' }}>
              <Button type="button" variant="outline" onClick={() => setStep(1)}>
                {t('signupBack')}
              </Button>
              <Button type="submit" variant="primary" style={{ flex: 1 }}>
                {t('signupNextPilot')}
              </Button>
            </div>
          </form>
        )}

        {step === 3 && (
          <form onSubmit={handleFinalSubmit}>
            <div className="section-card" style={{ marginBottom: '8px' }}>
              <h3 style={{ marginTop: 0 }}>{t('signupPilotTitle')}</h3>
              <ul style={{ fontSize: '13px', color: 'var(--text-muted)', paddingLeft: '20px' }}>
                <li>{t('signupPilotItem1')}</li>
                <li>{t('signupPilotItem2')}</li>
                <li>{t('signupPilotItem3')}</li>
                <li>{t('signupPilotItem4a')} <strong>{t('signupPilotItem4b')}</strong> {t('signupPilotItem4c')}{' '}
                  <Link href="/pricing">{t('signupPilotItem4d')}</Link>.</li>
              </ul>
            </div>
            <div style={{ display: 'flex', gap: '10px', marginTop: '20px' }}>
              <Button type="button" variant="outline" onClick={() => setStep(2)}>
                {t('signupBack')}
              </Button>
              <Button type="submit" variant="primary" style={{ flex: 1 }} loading={busy} disabled={!institution.trim() || !name.trim() || !email.trim() || !password || password !== confirmPassword}>
                {t('signupCreateBtn')}
              </Button>
            </div>
          </form>
        )}

        {step === 4 && (
          <div style={{ textAlign: 'center', padding: '16px 0' }}>
            <div style={{ display: 'inline-flex', padding: 10, borderRadius: 999, background: 'var(--success-bg)', color: 'var(--primary, #047857)', marginBottom: 12 }} aria-hidden="true">
              <CheckIcon size={24} />
            </div>
            <h2 style={{ fontSize: '18px', fontWeight: '800', marginBottom: '8px' }}>{t('signupCheckEmail')}</h2>
            <p style={{ fontSize: '13px', color: 'var(--text-muted)', marginBottom: '16px' }}>
              {t('signupVerifySent', { email })}
            </p>
            <div style={{ backgroundColor: 'var(--surface-raised)', padding: '14px', borderRadius: 'var(--radius-sm)', textAlign: 'left', fontSize: '13px', marginBottom: '20px' }}>
              <div><strong>{t('signupSummaryName')}:</strong> {name || '—'}</div>
              <div><strong>{t('signupSummaryEmail')}:</strong> {email || '—'}</div>
              <div><strong>{t('signupSummaryInstitution')}:</strong> {institution || '—'}</div>
            </div>
            <Link href="/login" className="cs-button button-primary button-wide">
              {t('signupProceed')}
            </Link>
            <MailpitHint />
          </div>
        )}
      </div>
    </AuthShell>
  );
}
