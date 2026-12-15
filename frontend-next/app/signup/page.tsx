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

export default function SignupPage() {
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
    { id: 'account', label: 'Account' },
    { id: 'institution', label: 'Institution' },
    { id: 'access', label: 'Access' },
    { id: 'pilot', label: 'Free pilot' },
    { id: 'verify', label: 'Complete' },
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
      setError(reason instanceof Error ? reason.message : 'Signup failed. Please try again.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthShell
      centered
      badge="Onboarding Wizard"
      title="Create your institution account"
      subtitle="Set up faculty-in-the-loop classroom attendance for your department."
      footerLink={{
        text: 'Already have an account?',
        href: '/login',
        actionText: 'Sign In',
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
              label="Full Name"
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g. Dr. Rajesh Sharma"
              required
            />
            <Input
              id="signup-email"
              type="email"
              label="Institutional Email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="faculty@university.edu"
              hint="Use your official college or school address"
              required
            />
            <PasswordInput
              id="signup-password"
              label="Create Password"
              value={password}
              onChange={setPassword}
              autoComplete="new-password"
              showStrength
              required
            />
            <PasswordInput
              id="signup-confirm"
              label="Confirm Password"
              value={confirmPassword}
              onChange={setConfirmPassword}
              autoComplete="new-password"
              confirmValue={password}
              required
            />
            <Button type="submit" variant="primary" className="button-wide" disabled={!name || !email || !password || password !== confirmPassword}>
              Next: Institution Details →
            </Button>
          </form>
        )}

        {step === 1 && (
          <form onSubmit={(e) => { e.preventDefault(); setStep(2); }}>
            <Input
              id="signup-inst"
              label="Institution or University Name"
              value={institution}
              onChange={(e) => setInstitution(e.target.value)}
              placeholder="e.g. National Institute of Technology"
              required
            />
            <Select
              id="signup-campus-type"
              label="Campus Category"
              value={campusType}
              onChange={(e) => setCampusType(e.target.value)}
              options={[
                { value: 'university', label: 'University / Autonomous Campus' },
                { value: 'college', label: 'Undergraduate Engineering / Arts College' },
                { value: 'school', label: 'K-12 School (Guardian consent required for minors)' },
                { value: 'coaching', label: 'Competitive Test Prep Institute' },
              ]}
            />
            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }}>
              <Input
                id="signup-city"
                label="City"
                value={city}
                onChange={(e) => setCity(e.target.value)}
                placeholder="e.g. Pune"
              />
              <Input
                id="signup-state"
                label="State"
                value={state}
                onChange={(e) => setState(e.target.value)}
                placeholder="e.g. Maharashtra"
              />
            </div>
            <div style={{ display: 'flex', gap: '10px', marginTop: '16px' }}>
              <Button type="button" variant="outline" onClick={() => setStep(0)}>
                ← Back
              </Button>
              <Button type="submit" variant="primary" style={{ flex: 1 }} disabled={!institution.trim()}>
                Next: Role & Access →
              </Button>
            </div>
          </form>
        )}

        {step === 2 && (
          <form onSubmit={(e) => { e.preventDefault(); setStep(3); }}>
            <div className="section-card" style={{ marginBottom: '8px' }}>
              <h3 style={{ marginTop: 0 }}>Who can sign up here?</h3>
              <p style={{ fontSize: '13px', color: 'var(--text-muted)' }}>
                This form creates a <strong>new college</strong> and makes you its{' '}
                <strong>institution administrator</strong>. That is the only account created
                here — every signup gets its own isolated workspace.
              </p>
              <p style={{ fontSize: '13px', color: 'var(--text-muted)' }}>
                Teachers, students and parents do <strong>not</strong> sign up here. After your
                college is set up, you invite teachers from the admin panel; teachers then add
                students, and parents join through student invite links or a join request that
                you approve.
              </p>
              <p style={{ fontSize: '13px', color: 'var(--text-muted)' }}>
                Already part of a college? Ask your institution admin for an invite, or use{' '}
                <Link href="/join-institution">join a college</Link> instead.
              </p>
            </div>
            <div style={{ display: 'flex', gap: '10px', marginTop: '16px' }}>
              <Button type="button" variant="outline" onClick={() => setStep(1)}>
                ← Back
              </Button>
              <Button type="submit" variant="primary" style={{ flex: 1 }}>
                Next: Free pilot →
              </Button>
            </div>
          </form>
        )}

        {step === 3 && (
          <form onSubmit={handleFinalSubmit}>
            <div className="section-card" style={{ marginBottom: '8px' }}>
              <h3 style={{ marginTop: 0 }}>Start with a free pilot</h3>
              <ul style={{ fontSize: '13px', color: 'var(--text-muted)', paddingLeft: '20px' }}>
                <li>14 days free — 1 class, up to 60 students.</li>
                <li>No card required. We email a verification link; your workspace unlocks after you confirm it.</li>
                <li>After the pilot, a Discovery month bills the highest student count actually used, at the normal band price.</li>
                <li>Choose and pay for Essential, Pro or Advanced any time in <strong>Plan and billing</strong> inside the app — see <Link href="/pricing">plans &amp; pricing</Link>.</li>
              </ul>
            </div>
            <div style={{ display: 'flex', gap: '10px', marginTop: '20px' }}>
              <Button type="button" variant="outline" onClick={() => setStep(2)}>
                ← Back
              </Button>
              <Button type="submit" variant="primary" style={{ flex: 1 }} loading={busy} disabled={!institution.trim() || !name.trim() || !email.trim() || !password || password !== confirmPassword}>
                Create college &amp; start pilot
              </Button>
            </div>
          </form>
        )}

        {step === 4 && (
          <div style={{ textAlign: 'center', padding: '16px 0' }}>
            <div style={{ fontSize: '36px', marginBottom: '12px' }}>📋</div>
            <h2 style={{ fontSize: '18px', fontWeight: '800', marginBottom: '8px' }}>Check your email</h2>
            <p style={{ fontSize: '13px', color: 'var(--text-muted)', marginBottom: '16px' }}>
              {`If this address can be registered, a verification link has been sent to ${email}.`}
            </p>
            <div style={{ backgroundColor: 'var(--surface-raised)', padding: '14px', borderRadius: 'var(--radius-sm)', textAlign: 'left', fontSize: '13px', marginBottom: '20px' }}>
              <div><strong>Name:</strong> {name || '—'}</div>
              <div><strong>Email:</strong> {email || '—'}</div>
              <div><strong>Institution:</strong> {institution || '—'}</div>
            </div>
            <Link href="/login" className="cs-button button-primary button-wide">
              Proceed to Sign In
            </Link>
            <MailpitHint />
          </div>
        )}
      </div>
    </AuthShell>
  );
}
