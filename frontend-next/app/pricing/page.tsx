'use client';

import React, { useEffect, useMemo, useState } from 'react';
import Link from 'next/link';
import { PublicShell } from '@/components/shell/PublicShell';
import { Accordion } from '@/components/ui';
import { api, type PublicPlanCatalog } from '@/lib/api';

const PLAN_ORDER = ['essential', 'pro', 'advanced'];
const inr = (n: number | string) => `₹${Number(n).toLocaleString('en-IN')}`;

export default function PricingPage() {
  const [catalog, setCatalog] = useState<PublicPlanCatalog | null>(null);
  const [bandIndex, setBandIndex] = useState(0);
  const [months, setMonths] = useState(1);
  const [calculation, setCalculation] = useState<any>(null);

  useEffect(() => {
    api.getPublicPlans().then(setCatalog).catch(() => setCatalog(null));
  }, []);

  const bundles = catalog?.billing?.bundles || [];
  const band = bundles[Math.min(bandIndex, Math.max(0, bundles.length - 1))] as
    | Record<string, number | string>
    | undefined;
  const students = band ? Number(band.bandStudents) : 100;
  const planEntries = useMemo(
    () => PLAN_ORDER.filter((k) => catalog?.plans?.[k]).map((k) => [k, catalog!.plans[k]] as const),
    [catalog]
  );

  useEffect(() => {
    if (!catalog || !band) return;
    let cancelled = false;
    // Quote every plan for the selected band/months so cards can show totals too.
    Promise.all(
      PLAN_ORDER.map((p) =>
        api.calculatePublicPlan({ plan: p, students, months }).catch(() => null)
      )
    ).then((results) => {
      if (!cancelled) setCalculation({ students, months, results });
    });
    return () => {
      cancelled = true;
    };
  }, [catalog, band, students, months]);

  const quoteFor = (planKey: string) =>
    calculation?.results?.[PLAN_ORDER.indexOf(planKey)] || null;

  // Tiered feature lists: each plan shows what the previous tier lacks.
  const tierFeatures = (planKey: string): { base?: string; extras: string[] } => {
    const idx = PLAN_ORDER.indexOf(planKey);
    const prevKey = idx > 0 ? PLAN_ORDER[idx - 1] : null;
    const own = catalog?.plans?.[planKey]?.features || [];
    const prev = prevKey ? new Set(catalog?.plans?.[prevKey]?.features || []) : new Set<string>();
    const extras = own.filter((f) => !prev.has(f));
    return { base: prevKey ? catalog?.plans?.[prevKey]?.name : undefined, extras };
  };

  const filteredFeatures = Object.entries(catalog?.featureCatalog || {});

  return (
    <PublicShell>
      <main id="main-content" className="cs-app-content" style={{ maxWidth: '1200px', margin: '0 auto', padding: '20px 24px 48px' }}>
        <header style={{ textAlign: 'center', marginBottom: '20px' }}>
          <span className="cs-eyebrow">Predictable Institutional Licensing</span>
          <h1 className="cs-page-title" style={{ fontSize: 'clamp(1.6rem, 3vw, 2.4rem)', margin: '6px 0 8px' }}>
            Plans shaped for your rollout.
          </h1>
          <p style={{ maxWidth: '640px', margin: '0 auto', color: 'var(--text-muted)', fontSize: '15px' }}>
            Monthly prices per student band, prepaid discounts for 3, 6 and 12 months.
            Custom quote only above 50,000 students.
          </p>
        </header>

        {/* ── PLAN CARDS ─────────────────────────────────────────── */}
        <div className="cs-pricing-cards-grid" style={{ marginBottom: '40px' }}>
          {planEntries.map(([planKey, p], idx) => {
            const isPro = planKey === 'pro';
            const firstBand = bundles[0] as Record<string, number | string> | undefined;
            const fromPrice = firstBand ? Number(firstBand[planKey]) : p.prices.monthly;
            const tier = tierFeatures(planKey);
            const quote = quoteFor(planKey);
            return (
              <div
                key={planKey}
                className={`cs-plan-card ${isPro ? 'is-featured' : ''}`}
                style={{
                  border: isPro ? '2px solid var(--lagoon-600, #047857)' : '1px solid var(--line)',
                  borderRadius: 'var(--radius)',
                  padding: '20px 20px',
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
                <h2 style={{ fontSize: '19px', fontWeight: '800', margin: '0 0 4px' }}>{p.name}</h2>
                <p style={{ fontSize: '12.5px', color: 'var(--text-muted)', minHeight: '32px', margin: '0 0 12px' }}>
                  {p.description}
                </p>
                <div style={{ padding: '10px 0', borderTop: '1px solid var(--line)', borderBottom: '1px solid var(--line)', marginBottom: '14px' }}>
                  <span style={{ fontSize: '24px', fontWeight: '800', color: 'var(--text)' }}>
                    {fromPrice != null ? `From ${inr(fromPrice)}` : 'Custom quote'}
                  </span>
                  <span style={{ fontSize: '13px', fontWeight: '600' }}>/month</span>
                  <span style={{ display: 'block', fontSize: '11px', color: 'var(--text-muted)', marginTop: '2px' }}>
                    up to {firstBand ? Number(firstBand.bandStudents).toLocaleString('en-IN') : '100'} students · custom quote above 50,000
                  </span>
                  {quote && !quote.customQuote && months > 1 && (
                    <span style={{ display: 'block', fontSize: '11px', color: 'var(--text-muted)', marginTop: '2px' }}>
                      {months} months: {inr(quote.totalRupees)} total ({inr(quote.monthlyEquivalentRupees)}/mo)
                    </span>
                  )}
                </div>

                <div style={{ flex: 1, marginBottom: '16px' }}>
                  <span style={{ fontSize: '11px', fontWeight: '700', color: 'var(--text)', textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                    {tier.base ? `Everything in ${tier.base}, plus:` : 'Includes:'}
                  </span>
                  <ul style={{ listStyle: 'none', padding: 0, margin: '8px 0 0', display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '6px 10px', fontSize: '12px' }}>
                    {tier.extras.map((feature) => (
                      <li key={feature} style={{ display: 'flex', gap: '4px' }}>
                        <span aria-hidden="true" style={{ color: 'var(--lagoon-600, #047857)', fontWeight: '700' }}>✓</span>
                        <span>{catalog?.featureCatalog[feature] || feature}</span>
                      </li>
                    ))}
                  </ul>
                </div>

                <div style={{ display: 'grid', gap: '8px' }}>
                  <Link href="/signup" className={`cs-button ${isPro ? 'button-primary' : 'button-outline'} button-wide`}>
                    Start free pilot
                  </Link>
                  <Link href={`/pricing#quote-${planKey}`} className="cs-button button-ghost button-wide" style={{ fontSize: '12px' }}>
                    See {months}-month price below
                  </Link>
                </div>
              </div>
            );
          })}
        </div>
        {!catalog && <p role="status" style={{ textAlign: 'center' }}>Plan catalog is unavailable. Please try again later.</p>}

        {/* ── QUOTE CALCULATOR ────────────────────────────────────── */}
        {catalog?.billing && (
          <section id="quote" style={{ marginBottom: '40px' }}>
            <div className="cs-datatable-container" style={{ maxWidth: '760px', margin: '0 auto', padding: '20px 24px' }}>
              <span className="cs-eyebrow">Instant estimate / तुरंत अनुमान</span>
              <h2 style={{ margin: '4px 0 16px', fontSize: '20px' }}>Price calculator</h2>
              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit,minmax(200px,1fr))', gap: '14px' }}>
                <label style={{ fontSize: '13px', fontWeight: '600' }}>
                  Students (up to)
                  <select
                    value={bandIndex}
                    onChange={(e) => setBandIndex(Number(e.target.value))}
                    style={{ display: 'block', width: '100%', marginTop: '6px', padding: '8px 10px', borderRadius: '8px', border: '1px solid var(--line)' }}
                  >
                    {bundles.map((b, i) => (
                      <option key={i} value={i}>
                        {Number(b.bandStudents).toLocaleString('en-IN')}
                      </option>
                    ))}
                  </select>
                </label>
                <fieldset style={{ border: 'none', padding: 0, margin: 0 }}>
                  <legend style={{ fontSize: '13px', fontWeight: '600', padding: 0 }}>Pay for</legend>
                  <div style={{ display: 'flex', gap: '6px', marginTop: '6px', flexWrap: 'wrap' }}>
                    {[1, 3, 6, 12].map((m) => (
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

              <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit,minmax(160px,1fr))', gap: '12px', marginTop: '18px' }}>
                {PLAN_ORDER.map((p) => {
                  const q = quoteFor(p);
                  const name = catalog?.plans?.[p]?.name || p;
                  return (
                    <div key={p} id={`quote-${p}`} style={{ padding: '12px', border: '1px solid var(--line)', borderRadius: 'var(--radius)' }}>
                      <div style={{ fontSize: '12px', fontWeight: '700', color: 'var(--text-muted)', textTransform: 'uppercase' }}>{name}</div>
                      {q == null ? (
                        <div style={{ fontSize: '13px', marginTop: '6px' }}>…</div>
                      ) : q.customQuote ? (
                        <div style={{ fontSize: '13px', marginTop: '6px' }}>Custom quote</div>
                      ) : (
                        <>
                          <div style={{ fontSize: '20px', fontWeight: '800', marginTop: '4px' }}>{inr(q.totalRupees)}</div>
                          <div style={{ fontSize: '11.5px', color: 'var(--text-muted)' }}>
                            {inr(q.monthlyEquivalentRupees)}/mo · {inr(Math.round(Number(q.monthlyEquivalentRupees) / students))}/student/mo
                          </div>
                          {Number(q.savingsRupees) > 0 && (
                            <div style={{ fontSize: '11.5px', color: 'var(--lagoon-600, #047857)', fontWeight: '600' }}>
                              You save {inr(q.savingsRupees)} vs monthly
                            </div>
                          )}
                        </>
                      )}
                    </div>
                  );
                })}
              </div>
              <p style={{ fontSize: '12px', color: 'var(--text-muted)', marginTop: '14px' }}>
                Prices in INR{catalog.billing.gstEnabled ? ` + ${catalog.billing.gstPercent}% GST` : ', GST extra once registered'}. Above 50,000 students or many campuses: custom quote.
              </p>
            </div>
          </section>
        )}

        {/* ── PRICE BANDS ─────────────────────────────────────────── */}
        {catalog?.billing && (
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
                    {bundles.map((band, i) => {
                      const size = Number(band.bandStudents);
                      const ess = Number(band.essential);
                      return (
                        <tr key={i}>
                          <td><strong>{size.toLocaleString('en-IN')}</strong></td>
                          <td>{inr(ess)}</td>
                          <td>{inr(Number(band.pro))}</td>
                          <td>{inr(Number(band.advanced))}</td>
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
                <li>Free pilot: {catalog.billing.pilot.freeDays} days, {catalog.billing.pilot.freeClassLimit} class, up to {catalog.billing.pilot.freeStudentLimit} students. Then a Discovery month at the normal bundle rate.</li>
                <li>Setup help ₹{catalog.billing.services.setupHelp?.toLocaleString('en-IN')}, training ₹{catalog.billing.services.trainingPerSession?.toLocaleString('en-IN')} per session; bigger rollouts are custom quotes.</li>
                <li>Pause a month any time. After a missed renewal there is a 7-day grace period, then read-only access — exports always work. Invoices are manual; online payment via Razorpay is available when configured.</li>
              </ul>
            </div>
          </section>
        )}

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
                      <td>
                      <strong>{name}</strong>
                      </td>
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
