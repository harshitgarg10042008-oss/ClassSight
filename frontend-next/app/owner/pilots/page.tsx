'use client';

import React from 'react';
import { useOwnerData, OwnerError, OwnerLoading, fmtDate } from '@/components/owner/ownerUi';

type Pilot = { tenantId: number; institutionName: string; slug: string; planKey: string; startedAt: string; daysLeft: number };

export default function OwnerPilotsPage() {
  const { data, loading, error, reload } = useOwnerData<Pilot[]>('/pilots');

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <span className="oc-eyebrow">Platform Console</span>
          <h1>Pilots</h1>
          <p className="oc-sub">Free pilots currently running and the days left in each.</p>
        </div>
      </header>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <div className="oc-table-wrap">
          <table className="oc-table">
            <thead><tr><th>Institution</th><th>Plan</th><th>Started</th><th>Days left</th></tr></thead>
            <tbody>
              {data.map((p) => (
                <tr key={p.tenantId}>
                  <td><strong>{p.institutionName}</strong><br /><span className="oc-muted">{p.slug}</span></td>
                  <td>{p.planKey}</td>
                  <td>{fmtDate(p.startedAt)}</td>
                  <td><span className={`oc-chip ${p.daysLeft <= 3 ? 'oc-chip-warn' : 'oc-chip-ok'}`}>{p.daysLeft} day{p.daysLeft === 1 ? '' : 's'}</span></td>
                </tr>
              ))}
              {data.length === 0 && <tr><td colSpan={4} className="oc-muted">No pilots running.</td></tr>}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
