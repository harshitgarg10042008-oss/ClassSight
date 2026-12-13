'use client';

import { FormEvent, useCallback, useEffect, useState } from 'react';
import { api } from '@/lib/api';

type Settings = { runningCostMonthly: number; feePct: number; feeGstPct: number };
type MonthRow = { month: string; income: number; fees: number; net: number };
type Report = {
  settings: Settings; month: string; income: number; fees: number;
  runningCost: number; net: number; series: MonthRow[];
  breakEvenMonths: number | null; paidPayments: number;
};

const inr = (n: number) => `₹${n.toLocaleString('en-IN', { maximumFractionDigits: 0 })}`;

/** Platform-owner profit view: real paid payments only. */
export function OwnerProfitPanel() {
  const [month, setMonth] = useState(() => new Date().toISOString().slice(0, 7));
  const [report, setReport] = useState<Report | null>(null);
  const [cost, setCost] = useState('15000');
  const [feePct, setFeePct] = useState('2');
  const [feeGst, setFeeGst] = useState('18');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const load = useCallback(async (m: string) => {
    setBusy(true); setError(null);
    try {
      const res = await api.rawFetch(`/owner/profit?month=${m}`);
      if (!res.ok) throw new Error(`Could not load profit view (${res.status})`);
      const r: Report = await res.json();
      setReport(r);
      setCost(String(r.settings.runningCostMonthly));
      setFeePct(String(r.settings.feePct));
      setFeeGst(String(r.settings.feeGstPct));
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not load profit view');
      setReport(null);
    } finally { setBusy(false); }
  }, []);

  useEffect(() => { load(month); }, [month, load]);

  const save = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true); setError(null); setNotice(null);
    try {
      const res = await api.rawFetch('/owner/profit/settings', {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          runningCostMonthly: Number(cost),
          feePct: Number(feePct),
          feeGstPct: Number(feeGst),
        }),
      });
      if (!res.ok) throw new Error(`Save failed (${res.status})`);
      setNotice('Settings saved.');
      await load(month);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Save failed');
    } finally { setBusy(false); }
  };

  return (
    <section className="section-card" aria-labelledby="owner-profit-panel">
      <div className="section-head">
        <h2 id="owner-profit-panel">Profit view</h2>
        <span className="badge badge-purple">PLATFORM OWNER</span>
      </div>
      <p className="page-subtitle">
        Real paid payments only. Prepaid plans are spread across the months they cover.
      </p>

      <div className="filter-row" style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'end', marginBottom: 12 }}>
        <label>
          Month
          <input type="month" value={month} onChange={(e) => setMonth(e.target.value)} style={{ display: 'block', marginTop: 4 }} />
        </label>
      </div>

      {error && <p role="alert" className="form-error">{error}</p>}
      {notice && <p role="status" className="alert-success">{notice}</p>}

      {report && (
        <>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(160px, 1fr))', gap: 12, marginBottom: 16 }}>
            <div className="stat-card"><span className="stat-label">Income ({report.month})</span><strong>{inr(report.income)}</strong></div>
            <div className="stat-card"><span className="stat-label">Gateway fees + GST</span><strong>{inr(report.fees)}</strong></div>
            <div className="stat-card"><span className="stat-label">Running cost</span><strong>{inr(report.runningCost)}</strong></div>
            <div className="stat-card">
              <span className="stat-label">{report.net >= 0 ? 'Profit' : 'Loss'}</span>
              <strong style={{ color: report.net >= 0 ? 'var(--emerald)' : 'var(--red, #dc2626)' }}>{inr(Math.abs(report.net))}</strong>
            </div>
            <div className="stat-card">
              <span className="stat-label">Break-even</span>
              <strong>{report.breakEvenMonths != null ? `${report.breakEvenMonths} month(s)` : 'Not yet'}</strong>
            </div>
            <div className="stat-card"><span className="stat-label">Paid payments</span><strong>{report.paidPayments}</strong></div>
          </div>

          {report.series.length > 0 && (
            <table className="data-table" style={{ marginBottom: 16 }}>
              <thead><tr><th>Month</th><th>Income</th><th>Fees</th><th>Net</th></tr></thead>
              <tbody>
                {report.series.map((r) => (
                  <tr key={r.month} style={r.month === report.month ? { fontWeight: 600 } : undefined}>
                    <td>{r.month}</td><td>{inr(r.income)}</td><td>{inr(r.fees)}</td>
                    <td style={{ color: r.net >= 0 ? 'var(--emerald)' : 'var(--red, #dc2626)' }}>{inr(r.net)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </>
      )}

      <form onSubmit={save} className="filter-row" style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'end' }}>
        <label>
          Monthly running cost (₹)
          <input type="number" min="0" step="1" value={cost} onChange={(e) => setCost(e.target.value)} style={{ display: 'block', marginTop: 4, width: 140 }} />
        </label>
        <label>
          Gateway fee (%)
          <input type="number" min="0" step="0.1" value={feePct} onChange={(e) => setFeePct(e.target.value)} style={{ display: 'block', marginTop: 4, width: 100 }} />
        </label>
        <label>
          GST on fee (%)
          <input type="number" min="0" step="0.1" value={feeGst} onChange={(e) => setFeeGst(e.target.value)} style={{ display: 'block', marginTop: 4, width: 100 }} />
        </label>
        <button className="btn btn-primary" disabled={busy}>Save settings</button>
      </form>
    </section>
  );
}
