'use client';

import React, { Suspense, useEffect, useState } from 'react';
import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/FormControls';
import { PasswordInput } from '@/components/ui/PasswordInput';
import { CheckmarkDraw } from '@/components/ui/MotionPrimitives';
import { api, type InviteInfo } from '@/lib/api';
import { MailpitHint } from '@/components/auth/MailpitHint';

type InviteState = 'loading' | 'ready' | 'invalid' | 'done';

function AcceptInviteContent() {
  const searchParams = useSearchParams();
  const token = searchParams.get('token') || '';

  const [state, setState] = useState<InviteState>(token ? 'loading' : 'invalid');
  const [info, setInfo] = useState<InviteInfo | null>(null);
  const [name, setName] = useState('');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!token) return;
    let active = true;
    api.getInviteInfo(token)
      .then((data) => { if (active) { setInfo(data); setState('ready'); } })
      .catch(() => { if (active) setState('invalid'); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  async function handleAccept(e: React.FormEvent) {
    e.preventDefault();
    setError('');
    setBusy(true);
    try {
      await api.acceptInvite(token, name.trim(), username.trim(), password);
      setState('done');
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to accept the invitation right now.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthShell
      badge="Workspace Invitation"
      title="Join your institution workspace"
      subtitle="Accept your invitation to create your ClassSight account."
      footerLink={{
        text: 'Already have credentials?',
        href: '/login',
        actionText: 'Sign In',
      }}
    >
      <MailpitHint />

      <div style={{ marginTop: '20px' }}>
        {state === 'loading' && (
          <div style={{ textAlign: 'center', padding: '16px 0' }} role="status">
            <div className="spinner" style={{ width: 28, height: 28, margin: '0 auto 12px' }} />
            <p style={{ fontSize: '14px', color: 'var(--text-muted)' }}>Loading your invitation…</p>
          </div>
        )}

        {state === 'invalid' && (
          <div style={{ textAlign: 'center', padding: '16px 0' }}>
            <div className="cs-banner cs-banner-warning" role="alert" style={{ borderRadius: '6px', marginBottom: '16px' }}>
              <span>This invitation link is invalid or has expired. Ask your administrator to send a new invite.</span>
            </div>
            <Link href="/login" className="cs-button button-primary button-wide">
              Back to Sign In
            </Link>
          </div>
        )}

        {state === 'ready' && info && (
          <>
            <div style={{ backgroundColor: 'var(--surface-raised)', padding: '14px', borderRadius: 'var(--radius-sm)', marginBottom: '16px', fontSize: '13px' }}>
              <div><strong>Institution:</strong> {info.tenantName}</div>
              <div><strong>Role:</strong> {info.role}</div>
              <div><strong>Invited email:</strong> {info.emailMasked}</div>
            </div>

            {error && (
              <div className="cs-banner cs-banner-error" role="alert" style={{ borderRadius: '6px', marginBottom: '16px' }}>
                <span>{error}</span>
              </div>
            )}

            <form onSubmit={handleAccept}>
              <Input
                id="invite-name"
                label="Full Name"
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="Your full name"
                required
                disabled={busy}
              />
              <Input
                id="invite-username"
                label="Username"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                placeholder="e.g. r.sharma"
                hint="Letters, numbers, dots, dashes and underscores"
                required
                disabled={busy}
              />
              <PasswordInput
                id="invite-pw"
                label="Create Your Password"
                value={password}
                onChange={setPassword}
                autoComplete="new-password"
                showStrength
                required
                disabled={busy}
              />
              <PasswordInput
                id="invite-confirm"
                label="Confirm Password"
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
                disabled={!name.trim() || !username.trim() || !password || password !== confirmPassword}
              >
                Accept Invitation &amp; Activate Access
              </Button>
            </form>
          </>
        )}

        {state === 'done' && (
          <div style={{ textAlign: 'center', padding: '16px 0' }}>
            <div style={{ color: 'var(--lagoon-600)', marginBottom: '12px', display: 'inline-flex' }}>
              <CheckmarkDraw size={36} />
            </div>
            <h2 style={{ fontSize: '18px', fontWeight: '800', marginBottom: '8px' }}>Invitation accepted</h2>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '20px' }}>
              Your account is ready. Sign in with the username and password you just created.
            </p>
            <Link href="/login" className="cs-button button-primary button-wide">
              Proceed to Sign In
            </Link>
          </div>
        )}
      </div>
    </AuthShell>
  );
}

export default function AcceptInvitePage() {
  return (
    <Suspense fallback={<div className="empty-state" style={{ minHeight: '60vh', display: 'flex', alignItems: 'center', justifyContent: 'center' }}><div className="spinner" style={{ width: 28, height: 28, margin: '0 auto 12px' }} /><p>Loading…</p></div>}>
      <AcceptInviteContent />
    </Suspense>
  );
}
