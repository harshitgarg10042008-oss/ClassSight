'use client';

import React, { useState } from 'react';
import { useOwnerData, OwnerError, OwnerLoading, Pager, fmtDateTime, fmtInr, type Page } from '@/components/owner/ownerUi';

type Payment = {
  id: number; tenantId: number; institutionName: string; slug: string; planKey: string;
  months: number; studentCount: number; amountInr: unknown; currency: string;
  status: string; paidAt: string | null; createdAt: string; mode: string;
};

export default function OwnerPaymentsPage() {
  const [page, setPage] = useState(0);
  const size = 20;
  const { data, loading, error, reload } = useOwnerData<Page<Payment>>(`/payments?page=${page}&size=${size}`);

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <span className="oc-eyebrow">Platform Console</span>
          <h1>Plans &amp; payments</h1>
          <p className="oc-sub">What each institution bought: plan, period, amount and payment mode.</p>
        </div>
      </header>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <>
          <div className="oc-table-wrap">
            <table className="oc-table">
              <thead>
                <tr><th>Institution</th><th>Purchase</th><th>Students</th><th>Amount</th><th>Status</th><th>Paid at</th><th>Mode</th></tr>
              </thead>
              <tbody>
                {data.items.map((p) => (
                  <tr key={p.id}>
                    <td><strong>{p.institutionName}</strong><br /><span className="oc-muted">{p.slug}</span></td>
                    <td>{p.planKey} · {p.months} month{p.months === 1 ? '' : 's'}</td>
                    <td>{p.studentCount}</td>
                    <td>{fmtInr(p.amountInr)} {p.currency}</td>
                    <td><span className={`oc-chip oc-chip-${p.status === 'PAID' ? 'ok' : p.status === 'FAILED' ? 'bad' : 'warn'}`}>{p.status}</span></td>
                    <td>{fmtDateTime(p.paidAt)}</td>
                    <td>{p.mode === 'test' ? 'Test' : 'Manual / invoice'}</td>
                  </tr>
                ))}
                {data.items.length === 0 && <tr><td colSpan={7} className="oc-muted">No payments recorded yet.</td></tr>}
              </tbody>
            </table>
          </div>
          <Pager page={data.page} size={data.size} total={data.total} onPage={setPage} />
        </>
      )}
    </div>
  );
}
