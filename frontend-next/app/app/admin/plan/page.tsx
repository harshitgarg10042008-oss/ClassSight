'use client';

import React, { useCallback, useEffect, useState } from 'react';
import Link from 'next/link';
import { PageLayout } from '@/components/PageLayout';
import { RazorpayCheckout, type CheckoutSession } from '@/components/billing/RazorpayCheckout';
import { api, type BillingInvoice, type BillingPayment, type TenantPlan } from '@/lib/api';

function labelForLimit(key: string) {
  const labels: Record<string, string> = {
    students: 'Students',
    teachers: 'Teachers',
    rooms: 'Rooms',
    cameras: 'Cameras',
    monthlyCaptures: 'Monthly attendance captures',
    retentionDays: 'Retention period (days)',
  };
  return labels[key] || key;
}

const inr = (n: number | string | null | undefined) =>
  n == null ? '—' : `₹${Number(n).toLocaleString('en-IN')}`;

export default function PlanPage() {
  const [data, setData] = useState<TenantPlan | null>(null);
  const [billing, setBilling] = useState<{
    planKey: string | null; status: string;
    periodStart: string | null; periodEnd: string | null;
    pausedUntil: string | null; paused: boolean; readOnly: boolean;
    graceDaysRemaining: number | null;
    invoices: BillingInvoice[];
  } | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [pausing, setPausing] = useState(false);
  const [paymentsEnabled, setPaymentsEnabled] = useState<boolean | null>(null);
  const [payments, setPayments] = useState<BillingPayment[]>([]);
  const [payPlan, setPayPlan] = useState('pro');
  const [payMonths, setPayMonths] = useState(1);
  const [checkout, setCheckout] = useState<CheckoutSession | null>(null);
  const [payBusy, setPayBusy] = useState(false);

  const load = useCallback(() => {
    setLoading(true);
    Promise.all([
      api.getAdminPlan(),
      api.getBillingStatus().catch(() => null),
      api.getPaymentStatus().catch(() => ({ onlinePaymentsEnabled: false })),
      api.listBillingPayments().catch(() => [] as BillingPayment[]),
    ])
      .then(([plan, bill, payStatus, payList]) => {
        setData(plan); setBilling(bill);
        setPaymentsEnabled(payStatus.onlinePaymentsEnabled);
        setPayments(payList);
      })
      .catch((reason) => setError(reason instanceof Error ? reason.message : 'Could not load plan information.'))
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => { load(); }, [load]);

  async function pauseMonth() {
    setPausing(true);
    setError(''); setNotice('');
    try {
      await api.pauseBilling();
      setNotice('Billing paused for one month.');
      load();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Could not pause billing.');
    } finally {
      setPausing(false);
    }
  }

  async function startCheckout() {
    setPayBusy(true); setError(''); setNotice('');
    try {
      const session = await api.createBillingCheckout({ planKey: payPlan, months: payMonths });
      setCheckout(session);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Could not start online payment.');
    } finally {
      setPayBusy(false);
    }
  }

  async function confirmPayment(payload: { razorpay_payment_id: string; razorpay_signature: string }) {
    if (!checkout) return;
    try {
      await api.verifyBillingPayment({
        paymentId: checkout.paymentId,
        razorpay_order_id: checkout.orderId,
        razorpay_payment_id: payload.razorpay_payment_id,
        razorpay_signature: payload.razorpay_signature,
      });
      setNotice(`Payment received — ${checkout.planKey} plan activated for ${checkout.months} month${checkout.months > 1 ? 's' : ''}. Receipt is in the invoice history.`);
      setCheckout(null);
      load();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Payment verification failed.');
      setCheckout(null);
    }
  }

  const studentUsage = data ? (data.usage['students'] ?? 0) : 0;

  return (
    <PageLayout title="Plan and billing" crumbs={[
      { label: 'Workspace', href: '/app' }, { label: 'Administration', href: '/app/admin' }, { label: 'Plan and billing' },
    ]}>
      {loading && <div role="status" className="empty-state">Loading plan and billing…</div>}
      {error && <div role="alert" className="alert alert-error">{error}</div>}
      {notice && <div role="status" className="alert alert-info">{notice}</div>}
      {data && (
        <div style={{ display: 'grid', gap: 20 }}>
          <section className="section-card">
            <span className="eyebrow">Current subscription{billing?.status ? ` · ${billing.status}` : ''}</span>
            <h2>{data.plan.name}</h2>
            <p>{data.plan.description}</p>
            <p style={{ color: 'var(--text-muted)' }}>
              {billing?.periodEnd ? `Current period ends ${new Date(billing.periodEnd).toLocaleDateString()}.` : 'No billing period end is scheduled.'}
              {billing?.paused && billing.pausedUntil ? ` Paused until ${new Date(billing.pausedUntil).toLocaleDateString()}.` : ''}
              {billing?.readOnly ? ' Account is read-only — settle the outstanding invoice to restore access.' : ''}
            </p>
            <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap' }}>
              <Link href="/pricing" className="cs-button button-primary button-sm">Compare plans &amp; upgrade</Link>
              <button type="button" className="cs-button button-outline button-sm" onClick={pauseMonth} disabled={pausing || billing?.paused === true}>
                {pausing ? 'Pausing…' : billing?.paused ? 'Paused' : 'Pause one month'}
              </button>
            </div>
            <p style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: 10 }}>
              Pay online by card or UPI through Razorpay Checkout — card details never touch ClassSight.
              Manual invoices can still be paid by bank transfer and marked paid by our team.
            </p>
          </section>

          <section className="section-card">
            <h2>Pay online</h2>
            {paymentsEnabled === false && (
              <p role="status" style={{ color: 'var(--text-muted)' }}>
                Online payment is not set up yet. Our team can send a manual invoice you pay by bank transfer.
              </p>
            )}
            {paymentsEnabled === true && (
              <>
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit,minmax(160px,1fr))', gap: 12, marginBottom: 14 }}>
                  <label style={{ fontSize: '13px', fontWeight: 600 }}>
                    Plan
                    <select value={payPlan} onChange={(e) => setPayPlan(e.target.value)}
                      style={{ display: 'block', width: '100%', marginTop: 6, padding: '8px 10px', borderRadius: 8, border: '1px solid var(--line)' }}>
                      <option value="essential">Essential</option>
                      <option value="pro">Pro</option>
                      <option value="advanced">Advanced</option>
                    </select>
                  </label>
                  <label style={{ fontSize: '13px', fontWeight: 600 }}>
                    Pay for
                    <select value={payMonths} onChange={(e) => setPayMonths(Number(e.target.value))}
                      style={{ display: 'block', width: '100%', marginTop: 6, padding: '8px 10px', borderRadius: 8, border: '1px solid var(--line)' }}>
                      <option value={1}>1 month</option>
                      <option value={3}>3 months (−2.5%)</option>
                      <option value={6}>6 months (−5%)</option>
                      <option value={12}>12 months (−10%)</option>
                    </select>
                  </label>
                </div>
                <button type="button" className="cs-button button-primary" onClick={startCheckout} disabled={payBusy}>
                  {payBusy ? 'Starting checkout…' : `Pay with Razorpay — ${payPlan} · ${payMonths} month${payMonths > 1 ? 's' : ''}`}
                </button>
                <p style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: 10 }}>
                  The amount is calculated server-side from your current student count and the published price bands.
                  Test mode: use Razorpay test cards only.
                </p>
              </>
            )}
          </section>

          <section className="section-card">
            <h2>Student usage</h2>
            <p style={{ fontSize: '14px' }}>
              <strong>{Number(studentUsage).toLocaleString()}</strong> students enrolled
              {data.plan.limits.students != null && <> · plan covers up to <strong>{data.plan.limits.students.toLocaleString()}</strong></>}</p>
            {data.plan.limits.students != null && Number(studentUsage) > data.plan.limits.students && (
              <p role="status" style={{ color: 'var(--tier-review-text)' }}>
                You are above your plan band — extra students are billed at 1.25× the band per-student rate, capped at the next band. <Link href="/pricing">See pricing</Link>.
              </p>
            )}
          </section>

          <section className="section-card">
            <h2>Usage limits</h2>
            <div style={{ display: 'grid', gap: 18 }}>
              {Object.entries(data.plan.limits).map(([key, limit]) => {
                const rawUsage = data.usage[key];
                const current = typeof rawUsage === 'number' ? rawUsage : 0;
                const unlimited = limit === null;
                const percentage = unlimited ? 0 : Math.min(100, Math.round((current / Math.max(1, limit as number)) * 100));
                const reached = !unlimited && current >= (limit as number);
                return (
                  <div key={key} aria-label={`${labelForLimit(key)} usage`}>
                    <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12 }}>
                      <strong>{labelForLimit(key)}</strong>
                      <span>{current.toLocaleString()} / {unlimited ? 'Unlimited' : (limit as number).toLocaleString()}</span>
                    </div>
                    {!unlimited && (
                      <div role="progressbar" aria-valuenow={percentage} aria-valuemin={0} aria-valuemax={100}
                        aria-label={`${labelForLimit(key)} limit`} style={{ height: 8, marginTop: 6, background: 'var(--surface-raised)', borderRadius: 99 }}>
                        <div style={{ width: `${percentage}%`, height: '100%', background: reached ? 'var(--tier-absent-text)' : 'var(--accent)', borderRadius: 99 }} />
                      </div>
                    )}
                    {reached && <p role="status" style={{ color: 'var(--tier-absent-text)', margin: '6px 0 0' }}>
                      Plan limit reached. <Link href="/pricing">Upgrade to use more</Link>.
                    </p>}
                  </div>
                );
              })}
            </div>
          </section>

          <section className="section-card">
            <h2>Invoice history</h2>
            {!billing || billing.invoices.length === 0 ? (
              <p style={{ color: 'var(--text-muted)' }}>No invoices yet. Invoices are issued monthly once billing starts; the free pilot has no invoice.</p>
            ) : (
              <div className="cs-datatable-container">
                <div className="cs-datatable-scroll">
                  <table className="cs-datatable">
                    <thead>
                      <tr>
                        <th>Invoice</th><th>Period</th><th>Plan</th><th>Students</th>
                        <th>Subtotal</th><th>GST</th><th>Total</th><th>Status</th><th>Due</th>
                      </tr>
                    </thead>
                    <tbody>
                      {billing.invoices.map((inv) => (
                        <tr key={inv.id}>
                          <td>{inv.invoiceNumber}</td>
                          <td>{inv.periodMonth}</td>
                          <td style={{ textTransform: 'capitalize' }}>{inv.planKey}</td>
                          <td>{inv.studentCount}</td>
                          <td>{inr(inv.subtotalInr)}</td>
                          <td>{inr(inv.gstInr)}</td>
                          <td><strong>{inr(inv.totalInr)}</strong></td>
                          <td>{inv.status}{inv.paidAt ? ` · ${new Date(inv.paidAt).toLocaleDateString()}` : ''}</td>
                          <td>{inv.dueAt ? new Date(inv.dueAt).toLocaleDateString() : '—'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            )}
          </section>

          <section className="section-card">
            <h2>Online payment history</h2>
            {payments.length === 0 ? (
              <p style={{ color: 'var(--text-muted)' }}>No online payments yet.</p>
            ) : (
              <ul style={{ display: 'grid', gap: 8, fontSize: '13px' }}>
                {payments.map((p) => (
                  <li key={p.id} style={{ display: 'flex', justifyContent: 'space-between', gap: 12, flexWrap: 'wrap' }}>
                    <span>
                      <strong>{p.planKey}</strong> · {p.months} month{p.months > 1 ? 's' : ''} · {p.studentCount} students
                      <span style={{ color: 'var(--text-muted)' }}> · {new Date(p.createdAt).toLocaleDateString()}</span>
                      {p.razorpayPaymentId && <span style={{ color: 'var(--text-muted)' }}> · {p.razorpayPaymentId}</span>}
                    </span>
                    <span>
                      <strong>{inr(p.amountInr)}</strong>{' '}
                      <span style={{ color: p.status === 'PAID' ? 'var(--lagoon-600)' : 'var(--tier-review-text)', fontWeight: 700 }}>{p.status}</span>
                    </span>
                  </li>
                ))}
              </ul>
            )}
          </section>

          <section className="section-card">
            <h2>Included features</h2>
            <ul style={{ display: 'grid', gap: 8 }}>
              {Object.entries(data.featureCatalog).map(([feature, description]) => {
                const included = data.plan.features.includes(feature);
                return (
                  <li key={feature} style={{ display: 'flex', justifyContent: 'space-between', gap: 16 }}>
                    <span><strong>{feature}</strong> — {description}</span>
                    {included
                      ? <span aria-label="Included">Included</span>
                      : <Link href="/pricing" aria-label="Upgrade to use" style={{ color: 'var(--lagoon-600)', fontWeight: 700, whiteSpace: 'nowrap' }}>Upgrade to use</Link>}
                  </li>
                );
              })}
            </ul>
          </section>
        </div>
      )}
      {checkout && (
        <RazorpayCheckout
          session={checkout}
          onSuccess={(payload) => { void confirmPayment(payload); }}
          onCancel={() => { setCheckout(null); setNotice('Checkout closed — no payment was made.'); }}
          onFailed={(message) => { setCheckout(null); setError(message); }}
        />
      )}
    </PageLayout>
  );
}
