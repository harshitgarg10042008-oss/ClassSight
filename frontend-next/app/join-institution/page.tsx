'use client';

import React, { useState } from 'react';
import Link from 'next/link';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { Input, Select } from '@/components/ui/FormControls';
import { api, type InstitutionLookup } from '@/lib/api';
import { MailpitHint } from '@/components/auth/MailpitHint';
import { CheckIcon } from '@/components/ui/Icons';

export default function JoinInstitutionPage() {
  const [slug, setSlug] = useState('');
  const [institution, setInstitution] = useState<InstitutionLookup | null>(null);
  const [lookupBusy, setLookupBusy] = useState(false);
  const [lookupError, setLookupError] = useState('');

  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [requestedRole, setRequestedRole] = useState('TEACHER');
  const [submitBusy, setSubmitBusy] = useState(false);
  const [done, setDone] = useState(false);
  const [error, setError] = useState('');

  async function handleLookup(e: React.FormEvent) {
    e.preventDefault();
    setLookupError('');
    setLookupBusy(true);
    try {
      const result = await api.lookupInstitution(slug.trim());
      setInstitution(result);
    } catch {
      // Deliberately generic: do not reveal whether the slug exists.
      setInstitution(null);
      setLookupError('We could not find an institution with that code. Check the code with your administrator.');
    } finally {
      setLookupBusy(false);
    }
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (!institution) return;
    setError('');
    setSubmitBusy(true);
    try {
      await api.submitJoinRequest(institution.slug, name.trim(), email.trim(), requestedRole);
      setDone(true);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to send the request right now. Please try again later.');
    } finally {
      setSubmitBusy(false);
    }
  }

  return (
    <AuthShell
      badge="Join an Institution"
      title="Request to join your institution"
      subtitle="Ask an administrator to approve your membership request."
      footerLink={{
        text: 'Have an invite link?',
        href: '/accept-invite',
        actionText: 'Accept invitation',
      }}
    >
      <MailpitHint />

      <div style={{ marginTop: '20px' }}>
        {done ? (
          <div style={{ textAlign: 'center', padding: '16px 0' }}>
            <div style={{ display: 'inline-flex', padding: 10, borderRadius: 999, background: 'var(--success-bg)', color: 'var(--primary, #047857)', marginBottom: 12 }} aria-hidden="true">
              <CheckIcon size={24} />
            </div>
            <h2 style={{ fontSize: '18px', fontWeight: '800', marginBottom: '8px' }}>Request received</h2>
            <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '20px' }}>
              If the institution can accept your request, an administrator will review it and you will receive an email with next steps.
            </p>
            <Link href="/login" className="cs-button button-primary button-wide">
              Back to Sign In
            </Link>
          </div>
        ) : !institution ? (
          <form onSubmit={handleLookup}>
            {lookupError && (
              <div className="cs-banner cs-banner-error" role="alert" style={{ borderRadius: '6px', marginBottom: '16px' }}>
                <span>{lookupError}</span>
              </div>
            )}
            <Input
              id="join-slug"
              label="Institution Code"
              value={slug}
              onChange={(e) => setSlug(e.target.value)}
              placeholder="e.g. greenfield"
              hint="The short code your institution administrator gave you"
              required
              disabled={lookupBusy}
            />
            <Button type="submit" variant="primary" className="button-wide" loading={lookupBusy} disabled={!slug.trim()}>
              Find Institution
            </Button>
          </form>
        ) : (
          <form onSubmit={handleSubmit}>
            <div style={{ backgroundColor: 'var(--surface-raised)', padding: '14px', borderRadius: 'var(--radius-sm)', marginBottom: '16px', fontSize: '13px' }}>
              <div><strong>Institution:</strong> {institution.name}</div>
              <div><strong>Code:</strong> {institution.slug}</div>
            </div>

            {error && (
              <div className="cs-banner cs-banner-error" role="alert" style={{ borderRadius: '6px', marginBottom: '16px' }}>
                <span>{error}</span>
              </div>
            )}

            <Input
              id="join-name"
              label="Full Name"
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="Your full name"
              required
              disabled={submitBusy}
            />
            <Input
              id="join-email"
              type="email"
              label="Email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              placeholder="you@example.com"
              required
              disabled={submitBusy}
            />
            <Select
              id="join-role"
              label="Requested Role"
              value={requestedRole}
              onChange={(e) => setRequestedRole(e.target.value)}
              options={[
                { value: 'TEACHER', label: 'Teacher / Faculty' },
                { value: 'STUDENT', label: 'Student' },
              ]}
              disabled={submitBusy}
            />
            <div style={{ display: 'flex', gap: '10px', marginTop: '16px' }}>
              <Button type="button" variant="outline" onClick={() => { setInstitution(null); setError(''); }} disabled={submitBusy}>
                ← Back
              </Button>
              <Button type="submit" variant="primary" style={{ flex: 1 }} loading={submitBusy}
                disabled={!name.trim() || !email.trim()}>
                Send Join Request
              </Button>
            </div>
          </form>
        )}
      </div>
    </AuthShell>
  );
}
