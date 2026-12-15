'use client';

import { FormEvent, useCallback, useEffect, useState } from 'react';
import { api } from '@/lib/api';
import { useI18n } from '@/lib/i18n';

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
  const { t } = useI18n();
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
      if (!res.ok) throw new Error(t('pfLoadFailed', { status: res.status }));
      const r: Report = await res.json();
      setReport(r);
      setCost(String(r.settings.runningCostMonthly));
      setFeePct(String(r.settings.feePct));
      setFeeGst(String(r.settings.feeGstPct));
    } catch (e) {
      setError(e instanceof Error ? e.message : t('pfLoadFailed'));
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
      if (!res.ok) throw new Error(`${t('pfSaveFailed')} (${res.status})`);
      setNotice(t('pfSettingsSaved'));
      await load(month);
    } catch (err) {
      setError(err instanceof Error ? err.message : t('pfSaveFailed'));
    } finally { setBusy(false); }
  };

  return (
    <section className="section-card" aria-labelledby="owner-profit-panel">
      <div className="section-head">
        <h2 id="owner-profit-panel">{t('pfTitle')}</h2>
        <span className="badge badge-purple">PLATFORM OWNER</span>
      </div>
      <p className="page-subtitle">
        {t('pfSub')}
      </p>

      <div className="filter-row" style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'end', marginBottom: 12 }}>
        <label>
          {t('pfMonth')}
          <input type="month" value={month} onChange={(e) => setMonth(e.target.value)} style={{ display: 'block', marginTop: 4 }} />
        </label>
      </div>

      {error && <p role="alert" className="form-error">{error}</p>}
      {notice && <p role="status" className="alert-success">{notice}</p>}

      {report && (
        <>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(160px, 1fr))', gap: 12, marginBottom: 16 }}>
            <div className="stat-card"><span className="stat-label">{t('pfIncome')} ({report.month})</span><strong>{inr(report.income)}</strong></div>
            <div className="stat-card"><span className="stat-label">{t('pfFees')}</span><strong>{inr(report.fees)}</strong></div>
            <div className="stat-card"><span className="stat-label">{t('pfRunning')}</span><strong>{inr(report.runningCost)}</strong></div>
            <div className="stat-card">
              <span className="stat-label">{report.net >= 0 ? t('pfProfit') : t('pfLoss')}</span>
              <strong style={{ color: report.net >= 0 ? 'var(--emerald)' : 'var(--red, #dc2626)' }}>{inr(Math.abs(report.net))}</strong>
            </div>
            <div className="stat-card">
              <span className="stat-label">{t('pfBreakEven')}</span>
              <strong>{report.breakEvenMonths != null ? t('pfBreakEvenMonths', { count: report.breakEvenMonths }) : t('pfBreakEvenNotYet')}</strong>
            </div>
            <div className="stat-card"><span className="stat-label">{t('pfPaidPayments')}</span><strong>{report.paidPayments}</strong></div>
          </div>

          {report.series.length > 0 && (
            <table className="data-table" style={{ marginBottom: 16 }}>
              <thead><tr><th>{t('pfMonth')}</th><th>{t('pfIncome')}</th><th>{t('pfFees')}</th><th>{t('pfThNet')}</th></tr></thead>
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
          {t('pfCostLabel')}
          <input type="number" min="0" step="1" value={cost} onChange={(e) => setCost(e.target.value)} style={{ display: 'block', marginTop: 4, width: 140 }} />
        </label>
        <label>
          {t('pfFeePctLabel')}
          <input type="number" min="0" step="0.1" value={feePct} onChange={(e) => setFeePct(e.target.value)} style={{ display: 'block', marginTop: 4, width: 100 }} />
        </label>
        <label>
          {t('pfFeeGstLabel')}
          <input type="number" min="0" step="0.1" value={feeGst} onChange={(e) => setFeeGst(e.target.value)} style={{ display: 'block', marginTop: 4, width: 100 }} />
        </label>
        <button className="btn btn-primary" disabled={busy}>{t('pfSaveSettings')}</button>
      </form>
    </section>
  );
}
