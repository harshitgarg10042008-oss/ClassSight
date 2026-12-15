'use client';

import React, { useState } from 'react';
import Link from 'next/link';
import { useOwnerData, OwnerError, OwnerLoading, Pager, fmtDate, type Page } from '@/components/owner/ownerUi';

type Institution = {
  id: number; name: string; slug: string; tenantStatus: string; institutionType: string | null;
  city: string | null; state: string | null; createdAt: string; planKey: string;
  subscriptionStatus: string | null; periodEnd: string | null; status: string;
  studentCount: number; facultyCount: number;
};

const STATUS_LABEL: Record<string, string> = { PILOT: 'Pilot', ACTIVE: 'Active', EXPIRED: 'Expired' };

export default function OwnerInstitutionsPage() {
  const [plan, setPlan] = useState('');
  const [status, setStatus] = useState('');
  const [city, setCity] = useState('');
  const [state, setState] = useState('');
  const [type, setType] = useState('');
  const [q, setQ] = useState('');
  const [applied, setApplied] = useState({ plan: '', status: '', city: '', state: '', type: '', q: '' });
  const [page, setPage] = useState(0);
  const size = 20;

  const params = new URLSearchParams({ page: String(page), size: String(size) });
  for (const [k, v] of Object.entries(applied)) if (v) params.set(k, v);
  const { data, loading, error, reload } = useOwnerData<Page<Institution>>(`/institutions?${params}`);

  function apply(e: React.FormEvent) {
    e.preventDefault();
    setApplied({ plan, status, city, state, type, q });
    setPage(0);
  }

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <span className="oc-eyebrow">Platform Console</span>
          <h1>Institutions</h1>
          <p className="oc-sub">Every tenant on the platform. Counts and billing only.</p>
        </div>
      </header>

      <form className="oc-filters" onSubmit={apply}>
        <input className="oc-input" placeholder="Search name or slug" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Search institutions" />
        <select className="oc-input" value={plan} onChange={(e) => setPlan(e.target.value)} aria-label="Plan">
          <option value="">All plans</option>
          <option value="essential">Essential</option>
          <option value="pro">Pro</option>
          <option value="advanced">Advanced</option>
        </select>
        <select className="oc-input" value={status} onChange={(e) => setStatus(e.target.value)} aria-label="Status">
          <option value="">All statuses</option>
          <option value="PILOT">Pilot</option>
          <option value="ACTIVE">Active</option>
          <option value="EXPIRED">Expired</option>
        </select>
        <input className="oc-input" placeholder="City" value={city} onChange={(e) => setCity(e.target.value)} aria-label="City" />
        <input className="oc-input" placeholder="State" value={state} onChange={(e) => setState(e.target.value)} aria-label="State" />
        <select className="oc-input" value={type} onChange={(e) => setType(e.target.value)} aria-label="Type">
          <option value="">All types</option>
          <option value="college">College</option>
          <option value="coaching">Coaching</option>
          <option value="school">School</option>
        </select>
        <button type="submit" className="oc-btn oc-btn-primary">Filter</button>
      </form>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <>
          <div className="oc-table-wrap">
            <table className="oc-table">
              <thead>
                <tr>
                  <th>Institution</th><th>Plan</th><th>Status</th><th>Type</th>
                  <th>Location</th><th>Students</th><th>Faculty</th><th>Since</th><th></th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((i) => (
                  <tr key={i.id}>
                    <td><strong>{i.name}</strong><br /><span className="oc-muted">{i.slug}</span></td>
                    <td>{i.planKey}</td>
                    <td><span className={`oc-chip oc-chip-${i.status === 'ACTIVE' ? 'ok' : i.status === 'PILOT' ? 'warn' : 'bad'}`}>{STATUS_LABEL[i.status] ?? i.status}</span></td>
                    <td>{i.institutionType ?? '—'}</td>
                    <td>{[i.city, i.state].filter(Boolean).join(', ') || '—'}</td>
                    <td>{i.studentCount}</td>
                    <td>{i.facultyCount}</td>
                    <td>{fmtDate(i.createdAt)}</td>
                    <td><Link href={`/owner/institutions/${i.id}`} className="oc-link">Detail</Link></td>
                  </tr>
                ))}
                {data.items.length === 0 && (
                  <tr><td colSpan={9} className="oc-muted">No institutions match these filters.</td></tr>
                )}
              </tbody>
            </table>
          </div>
          <Pager page={data.page} size={data.size} total={data.total} onPage={setPage} />
        </>
      )}
    </div>
  );
}
