'use client';

import { useCallback, useState } from 'react';
import { api } from '@/lib/api';

type Invoice = {
  id: number; invoiceNumber: string; planKey: string; periodMonth: string;
  studentCount: number; bandStudents: number; subtotalInr: number;
  gstInr: number; totalInr: number; status: string; issuedAt?: string; paidAt?: string;
};

/** Live owner billing panel: lists invoices, generates a monthly invoice and marks it paid.
 *  Manual invoicing panel — Razorpay checkout payments settle automatically. */
export function OwnerBillingPanel() {
  const [tenantId, setTenantId] = useState('');
  const [month, setMonth] = useState(() => new Date().toISOString().slice(0, 7));
  const [invoices, setInvoices] = useState<Invoice[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(async (id: string) => {
    if (!id.trim()) return;
    setBusy(true); setError(null); setNotice(null);
    try {
      const res = await api.rawFetch(`/owner/tenants/${encodeURIComponent(id.trim())}/invoices`);
      if (!res.ok) throw new Error(`Could not load invoices (${res.status})`);
      setInvoices(await res.json());
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not load invoices');
      setInvoices([]);
    } finally { setBusy(false); }
  }, []);

  const generate = async () => {
    if (!tenantId.trim() || !month) return;
    setBusy(true); setError(null); setNotice(null);
    try {
      const res = await api.rawFetch(`/owner/tenants/${encodeURIComponent(tenantId.trim())}/invoices?month=${month}`, { method: 'POST' });
      if (!res.ok) throw new Error(`Invoice generation failed (${res.status})`);
      setNotice('Invoice generated (or already existed for this month).');
      await load(tenantId);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Invoice generation failed');
    } finally { setBusy(false); }
  };

  const markPaid = async (invoiceId: number) => {
    setBusy(true); setError(null); setNotice(null);
    try {
      const res = await api.rawFetch(`/owner/invoices/${invoiceId}/mark-paid`, { method: 'POST' });
      if (!res.ok) throw new Error(`Mark as paid failed (${res.status})`);
      setNotice('Invoice marked as paid.');
      await load(tenantId);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Mark as paid failed');
    } finally { setBusy(false); }
  };

  return (
    <section className="section-card" aria-labelledby="owner-billing-panel">
      <div className="section-head">
        <h2 id="owner-billing-panel">Manual billing — live</h2>
        <span className="badge badge-purple">PLATFORM OWNER</span>
      </div>
      <p className="page-subtitle">
        Generate monthly invoices from the plan catalog and mark them paid after offline payment.
        Razorpay checkout payments are recorded automatically; this panel is for manual invoicing.
      </p>
      <div className="filter-row" style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'end', marginBottom: 12 }}>
        <label>
          Tenant ID
          <input value={tenantId} onChange={(e) => setTenantId(e.target.value)} inputMode="numeric" placeholder="e.g. 1" style={{ display: 'block', marginTop: 4 }} />
        </label>
        <label>
          Invoice month
          <input type="month" value={month} onChange={(e) => setMonth(e.target.value)} style={{ display: 'block', marginTop: 4 }} />
        </label>
        <button className="btn btn-secondary" disabled={busy || !tenantId.trim()} onClick={() => load(tenantId)}>Load invoices</button>
        <button className="btn btn-primary" disabled={busy || !tenantId.trim() || !month} onClick={generate}>Generate invoice</button>
      </div>
      {error && <p role="alert" className="form-error">{error}</p>}
      {notice && <p role="status" className="alert-success">{notice}</p>}
      {invoices.length > 0 && (
        <table className="data-table">
          <thead>
            <tr><th>Invoice</th><th>Month</th><th>Plan</th><th>Students</th><th>Subtotal ₹</th><th>GST ₹</th><th>Total ₹</th><th>Status</th><th /></tr>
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
                <td>{inv.status}</td>
                <td>
                  {inv.status !== 'PAID' && (
                    <button className="btn btn-secondary btn-sm" disabled={busy} onClick={() => markPaid(inv.id)}>Mark as paid</button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  );
}
