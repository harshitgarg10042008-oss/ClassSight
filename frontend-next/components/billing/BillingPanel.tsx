'use client';

import { useCallback, useEffect, useState } from 'react';
import { api } from '@/lib/api';

type Invoice = {
  id: number; invoiceNumber: string; planKey: string; periodMonth: string;
  studentCount: number; bandStudents: number; subtotalInr: number;
  gstInr: number; totalInr: number; status: string; paidAt?: string;
};
type BillingStatus = {
  planKey: string | null; status: string; periodEnd: string | null;
  pausedUntil: string | null; paused: boolean; readOnly: boolean;
  graceDaysRemaining: number | null;
};

/** Live tenant billing panel: subscription state, pause-a-month, invoice list.
 *  Manual invoicing only — no payment gateway. */
export function BillingPanel() {
  const [status, setStatus] = useState<BillingStatus | null>(null);
  const [invoices, setInvoices] = useState<Invoice[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(async () => {
    setError(null);
    try {
      const [sRes, iRes] = await Promise.all([
        api.rawFetch('/api/billing/status'),
        api.rawFetch('/api/billing/invoices'),
      ]);
      if (!sRes.ok) throw new Error(`Could not load billing status (${sRes.status})`);
      setStatus(await sRes.json());
      setInvoices(iRes.ok ? await iRes.json() : []);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not load billing');
    }
  }, []);

  useEffect(() => { void load(); }, [load]);

  const pause = async () => {
    setBusy(true); setError(null); setNotice(null);
    try {
      const res = await api.rawFetch('/api/billing/pause', { method: 'POST' });
      if (!res.ok) throw new Error(`Pause failed (${res.status})`);
      setNotice('Billing paused for one month. The pause suppresses the grace-period read-only state.');
      await load();
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Pause failed');
    } finally { setBusy(false); }
  };

  return (
    <section className="section-card" aria-labelledby="billing-panel">
      <div className="section-head">
        <h2 id="billing-panel">Billing — live</h2>
        <span className="badge badge-purple">LIVE</span>
      </div>
      {error && <p role="alert" className="form-error">{error}</p>}
      {notice && <p role="status" className="alert-success">{notice}</p>}
      {status && (
        <div className="stats-grid" style={{ marginBottom: 16 }}>
          <div className="stat-card blue"><div className="stat-value">{status.planKey ?? '—'}</div><div className="stat-label">Plan</div></div>
          <div className="stat-card green"><div className="stat-value">{status.status}</div><div className="stat-label">Status</div></div>
          <div className="stat-card purple"><div className="stat-value">{status.periodEnd?.slice(0, 10) ?? '—'}</div><div className="stat-label">Period end</div></div>
          <div className="stat-card amber"><div className="stat-value">{status.pausedUntil?.slice(0, 10) ?? '—'}</div><div className="stat-label">Paused until</div></div>
        </div>
      )}
      {status?.readOnly && (
        <p role="alert" className="form-error">
          This account is read-only: the subscription is past due beyond the 7-day grace period.
          Exports remain available; contact sales to restore write access.
        </p>
      )}
      <div style={{ marginBottom: 16 }}>
        <button className="btn btn-secondary" disabled={busy || !status} onClick={pause}>
          Pause billing for one month
        </button>
        <span className="hint" style={{ marginLeft: 8 }}>Cancelling is handled by contacting sales; a started month is not refunded (draft legal text).</span>
      </div>
      {invoices.length > 0 && (
        <table className="data-table">
          <thead>
            <tr><th>Invoice</th><th>Month</th><th>Plan</th><th>Students</th><th>Subtotal ₹</th><th>GST ₹</th><th>Total ₹</th><th>Status</th></tr>
          </thead>
          <tbody>
            {invoices.map((inv) => (
              <tr key={inv.id}>
                <td>{inv.invoiceNumber}</td>
                <td>{inv.periodMonth}</td>
                <td>{inv.planKey}</td>
                <td>{inv.studentCount}</td>
                <td>{inv.subtotalInr}</td>
                <td>{inv.gstInr}</td>
                <td>{inv.totalInr}</td>
                <td>{inv.status}{inv.paidAt ? ` · ${inv.paidAt.slice(0, 10)}` : ''}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {status && invoices.length === 0 && <p className="hint">No invoices issued yet. Invoices are generated manually by the platform owner.</p>}
    </section>
  );
}
