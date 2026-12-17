'use client';

import { FormEvent, useCallback, useEffect, useState } from 'react';
import { api } from '@/lib/api';
import { useI18n } from '@/lib/i18n';
import { DownloadIcon } from '@/components/ui/Icons';
import { notifyOwnerToast } from '@/components/owner/ownerUi';

type Settings = { feePct: number; feeGstPct: number };
type MonthRow = { month: string; income: number; fees: number; cost: number; net: number; marginPct: number | null };
type BandBreakEven = { planKey: string; bandStudents: number; bandMonthlyInr: number; studentsNeeded: number | null };
type Report = {
  settings: Settings;
  month: string;
  from: string;
  to: string;
  income: number;
  fees: number;
  monthlyCost: number;
  net: number;
  marginPct: number | null;
  activeStudents: number;
  costPerStudent: number | null;
  cheapestBand: BandBreakEven;
  mostUsedBand: BandBreakEven;
  series: MonthRow[];
  breakEvenMonths: number | null;
  paidPayments: number;
  costItemCount: number;
};

type CostItem = {
  id: number;
  name: string;
  amountInr: number;
  period: 'MONTHLY' | 'YEARLY' | 'ONE_TIME';
  spreadMonths: number;
  startDate: string;
  endDate: string | null;
  note: string | null;
  example: boolean;
};

const COST_CATEGORIES = [
  ['server', 'pfCatServer'],
  ['domain', 'pfCatDomain'],
  ['sms', 'pfCatSms'],
  ['email', 'pfCatEmail'],
  ['storage', 'pfCatStorage'],
  ['backup', 'pfCatBackup'],
  ['support', 'pfCatSupport'],
  ['razorpay_fee', 'pfCatRazorpay'],
  ['other', 'pfCatOther'],
] as const;

const inr = (n: number | null | undefined) =>
  n == null || !Number.isFinite(Number(n))
    ? '—'
    : `₹${Number(n).toLocaleString('en-IN', { maximumFractionDigits: 2 })}`;

/** Platform-owner profit & editable costs view: real paid payments and owner-entered costs only. */
export function OwnerProfitPanel() {
  const { t } = useI18n();
  const nowYm = new Date().toISOString().slice(0, 7);
  const sixMonthsAgoYm = (() => {
    const d = new Date();
    d.setMonth(d.getMonth() - 5);
    return d.toISOString().slice(0, 7);
  })();

  const [month, setMonth] = useState(nowYm);
  const [fromMonth, setFromMonth] = useState(sixMonthsAgoYm);
  const [toMonth, setToMonth] = useState(nowYm);
  const [report, setReport] = useState<Report | null>(null);
  const [costs, setCosts] = useState<CostItem[]>([]);
  const [feePct, setFeePct] = useState('2');
  const [feeGst, setFeeGst] = useState('18');
  const [busy, setBusy] = useState(false);
  const [collapsingId, setCollapsingId] = useState<number | null>(null);
  const [error, setError] = useState<string | null>(null);

  // Cost form state
  const [editingId, setEditingId] = useState<number | null>(null);
  const [cName, setCName] = useState('server');
  const [cAmount, setCAmount] = useState('');
  const [cPeriod, setCPeriod] = useState<'MONTHLY' | 'YEARLY' | 'ONE_TIME'>('MONTHLY');
  const [cSpread, setCSpread] = useState('12');
  const [cStart, setCStart] = useState(() => `${new Date().toISOString().slice(0, 7)}-01`);
  const [cEnd, setCEnd] = useState('');
  const [cNote, setCNote] = useState('');

  const load = useCallback(async () => {
    setBusy(true);
    setError(null);
    try {
      const [rep, list] = await Promise.all([
        api.ownerProfitReport({ month, from: fromMonth, to: toMonth }),
        api.ownerProfitCosts(),
      ]);
      setReport(rep);
      setCosts(list || []);
      setFeePct(String(rep.settings.feePct));
      setFeeGst(String(rep.settings.feeGstPct));
    } catch (e) {
      setError(e instanceof Error ? e.message : t('pfLoadFailed'));
    } finally {
      setBusy(false);
    }
  }, [month, fromMonth, toMonth]); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => { load(); }, [load]);

  function resetCostForm() {
    setEditingId(null);
    setCName('server');
    setCAmount('');
    setCPeriod('MONTHLY');
    setCSpread('12');
    setCStart(`${new Date().toISOString().slice(0, 7)}-01`);
    setCEnd('');
    setCNote('');
  }

  function startEdit(c: CostItem) {
    setEditingId(c.id);
    setCName(c.name);
    setCAmount(String(c.amountInr));
    setCPeriod(c.period);
    setCSpread(String(c.spreadMonths || 12));
    setCStart(c.startDate);
    setCEnd(c.endDate || '');
    setCNote(c.note || '');
  }

  async function saveCost(e: FormEvent) {
    e.preventDefault();
    setError(null);
    const amount = Number(cAmount);
    if (!Number.isFinite(amount) || amount < 0) {
      setError(t('pfCostAmount'));
      return;
    }
    const payload = {
      name: cName,
      amountInr: amount,
      period: cPeriod,
      spreadMonths: cPeriod === 'ONE_TIME' ? Math.max(1, Number(cSpread) || 12) : 12,
      startDate: cStart,
      endDate: cEnd || null,
      note: cNote || null,
    };
    setBusy(true);
    try {
      if (editingId != null) {
        await api.ownerProfitUpdateCost(editingId, payload);
      } else {
        await api.ownerProfitAddCost(payload);
      }
      notifyOwnerToast(t('pfCostSaved'));
      resetCostForm();
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : t('pfSaveFailed'));
    } finally {
      setBusy(false);
    }
  }

  async function deleteCost(id: number) {
    setBusy(true);
    setError(null);
    try {
      await api.ownerProfitDeleteCost(id);
      notifyOwnerToast(t('pfCostDeleted'));
      if (editingId === id) resetCostForm();
      setCollapsingId(id);
      window.setTimeout(() => {
        setCollapsingId(null);
        void load();
      }, 200);
    } catch (err) {
      setError(err instanceof Error ? err.message : t('pfSaveFailed'));
    } finally {
      setBusy(false);
    }
  }

  async function addExamples() {
    setBusy(true);
    setError(null);
    try {
      await api.ownerProfitAddExamples();
      notifyOwnerToast(t('pfCostSaved'));
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : t('pfSaveFailed'));
    } finally {
      setBusy(false);
    }
  }

  async function saveSettings(e: FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      await api.ownerProfitSaveSettings(Number(feePct), Number(feeGst));
      notifyOwnerToast(t('pfSettingsSaved'));
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : t('pfSaveFailed'));
    } finally {
      setBusy(false);
    }
  }

  async function exportCsv() {
    try {
      const blob = await api.ownerProfitExportCsv({ month, from: fromMonth, to: toMonth });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `profit-and-costs-${month}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
    } catch (err) {
      setError(err instanceof Error ? err.message : t('pfLoadFailed'));
    }
  }

  const maxChartVal = Math.max(
    1,
    ...(report?.series ?? []).flatMap((r) => [Math.abs(r.income), Math.abs(r.cost), Math.abs(r.net)]),
  );

  return (
    <div style={{ display: 'grid', gap: 16 }}>
      {/* Filters & Export */}
      <section className="oc-panel">
        <div className="oc-filters" style={{ alignItems: 'end', marginBottom: 0 }}>
          <div className="oc-field">
            <label htmlFor="pf-month">{t('pfMonth')}</label>
            <input id="pf-month" type="month" className="oc-input" value={month} onChange={(e) => setMonth(e.target.value)} />
          </div>
          <div className="oc-field">
            <label htmlFor="pf-from">{t('pfFromMonth')}</label>
            <input id="pf-from" type="month" className="oc-input" value={fromMonth} onChange={(e) => setFromMonth(e.target.value)} />
          </div>
          <div className="oc-field">
            <label htmlFor="pf-to">{t('pfToMonth')}</label>
            <input id="pf-to" type="month" className="oc-input" value={toMonth} onChange={(e) => setToMonth(e.target.value)} />
          </div>
          <button type="button" className="oc-btn oc-btn-sm" onClick={exportCsv}>
            <DownloadIcon size={14} />
            <span>{t('pfExportCsv')}</span>
          </button>
        </div>
      </section>

      {error && <div className="oc-banner oc-banner-error" role="alert">{error}</div>}

      {/* Summary KPIs */}
      {report && (
        <section className="oc-stat-grid">
          <div className="oc-stat">
            <span className="oc-stat-label">{t('pfMonthlyRevenue')} ({report.month})</span>
            <strong className="oc-stat-value">{inr(report.income)}</strong>
            <span className="oc-muted">{t('pfFees')}: {inr(report.fees)}</span>
          </div>
          <div className="oc-stat">
            <span className="oc-stat-label">{t('pfMonthlyCost')}</span>
            <strong className="oc-stat-value">{inr(report.monthlyCost)}</strong>
            <span className="oc-muted">{report.costItemCount} items</span>
          </div>
          <div className="oc-stat">
            <span className="oc-stat-label">{report.net >= 0 ? t('pfProfit') : t('pfLoss')}</span>
            <strong className="oc-stat-value" style={{ color: report.net >= 0 ? 'var(--accent)' : '#b91c1c' }}>
              {inr(Math.abs(report.net))}
            </strong>
            <span className="oc-muted">
              {t('pfMargin')}: {report.marginPct != null ? `${report.marginPct}%` : '—'}
            </span>
          </div>
          <div className="oc-stat">
            <span className="oc-stat-label">{t('pfCostPerStudent')}</span>
            <strong className="oc-stat-value">{inr(report.costPerStudent)}</strong>
            <span className="oc-muted">{t('pfActiveStudentsCount', { count: report.activeStudents })}</span>
          </div>
          <div className="oc-stat">
            <span className="oc-stat-label">{t('pfBreakEvenCheapest')}</span>
            <strong className="oc-stat-value">
              {report.cheapestBand?.studentsNeeded != null
                ? t('pfStudentsNeeded', { count: report.cheapestBand.studentsNeeded })
                : '—'}
            </strong>
            <span className="oc-muted">
              {t('pfBandSummary', {
                plan: report.cheapestBand.planKey,
                band: report.cheapestBand.bandStudents,
                price: report.cheapestBand.bandMonthlyInr,
              })}
            </span>
          </div>
          <div className="oc-stat">
            <span className="oc-stat-label">{t('pfBreakEvenMostUsed')}</span>
            <strong className="oc-stat-value">
              {report.mostUsedBand?.studentsNeeded != null
                ? t('pfStudentsNeeded', { count: report.mostUsedBand.studentsNeeded })
                : '—'}
            </strong>
            <span className="oc-muted">
              {t('pfBandSummary', {
                plan: report.mostUsedBand.planKey,
                band: report.mostUsedBand.bandStudents,
                price: report.mostUsedBand.bandMonthlyInr,
              })}
            </span>
          </div>
        </section>
      )}

      {/* Compact SVG chart + Monthly table */}
      {report && report.series.length > 0 && (
        <section className="oc-panel">
          <h2>{t('pfChartTitle')}</h2>
          <div style={{ overflowX: 'auto', marginBottom: 14 }}>
            <svg
              viewBox={`0 0 ${Math.max(360, report.series.length * 76)} 160`}
              style={{ width: '100%', maxWidth: 760, height: 160, display: 'block' }}
              role="img"
              aria-label={t('pfChartTitle')}
            >
              <line x1="0" y1="130" x2={Math.max(360, report.series.length * 76)} y2="130" stroke="currentColor" strokeOpacity="0.18" />
              {report.series.map((r, idx) => {
                const x = idx * 76 + 14;
                const hInc = Math.round((Math.max(0, r.income) / maxChartVal) * 104);
                const hCost = Math.round((Math.max(0, r.cost) / maxChartVal) * 104);
                return (
                  <g key={r.month}>
                    <rect x={x} y={130 - hInc} width={18} height={hInc} rx={3} fill="#047857" />
                    <rect x={x + 22} y={130 - hCost} width={18} height={hCost} rx={3} fill="#64748b" />
                    <text x={x + 20} y={148} textAnchor="middle" fontSize="10" fill="currentColor" opacity="0.72">
                      {r.month.slice(2)}
                    </text>
                  </g>
                );
              })}
            </svg>
          </div>
          <div className="oc-table-wrap">
            <table className="oc-table">
              <thead>
                <tr>
                  <th>{t('pfMonth')}</th>
                  <th>{t('pfMonthlyRevenue')}</th>
                  <th>{t('pfFees')}</th>
                  <th>{t('pfMonthlyCost')}</th>
                  <th>{t('pfThNet')}</th>
                  <th>{t('pfMargin')}</th>
                </tr>
              </thead>
              <tbody>
                {report.series.map((r) => (
                  <tr key={r.month} style={r.month === report.month ? { fontWeight: 700 } : undefined}>
                    <td>{r.month}</td>
                    <td>{inr(r.income)}</td>
                    <td>{inr(r.fees)}</td>
                    <td>{inr(r.cost)}</td>
                    <td style={{ color: r.net >= 0 ? 'var(--accent)' : '#b91c1c' }}>{inr(r.net)}</td>
                    <td>{r.marginPct != null ? `${r.marginPct}%` : '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}

      {/* Editable Costs Table + Add/Edit Form */}
      <section className="oc-panel">
        <div className="oc-panel-head">
          <h2>{t('pfCostsTitle')}</h2>
          {costs.length === 0 && (
            <button type="button" className="oc-btn oc-btn-sm" onClick={addExamples} disabled={busy}>
              {t('pfAddExampleCosts')}
            </button>
          )}
        </div>

        {costs.length === 0 ? (
          <div className="oc-empty-card" role="status" style={{ marginBottom: 14 }}>
            <strong>{t('pfNoCostsMessage')}</strong>
          </div>
        ) : (
          <div className="oc-table-wrap" style={{ marginBottom: 16 }}>
            <table className="oc-table">
              <thead>
                <tr>
                  <th>{t('pfCostName')}</th>
                  <th>{t('pfCostAmount')}</th>
                  <th>{t('pfCostPeriod')}</th>
                  <th>{t('pfCostStart')}</th>
                  <th>{t('pfCostNote')}</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {costs.map((c) => (
                  <tr key={c.id} className={collapsingId === c.id ? 'cs-delete-collapsing' : undefined}>
                    <td>
                      <strong>{c.name}</strong>
                      {c.example && <span className="oc-chip oc-chip-warn" style={{ marginLeft: 8 }}>{t('pfExampleBadge')}</span>}
                    </td>
                    <td>{inr(c.amountInr)}</td>
                    <td>
                      {c.period === 'YEARLY'
                        ? t('pfPeriodYearly')
                        : c.period === 'ONE_TIME'
                          ? `${t('pfPeriodOneTime')} (${c.spreadMonths}m)`
                          : t('pfPeriodMonthly')}
                    </td>
                    <td>{c.startDate}{c.endDate ? ` → ${c.endDate}` : ''}</td>
                    <td className="oc-muted">{c.note ?? '—'}</td>
                    <td className="oc-row-actions">
                      <button type="button" className="oc-btn oc-btn-sm" onClick={() => startEdit(c)}>{t('pfEditCostBtn')}</button>
                      <button type="button" className="oc-btn oc-btn-sm oc-btn-danger-outline" onClick={() => deleteCost(c.id)}>{t('ocDelete')}</button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}

        <form onSubmit={saveCost} className="oc-filters" style={{ alignItems: 'end' }}>
          <div className="oc-field">
            <label htmlFor="pf-cost-name">{t('pfCostName')}</label>
            <select id="pf-cost-name" className="oc-input" value={cName} onChange={(e) => setCName(e.target.value)}>
              {COST_CATEGORIES.map(([val, key]) => (
                <option key={val} value={val}>{t(key)}</option>
              ))}
            </select>
          </div>
          <div className="oc-field">
            <label htmlFor="pf-cost-amount">{t('pfCostAmount')}</label>
            <input id="pf-cost-amount" type="number" min="0" step="0.01" required className="oc-input" value={cAmount} onChange={(e) => setCAmount(e.target.value)} />
          </div>
          <div className="oc-field">
            <label htmlFor="pf-cost-period">{t('pfCostPeriod')}</label>
            <select id="pf-cost-period" className="oc-input" value={cPeriod} onChange={(e) => setCPeriod(e.target.value as 'MONTHLY' | 'YEARLY' | 'ONE_TIME')}>
              <option value="MONTHLY">{t('pfPeriodMonthly')}</option>
              <option value="YEARLY">{t('pfPeriodYearly')}</option>
              <option value="ONE_TIME">{t('pfPeriodOneTime')}</option>
            </select>
          </div>
          {cPeriod === 'ONE_TIME' && (
            <div className="oc-field">
              <label htmlFor="pf-cost-spread">{t('pfCostSpread')}</label>
              <input id="pf-cost-spread" type="number" min="1" step="1" className="oc-input" value={cSpread} onChange={(e) => setCSpread(e.target.value)} />
            </div>
          )}
          <div className="oc-field">
            <label htmlFor="pf-cost-start">{t('pfCostStart')}</label>
            <input id="pf-cost-start" type="date" required className="oc-input" value={cStart} onChange={(e) => setCStart(e.target.value)} />
          </div>
          <div className="oc-field">
            <label htmlFor="pf-cost-end">{t('pfCostEnd')}</label>
            <input id="pf-cost-end" type="date" className="oc-input" value={cEnd} onChange={(e) => setCEnd(e.target.value)} />
          </div>
          <div className="oc-field">
            <label htmlFor="pf-cost-note">{t('pfCostNote')}</label>
            <input id="pf-cost-note" type="text" className="oc-input" value={cNote} onChange={(e) => setCNote(e.target.value)} />
          </div>
          <div className="oc-row-actions">
            <button type="submit" className="oc-btn oc-btn-primary" disabled={busy}>
              {editingId != null ? t('pfSaveCostBtn') : t('pfAddCostBtn')}
            </button>
            {editingId != null && (
              <button type="button" className="oc-btn" onClick={resetCostForm}>{t('pfCancelEditBtn')}</button>
            )}
          </div>
        </form>
      </section>

      {/* Editable Fee Assumptions */}
      <section className="oc-panel">
        <div className="oc-panel-head">
          <h2>{t('pfFeeSettingsTitle')}</h2>
          <span className="oc-chip">{t('pfAssumptionTag')}</span>
        </div>
        <form onSubmit={saveSettings} className="oc-filters" style={{ alignItems: 'end', marginBottom: 0 }}>
          <div className="oc-field">
            <label htmlFor="pf-fee-pct">{t('pfFeePctLabel')} ({t('pfAssumptionTag')})</label>
            <input id="pf-fee-pct" type="number" min="0" step="0.1" className="oc-input" value={feePct} onChange={(e) => setFeePct(e.target.value)} />
          </div>
          <div className="oc-field">
            <label htmlFor="pf-fee-gst">{t('pfFeeGstLabel')} ({t('pfAssumptionTag')})</label>
            <input id="pf-fee-gst" type="number" min="0" step="0.1" className="oc-input" value={feeGst} onChange={(e) => setFeeGst(e.target.value)} />
          </div>
          <button type="submit" className="oc-btn oc-btn-primary" disabled={busy}>{t('pfSaveSettings')}</button>
        </form>
      </section>
    </div>
  );
}
