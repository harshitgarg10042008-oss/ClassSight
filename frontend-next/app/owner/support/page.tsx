'use client';

import React from 'react';
import { useOwnerData, OwnerError, OwnerLoading, fmtDateTime } from '@/components/owner/ownerUi';

type Support = {
  contactEmail: string;
  joinRequests: { id: number; name: string; requestedRole: string; status: string; createdAt: string }[];
};

export default function OwnerSupportPage() {
  const { data, loading, error, reload } = useOwnerData<Support>('/support');

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <span className="oc-eyebrow">Platform Console</span>
          <h1>Support</h1>
          <p className="oc-sub">Institution support requests and how to reach the platform team.</p>
        </div>
      </header>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <>
          <section className="oc-panel">
            <h2>Contact</h2>
            <p>
              Support and access requests go to{' '}
              <a className="oc-link" href={`mailto:${data.contactEmail}`}>{data.contactEmail}</a>.
            </p>
          </section>

          <section className="oc-panel">
            <h2>Join requests</h2>
            <div className="oc-table-wrap">
              <table className="oc-table">
                <thead><tr><th>Name</th><th>Requested role</th><th>Status</th><th>Received</th></tr></thead>
                <tbody>
                  {data.joinRequests.map((r) => (
                    <tr key={r.id}>
                      <td>{r.name}</td>
                      <td>{r.requestedRole}</td>
                      <td><span className={`oc-chip ${r.status === 'PENDING' ? 'oc-chip-warn' : 'oc-chip-ok'}`}>{r.status}</span></td>
                      <td>{fmtDateTime(r.createdAt)}</td>
                    </tr>
                  ))}
                  {data.joinRequests.length === 0 && <tr><td colSpan={4} className="oc-muted">No join requests.</td></tr>}
                </tbody>
              </table>
            </div>
          </section>
        </>
      )}
    </div>
  );
}
