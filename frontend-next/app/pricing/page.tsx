'use client';

import React, { useEffect, useMemo, useState } from 'react';
import Link from 'next/link';
import { PublicShell } from '@/components/shell/PublicShell';
import { Accordion } from '@/components/ui';
import { api, type PublicPlanCatalog } from '@/lib/api';
import {
  PRICING_BANDS,
  PILOT_RULES,
  SERVICE_FEES,
  bandForStudents,
  calculateLockedQuote,
  type BillingMonths,
  type PlanKey,
} from '@/config/pricing';

const PLAN_ORDER: PlanKey[] = ['essential', 'pro', 'advanced'];
const PLAN_NAMES: Record<PlanKey, string> = {
  essential: 'Essential',
  pro: 'Pro',
  advanced: 'Advanced',
};
const inr = (n: number | string) => `₹${Number(n).toLocaleString('en-IN')}`;

export default function PricingPage() {
  const [catalog, setCatalog] = useState<PublicPlanCatalog | null>(null);
  const [studentCount, setStudentCount] = useState<number>(100);
  const [selectedPlan, setSelectedPlan] = useState<PlanKey>('pro');
  const [months, setMonths] = useState<BillingMonths>(1);

  useEffect(() => {
    api.getPublicPlans().then(setCatalog).catch(() => setCatalog(null));
  }, []);

  const matchedBand = bandForStudents(studentCount) ?? PRICING_BANDS[PRICING_BANDS.length - 1];
  const selectedBandIdx = Math.max(
    0,
    PRICING_BANDS.findIndex((b) => b.bandStudents === matchedBand.bandStudents)
  );
  const activeStudents = matchedBand.bandStudents;

  const planQuotes = useMemo(() => {
    return PLAN_ORDER.map((plan) => calculateLockedQuote({ plan, students: activeStudents, months }));
  }, [activeStudents, months]);

  const quoteFor = (planKey: PlanKey) =>
    planQuotes.find((q) => q.plan === planKey) ?? calculateLockedQuote({ plan: planKey, students: activeStudents, months });

  const activeQuote = quoteFor(selectedPlan);

  const planEntries = useMemo(
    () => PLAN_ORDER.filter((k) => catalog?.plans?.[k]).map((k) => [k, catalog!.plans[k]] as const),
    [catalog]
  );

  // Tiered feature lists: each plan shows what the previous tier lacks.
  const tierFeatures = (planKey: string): { base?: string; extras: string[] } => {
    const idx = PLAN_ORDER.indexOf(planKey as PlanKey);
    const prevKey = idx > 0 ? PLAN_ORDER[idx - 1] : null;
    const own = catalog?.plans?.[planKey]?.features || [];
    const prev = prevKey ? new Set(catalog?.plans?.[prevKey]?.features || []) : new Set<string>();
    const extras = own.filter((f) => !prev.has(f));
    return { base: prevKey ? catalog?.plans?.[prevKey]?.name : undefined, extras };
  };

  const filteredFeatures = Object.entries(catalog?.featureCatalog || {});
  const bundles = PRICING_BANDS;

  return (
    <PublicShell>
      <main id="main-content" className="cs-app-content" style={{ maxWidth: '1200px', margin: '0 auto', padding: '14px 24px 40px' }}>
        <header style={{ textAlign: 'center', marginBottom: '14px' }}>
          <span className="cs-eyebrow">Predictable Institutional Licensing</span>
          <h1 className="cs-page-title" style={{ fontSize: 'clamp(1.45rem, 2.6vw, 2.1rem)', margin: '4px 0 6px' }}>
            Plans shaped for your rollout.
          </h1>
          <p style={{ maxWidth: '640px', margin: '0 auto', color: 'var(--text-muted)', fontSize: '14px' }}>
            Monthly prices per student band, prepaid discounts for 3, 6 and 12 months.
            Custom quote only above 50,000 students.
          </p>
        </header>

        {/* ── PLAN CARDS ─────────────────────────────────────────── */}
        <div className="cs-pricing-cards-grid" style={{ marginBottom: '32px' }}>
          {(planEntries.length > 0 ? planEntries : PLAN_ORDER.map((k) => [k, { name: PLAN_NAMES[k], description: '', features: [], limits: {}, prices: { monthly: PRICING_BANDS[0][k], yearly: calculateLockedQuote({ plan: k, students: 100, months: 12 }).totalRupees } }] as const)).map(([planKey, p]) => {
            const isPro = planKey === 'pro';
            const firstBand = bundles[0];
            const fromPrice = firstBand[planKey as PlanKey];
            const tier = tierFeatures(planKey);
            const quote = quoteFor(planKey as PlanKey);
            return (
              <div
                key={planKey}
                className={`cs-plan-card ${isPro ? 'is-featured' : ''}`}
                style={{
                  border: isPro ? '2px solid var(--lagoon-600, #047857)' : '1px solid var(--line)',
                  borderRadius: 'var(--radius)',
                  padding: '14px 16px',
                  backgroundColor: 'var(--surface)',
                  display: 'flex',
                  flexDirection: 'column',
                  position: 'relative',
                }}
              >
                {isPro && (
                  <span
                    style={{
                      position: 'absolute',
                      top: '-12px',
                      left: '50%',
                      transform: 'translateX(-50%)',
                      backgroundColor: 'var(--lagoon-600, #047857)',
                      color: 'white',
                      padding: '2px 12px',
                      borderRadius: '999px',
                      fontSize: '11px',
                      fontWeight: '700',
                      letterSpacing: '0.05em',
                    }}
                  >
                    RECOMMENDED
                  </span>
                )}
                <h2 style={{ fontSize: '18px', fontWeight: '800', margin: '0 0 2px' }}>{p.name}</h2>
                <p style={{ fontSize: '12px', color: 'var(--text-muted)', minHeight: '28px', margin: '0 0 8px' }}>
                  {p.description}
                </p>
                <div style={{ padding: '8px 0', borderTop: '1px solid var(--line)', borderBottom: '1px solid var(--line)', marginBottom: '10px' }}>
                  <span style={{ fontSize: '22px', fontWeight: '800', color: 'var(--text)' }}>
                    {`From ${inr(fromPrice)}`}
                  </span>
                  <span style={{ fontSize: '13px', fontWeight: '600' }}>/month</span>
                  <span style={{ display: 'block', fontSize: '11px', color: 'var(--text-muted)', marginTop: '2px' }}>
                    up to {firstBand.bandStudents.toLocaleString('en-IN')} students · custom quote above 50,000
                  </span>
                  {!quote.customQuote && months > 1 && (
                    <span style={{ display: 'block', fontSize: '11px', color: 'var(--text-muted)', marginTop: '2px' }}>
                      {months} months: {inr(quote.totalRupees)} total ({inr(quote.monthlyEquivalentRupees)}/mo)
                    </span>
                  )}
                </div>

                <div style={{ flex: 1, marginBottom: '12px' }}>
                  <span style={{ fontSize: '11px', fontWeight: '700', color: 'var(--text)', textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                    {tier.base ? `Everything in ${tier.base}, plus:` : 'Includes:'}
                  </span>
                  <ul style={{ listStyle: 'none', padding: 0, margin: '6px 0 0', display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '4px 8px', fontSize: '11.5px' }}>
                    {tier.extras.map((feature) => (
                      <li key={feature} style={{ display: 'flex', gap: '4px' }}>
                        <span aria-hidden="true" style={{ color: 'var(--lagoon-600, #047857)', fontWeight: '700' }}>✓</span>
                        <span>{catalog?.featureCatalog[feature] || feature}</span>
                      </li>
                    ))}
                  </ul>
                </div>

                <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px' }}>
                  <Link href="/signup" className={`cs-button ${isPro ? 'button-primary' : 'button-outline'} button-sm button-wide`}>
                    Start free pilot
                  </Link>
                  <Link href={`/signup?plan=${planKey}`} className="cs-button button-ghost button-sm button-wide" style={{ fontSize: '12.5px' }}>
                    Buy {p.name}
                  </Link>
                </div>
              </div>
            );
          })}
        </div>

        {/* ── INTERACTIVE QUOTE CALCULATOR (SLIDER + LOCKED TABLE) ───── */}
        <section id="quote" style={{ marginBottom: '40px' }}>
          <div className="cs-datatable-container" style={{ maxWidth: '840px', margin: '0 auto', padding: '22px 24px' }}>
            <span className="cs-eyebrow">Instant estimate / तुरंत अनुमान</span>
            <h2 style={{ margin: '4px 0 14px', fontSize: '20px' }}>Interactive price calculator</h2>

            <div style={{ display: 'grid', gap: '16px' }}>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit,minmax(220px,1fr))', gap: '14px', alignItems: 'end' }}>
                <div>
                  <label htmlFor="pricing-student-slider" style={{ fontSize: '13px', fontWeight: 700, display: 'flex', justifyContent: 'space-between', marginBottom: 6 }}>
                    <span>Students</span>
                    <strong data-testid="slider-band-label">{studentCount.toLocaleString('en-IN')} (Band: up to {activeStudents.toLocaleString('en-IN')})</strong>
                  </label>
                  <input
                    id="pricing-student-slider"
                    type="range"
                    min={10}
                    max={50000}
                    step={10}
                    value={studentCount}
                    onChange={(e) => setStudentCount(Number(e.target.value))}
                    aria-label="Students slider"
                    style={{ width: '100%', accentColor: 'var(--primary, #047857)' }}
                  />
                </div>

                <label style={{ fontSize: '13px', fontWeight: '600' }}>
                  Students (up to)
                  <select
                    aria-label="Students band select"
                    value={selectedBandIdx}
                    onChange={(e) => {
                      const b = bundles[Number(e.target.value)];
                      if (b) setStudentCount(b.bandStudents);
                    }}
                    style={{ display: 'block', width: '100%', marginTop: '6px', padding: '8px 10px', borderRadius: '8px', border: '1px solid var(--line)' }}
                  >
                    {bundles.map((b, i) => (
                      <option key={b.bandStudents} value={i}>
                        {b.bandStudents.toLocaleString('en-IN')}
                      </option>
                    ))}
                  </select>
                </label>
              </div>

              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit,minmax(220px,1fr))', gap: '14px' }}>
                <fieldset style={{ border: 'none', padding: 0, margin: 0 }}>
                  <legend style={{ fontSize: '13px', fontWeight: '600', padding: 0 }}>Plan</legend>
                  <div style={{ display: 'flex', gap: '6px', marginTop: '6px', flexWrap: 'wrap' }}>
                    {PLAN_ORDER.map((planKey) => (
                      <button
                        key={planKey}
                        type="button"
                        onClick={() => setSelectedPlan(planKey)}
                        className={`cs-button ${selectedPlan === planKey ? 'button-primary' : 'button-secondary'} button-sm`}
                        aria-pressed={selectedPlan === planKey}
                      >
                        {PLAN_NAMES[planKey]}
                      </button>
                    ))}
                  </div>
                </fieldset>

                <fieldset style={{ border: 'none', padding: 0, margin: 0 }}>
                  <legend style={{ fontSize: '13px', fontWeight: '600', padding: 0 }}>Pay for</legend>
                  <div style={{ display: 'flex', gap: '6px', marginTop: '6px', flexWrap: 'wrap' }}>
                    {([1, 3, 6, 12] as BillingMonths[]).map((m) => (
                      <button
                        key={m}
                        type="button"
                        onClick={() => setMonths(m)}
                        className={`cs-button ${months === m ? 'button-primary' : 'button-secondary'} button-sm`}
                        aria-pressed={months === m}
                      >
                        {m === 1 ? '1 month' : `${m} months`}
                      </button>
                    ))}
                  </div>
                </fieldset>
              </div>

              <div
                data-testid="selected-quote-summary"
                style={{
                  padding: '14px 16px',
                  borderRadius: 'var(--radius)',
                  border: '1px solid var(--primary, #047857)',
                  background: 'var(--surface-raised)',
                  display: 'flex',
                  flexWrap: 'wrap',
                  justifyContent: 'space-between',
                  alignItems: 'center',
                  gap: 12,
                }}
              >
                <div>
                  <span style={{ fontSize: 12, fontWeight: 700, textTransform: 'uppercase', color: 'var(--text-muted)' }}>
                    Selected: {PLAN_NAMES[selectedPlan]} · Up to {activeStudents.toLocaleString('en-IN')} students · {months} {months === 1 ? 'month' : 'months'}
                  </span>
                  <div style={{ fontSize: 22, fontWeight: 800 }}>
                    {inr(activeQuote.totalRupees)} total
                    <span style={{ fontSize: 13, fontWeight: 600, color: 'var(--text-muted)', marginLeft: 8 }}>
                      ({inr(activeQuote.monthlyBandRupees)}/mo band · {inr(activeQuote.monthlyEquivalentRupees)}/mo effective)
                    </span>
                  </div>
                </div>
                {activeQuote.savingsRupees > 0 && (
                  <span className="oc-chip oc-chip-ok">Save {inr(activeQuote.savingsRupees)}</span>
                )}
              </div>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit,minmax(160px,1fr))', gap: '12px', marginTop: '16px' }}>
              {PLAN_ORDER.map((p) => {
                const q = quoteFor(p);
                const name = catalog?.plans?.[p]?.name || PLAN_NAMES[p];
                const isSelected = p === selectedPlan;
                return (
                  <div
                    key={p}
                    id={`quote-${p}`}
                    onClick={() => setSelectedPlan(p)}
                    style={{
                      padding: '12px',
                      border: isSelected ? '2px solid var(--primary, #047857)' : '1px solid var(--line)',
                      borderRadius: 'var(--radius)',
                      cursor: 'pointer',
                    }}
                  >
                    <div style={{ fontSize: '12px', fontWeight: '700', color: 'var(--text-muted)', textTransform: 'uppercase' }}>{name}</div>
                    <div style={{ fontSize: '20px', fontWeight: '800', marginTop: '4px' }}>{inr(q.totalRupees)}</div>
                    <div style={{ fontSize: '11.5px', color: 'var(--text-muted)' }}>
                      {inr(q.monthlyEquivalentRupees)}/mo · {inr(Math.round(q.monthlyEquivalentRupees / activeStudents))}/student/mo
                    </div>
                    {q.savingsRupees > 0 && (
                      <div style={{ fontSize: '11.5px', color: 'var(--lagoon-600, #047857)', fontWeight: '600' }}>
                        You save {inr(q.savingsRupees)} vs monthly
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
            <p style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '14px' }}>
              Prices in INR{catalog?.billing?.gstEnabled ? ` + ${catalog.billing.gstPercent}% GST` : ', GST extra once registered'}. Above 50,000 students or many campuses: custom quote.
            </p>
          </div>
        </section>

        {/* ── PRICE BANDS ─────────────────────────────────────────── */}
        <section style={{ marginBottom: '40px' }}>
          <div style={{ textAlign: 'center', marginBottom: '20px' }}>
            <span className="cs-eyebrow">Monthly bundle prices (INR, before GST)</span>
            <h2 style={{ fontSize: '22px', fontWeight: '800', margin: '4px 0 0' }}>Student bands</h2>
          </div>
          <div className="cs-datatable-container">
            <div className="cs-datatable-scroll">
              <table className="cs-datatable">
                <thead>
                  <tr>
                    <th>Up to students</th>
                    <th>Essential</th>
                    <th>Pro</th>
                    <th>Advanced</th>
                    <th>Per student (Essential)</th>
                  </tr>
                </thead>
                <tbody>
                  {bundles.map((band) => {
                    const size = band.bandStudents;
                    const ess = band.essential;
                    return (
                      <tr key={size}>
                        <td><strong>{size.toLocaleString('en-IN')}</strong></td>
                        <td>{inr(ess)}</td>
                        <td>{inr(band.pro)}</td>
                        <td>{inr(band.advanced)}</td>
                        <td>₹{(ess / size).toFixed(2)}</td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
          <div className="section-card" style={{ marginTop: '20px', maxWidth: '800px', marginLeft: 'auto', marginRight: 'auto' }}>
            <h3 style={{ marginTop: 0 }}>Ways to pay, pilot and extras</h3>
            <ul style={{ fontSize: '14px', color: 'var(--text-muted)', paddingLeft: '20px' }}>
              <li>Pay monthly, or prepay 3 months (−2.5%), 6 months (−5%) or 12 months (−10%). Prepaid totals round up to the next ₹100 minus ₹1.</li>
              <li>Discovery month after the pilot: any number of students, billed at the normal band price for the highest number used at month end — no surcharge.</li>
              <li>Extra students over the purchased band: 1.25 × (band monthly ÷ band size), never above the next band's price.</li>
              <li>Free pilot: {PILOT_RULES.freeDays} days, {PILOT_RULES.freeClassLimit} class, up to {PILOT_RULES.freeStudentLimit} students. Then a Discovery month at the normal bundle rate.</li>
              <li>Setup help {inr(SERVICE_FEES.setupHelp)}, training {inr(SERVICE_FEES.trainingPerSession)} per session; bigger rollouts are custom quotes.</li>
              <li>Pause a month any time. After a missed renewal there is a 7-day grace period, then read-only access — exports always work. Invoices are manual; online payment via Razorpay is available when configured.</li>
            </ul>
          </div>
        </section>

        {/* ── FEATURE COMPARISON ───────────────────────────────────── */}
        <section style={{ marginBottom: '40px' }}>
          <div style={{ marginBottom: '16px' }}>
            <span className="cs-eyebrow">Comprehensive Entitlements Matrix</span>
            <h2 style={{ fontSize: '22px', fontWeight: '800', margin: '4px 0 0' }}>
              Compare included capabilities
            </h2>
          </div>

          <div className="cs-datatable-container">
            <div className="cs-datatable-scroll">
              <table className="cs-datatable">
                <thead>
                  <tr>
                    <th style={{ width: '90px' }}>ID</th>
                    <th>Capability Name</th>
                    {planEntries.map(([key, plan]) => <th key={key} style={{ width: 110, textAlign: 'center' }}>{plan.name}</th>)}
                  </tr>
                </thead>
                <tbody>
                  {filteredFeatures.map(([id, name]) => (
                    <tr key={id}>
                      <td style={{ fontWeight: '700', fontFamily: 'monospace' }}>{id}</td>
                      <td><strong>{name}</strong></td>
                      {planEntries.map(([key, plan]) => (
                        <td key={key} style={{ textAlign: 'center' }}>
                          {plan.features.includes(id) ? <span style={{ color: 'var(--tier-auto, #047857)', fontWeight: '700' }}>✓</span> : <span style={{ color: 'var(--line-strong)' }}>—</span>}
                        </td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </section>

        {/* ── FAQ ─────────────────────────────────────────────────── */}
        <section style={{ maxWidth: '800px', margin: '0 auto' }}>
          <h2 style={{ fontSize: '20px', fontWeight: '800', textAlign: 'center', marginBottom: '20px' }}>
            Frequently Asked Pricing Questions
          </h2>
          <Accordion
            items={[
              {
                id: 'pq-1',
                title: 'How is pricing calculated?',
                content: 'You pick a plan and a student band ("up to N students"). Monthly billing uses the band price; 3, 6 and 12 month prepayments get a built-in discount. GST 18% applies once we are GST-registered.',
              },
              {
                id: 'pq-2',
                title: 'Can we pilot ClassSight in a single department first?',
                content: 'Yes — every new college starts with a free 14-day pilot: 1 class, up to 60 students. After the pilot a Discovery month bills the highest student count actually used.',
              },
              {
                id: 'pq-3',
                title: 'Is on-premise deployment available for data sovereignty?',
                content: 'Yes, on-premise air-gapped Docker Compose and Kubernetes deployments are available under the Advanced plan for institutions requiring strict local data residency.',
              },
            ]}
          />
        </section>
      </main>
    </PublicShell>
  );
}
