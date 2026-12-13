'use client';

import React, { FormEvent, useEffect, useState } from 'react';
import Link from 'next/link';
import { AuthShell } from '@/components/shell/AuthShell';
import { PasswordInput } from '@/components/ui/PasswordInput';
import { Button } from '@/components/ui/Button';
import { ApiClient } from '@/lib/api';

export default function ChangePasswordPage() {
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
      setError('Sign-in challenge could not be read. Return to the login page and try again.');
    }
  }, []);

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setError('');
    if (newPassword !== confirmPassword) {
      setError('New passwords do not match.');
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
      setError(reason instanceof Error ? reason.message : 'Password change failed. Try again.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <AuthShell
      badge="Account Security"
      title="Choose a new password"
      subtitle="For security, you must replace the temporary password before continuing."
      footerLink={{ text: 'Need help?', href: '/contact', actionText: 'Contact support' }}
    >
      {error && <div role="alert" className="cs-banner cs-banner-error" style={{ marginBottom: 16 }}>{error}</div>}
      <form onSubmit={handleSubmit} noValidate>
        <PasswordInput
          id="current-password"
          label="Temporary password"
          value={currentPassword}
          onChange={setCurrentPassword}
          autoComplete="current-password"
          required
          placeholder="Enter the password you just used"
          disabled={busy}
        />
        <PasswordInput
          id="new-password"
          label="New password"
          value={newPassword}
          onChange={setNewPassword}
          autoComplete="new-password"
          required
          placeholder="At least 10 characters"
          disabled={busy}
        />
        <PasswordInput
          id="confirm-password"
          label="Confirm new password"
          value={confirmPassword}
          onChange={setConfirmPassword}
          autoComplete="new-password"
          required
          placeholder="Repeat the new password"
          disabled={busy}
        />
        <Button type="submit" variant="primary" className="button-wide" loading={busy}
          disabled={!challenge || !currentPassword || !newPassword || !confirmPassword}>
          Set password &amp; continue
        </Button>
      </form>
      <p style={{ marginTop: 18, textAlign: 'center', fontSize: 12, color: 'var(--text-muted)' }}>
        <Link href="/login">Return to sign in</Link>
      </p>
    </AuthShell>
  );
}
