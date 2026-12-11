'use client';

import React, { useEffect, useState } from 'react';
import Link from 'next/link';
import { PageLayout } from '@/components/PageLayout';
import { api } from '@/lib/api';

const SECTIONS = [
  { href: '/app/admin/invites', title: 'Invites', body: 'Invite teachers, HODs, students and administrators by email.' },
  { href: '/app/admin/join-requests', title: 'Join requests', body: 'Review membership requests submitted through the join-institution page.' },
  { href: '/app/admin/auth-events', title: 'Auth events', body: 'Recent sign-in, failure and security events for this institution.' },
  { href: '/app/admin/audit-log', title: 'Audit log', body: 'Review tenant-scoped security and administration changes.' },
  { href: '/app/admin/plan', title: 'Plan and usage', body: 'View current subscription, plan limits, usage and included features.' },
  { href: '/app/admin/students', title: 'Students & privacy', body: 'Student roster with consent status, data export, consent withdrawal and deletion.' },
  { href: '/app/admin/integrations', title: 'Portals & integrations', body: 'Approve student account claims, link guardians, manage webhook delivery and API keys.' },
  { href: '/app/admin/users', title: 'Users', body: 'Unlock a locked account by user ID. A user directory is not available yet.' },
];

export default function AdminHubPage() {
  const [denied, setDenied] = useState(false);
  const [checking, setChecking] = useState(true);

  useEffect(() => {
    // Probe a cheap admin endpoint so non-admin roles see an honest notice
    // instead of four pages that each fail.
    api.adminAuthEvents()
      .then(() => setDenied(false))
      .catch(() => setDenied(true))
      .finally(() => setChecking(false));
  }, []);

  return (
    <PageLayout
      title="Administration"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Administration' }]}
    >
      {checking ? (
        <div className="empty-state" role="status"><div className="spinner" style={{ width: 28, height: 28, margin: '0 auto 12px' }} /><p>Checking permissions…</p></div>
      ) : denied ? (
        <div className="section-card">
          <div className="empty-state" role="alert">
            <strong>Administrator access required</strong>
            <p>Your role does not have permission to manage this institution. If you believe this is a mistake, contact your institution administrator.</p>
          </div>
        </div>
      ) : (
        <div className="student-grid">
          {SECTIONS.map((section) => (
            <Link key={section.href} href={section.href} className="student-card" style={{ textDecoration: 'none', color: 'inherit' }}>
              <div style={{ fontWeight: 700, fontSize: 15 }}>{section.title}</div>
              <div style={{ fontSize: 13, color: 'var(--text-muted)', marginTop: 6 }}>{section.body}</div>
            </Link>
          ))}
        </div>
      )}
    </PageLayout>
  );
}
