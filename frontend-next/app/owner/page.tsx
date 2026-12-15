'use client';

import React from 'react';
import Link from 'next/link';
import { useOwnerData, OwnerError, OwnerLoading, type Page } from '@/components/owner/ownerUi';

type Overview = {
  institutions: number;
  activePilots: number;
  payingPlans: number;
  totalStudents: number;
  totalFaculty: number;
};

type Pilot = { tenantId: number; institutionName: string; planKey: string; startedAt: string; daysLeft: number };
type Institution = { id: number; name: string; status: string; planKey: string; studentCount: number; facultyCount: number };

export default function OwnerOverviewPage() {
  const overview = useOwnerData<Overview>('/overview');
  const pilots = useOwnerData<Pilot[]>('/pilots');
  const institutions = useOwnerData<Page<Institution>>('/institutions?size=5');

  if (overview.error) return <OwnerError error={overview.error} onRetry={overview.reload} />;
  if (overview.loading || !overview.data) return <OwnerLoading />;

  const cards = [
    { label: 'Institutions', value: overview.data.institutions, href: '/owner/institutions' },
    { label: 'Active pilots', value: overview.data.activePilots, href: '/owner/pilots' },
    { label: 'Paying plans', value: overview.data.payingPlans, href: '/owner/payments' },
    { label: 'Total students', value: overview.data.totalStudents, href: '/owner/faculty-students' },
    { label: 'Total faculty', value: overview.data.totalFaculty, href: '/owner/faculty-students' },
  ];

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <span className="oc-eyebrow">Platform Console</span>
          <h1>Overview</h1>
          <p className="oc-sub">Institutional counts and billing health across the platform.</p>
        </div>
      </header>

      <div className="oc-stat-grid">
        {cards.map((c) => (
          <Link key={c.label} href={c.href} className="oc-stat">
            <span className="oc-stat-label">{c.label}</span>
            <strong className="oc-stat-value">{c.value}</strong>
          </Link>
        ))}
      </div>

      <div className="oc-grid-2">
        <section className="oc-panel">
          <div className="oc-panel-head">
            <h2>Running pilots</h2>
            <Link href="/owner/pilots" className="oc-link">View all</Link>
          </div>
          {pilots.loading ? <OwnerLoading /> : pilots.error ? <OwnerError error={pilots.error} /> : (
            <ul className="oc-list">
              {(pilots.data ?? []).slice(0, 6).map((p) => (
                <li key={p.tenantId}>
                  <div>
                    <strong>{p.institutionName}</strong>
                    <span className="oc-muted"> · {p.planKey}</span>
                  </div>
                  <span className={`oc-chip ${p.daysLeft <= 3 ? 'oc-chip-warn' : ''}`}>{p.daysLeft}d left</span>
                </li>
              ))}
              {(pilots.data ?? []).length === 0 && <li className="oc-muted">No active pilots.</li>}
            </ul>
          )}
        </section>

        <section className="oc-panel">
          <div className="oc-panel-head">
            <h2>Latest institutions</h2>
            <Link href="/owner/institutions" className="oc-link">View all</Link>
          </div>
          {institutions.loading ? <OwnerLoading /> : institutions.error ? <OwnerError error={institutions.error} /> : (
            <ul className="oc-list">
              {(institutions.data?.items ?? []).map((i) => (
                <li key={i.id}>
                  <div>
                    <strong>{i.name}</strong>
                    <span className="oc-muted"> · {i.planKey}</span>
                  </div>
                  <span className={`oc-chip oc-chip-${i.status === 'ACTIVE' ? 'ok' : 'warn'}`}>{i.status}</span>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
    </div>
  );
}
