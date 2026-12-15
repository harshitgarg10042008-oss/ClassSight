'use client';

import React from 'react';
import Link from 'next/link';
import { useParams } from 'next/navigation';
import { useOwnerData, OwnerError, OwnerLoading, fmtDate, fmtDateTime, fmtInr } from '@/components/owner/ownerUi';

type Detail = {
  id: number; name: string; slug: string; tenantStatus: string; institutionType: string | null;
  city: string | null; state: string | null; createdAt: string; planKey: string;
  derivedStatus: string; bandStudents: number | null; studentCount: number; facultyCount: number;
  pilotDaysLeft: number | null; lastActivityAt: string | null;
  subscription: { planKey: string; status: string; periodStart: string | null; periodEnd: string | null; createdAt: string } | null;
  payments: { id: number; planKey: string; months: number; studentCount: number; amountInr: unknown; currency: string; status: string; paidAt: string | null; createdAt: string; mode: string }[];
};

export default function OwnerInstitutionDetailPage() {
  const params = useParams<{ id: string }>();
  const id = params?.id ?? '';
  const { data, loading, error, reload } = useOwnerData<Detail>(`/institutions/${encodeURIComponent(id)}`);

  if (error === 'not-allowed') return <OwnerError error={error} />;
  if (error) return <OwnerError error={error} onRetry={reload} />;
  if (loading || !data) return <OwnerLoading />;

  const sub = data.subscription;
  const facts: [string, React.ReactNode][] = [
    ['Plan', data.planKey],
    ['Band', data.bandStudents ? `Up to ${data.bandStudents.toLocaleString('en-IN')} students` : '—'],
    ['Status', data.derivedStatus],
    ['Tenant status', data.tenantStatus],
    ['Type', data.institutionType ?? '—'],
    ['Location', [data.city, data.state].filter(Boolean).join(', ') || '—'],
    ['Students', data.studentCount],
    ['Faculty', data.facultyCount],
    ['Pilot days left', data.pilotDaysLeft ?? '—'],
    ['Subscription', sub ? `${sub.planKey} · ${sub.status}` : '—'],
    ['Period', sub?.periodEnd ? `${fmtDate(sub.periodStart)} → ${fmtDate(sub.periodEnd)}` : '—'],
    ['Last activity', fmtDateTime(data.lastActivityAt)],
    ['Joined', fmtDate(data.createdAt)],
  ];

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <Link href="/owner/institutions" className="oc-link">← Institutions</Link>
          <h1>{data.name}</h1>
          <p className="oc-sub">{data.slug} · counts and billing only</p>
        </div>
      </header>

      <section className="oc-panel">
        <h2>Institution</h2>
        <dl className="oc-facts">
          {facts.map(([k, v]) => (
            <div key={k} className="oc-fact"><dt>{k}</dt><dd>{v}</dd></div>
          ))}
        </dl>
      </section>

      <section className="oc-panel">
        <h2>Payment history</h2>
        <div className="oc-table-wrap">
          <table className="oc-table">
            <thead>
              <tr><th>Date</th><th>Purchase</th><th>Students</th><th>Amount</th><th>Status</th><th>Mode</th></tr>
            </thead>
            <tbody>
              {data.payments.map((p) => (
                <tr key={p.id}>
                  <td>{fmtDateTime(p.paidAt ?? p.createdAt)}</td>
                  <td>{p.planKey} × {p.months}mo</td>
                  <td>{p.studentCount}</td>
                  <td>{fmtInr(p.amountInr)} {p.currency}</td>
                  <td>{p.status}</td>
                  <td>{p.mode}</td>
                </tr>
              ))}
              {data.payments.length === 0 && <tr><td colSpan={6} className="oc-muted">No payments recorded.</td></tr>}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  );
}
