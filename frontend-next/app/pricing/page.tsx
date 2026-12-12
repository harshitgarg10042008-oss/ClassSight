'use client';

import React, { useEffect, useState } from 'react';
import Link from 'next/link';
import { PublicShell } from '@/components/shell/PublicShell';
import { Accordion } from '@/components/ui';
import { api, type PublicPlanCatalog } from '@/lib/api';

export default function PricingPage() {
  const [filterCategory, setFilterCategory] = useState<'ALL' | 'CORE'>('ALL');
  const [catalog, setCatalog] = useState<PublicPlanCatalog | null>(null);
  const [students, setStudents] = useState(300);
  const [plan, setPlan] = useState('essential');
  const [term, setTerm] = useState('monthly');
  const [founding, setFounding] = useState(false);
  const [publicRural, setPublicRural] = useState(false);
  const [calculation, setCalculation] = useState<any>(null);

  useEffect(() => {
    api.getPublicPlans().then(setCatalog).catch(() => setCatalog(null));
  }, []);
  async function calculateQuote() {
    try {
      setCalculation(await api.calculatePublicPlan({ plan, students, term, founding, publicRural, mode: 'bundle' }));
    } catch {
      setCalculation(null);
    }
  }
  const planEntries = Object.entries(catalog?.plans || {});
  const filteredFeatures = Object.entries(catalog?.featureCatalog || {}).filter(([id]) =>
    filterCategory !== 'CORE' || id.startsWith('FT'));

  return (
    <PublicShell>
      <main id="main-content" className="cs-app-content" style={{ maxWidth: '1200px', margin: '0 auto', padding: '48px 24px' }}>
        <header style={{ textAlign: 'center', marginBottom: '48px' }}>
          <span className="cs-eyebrow">Predictable Institutional Licensing</span>
          <h1 className="cs-page-title" style={{ fontSize: 'clamp(2rem, 4vw, 3.2rem)', margin: '8px 0 16px' }}>
            Plans shaped for your rollout.
          </h1>
          <p style={{ maxWidth: '640px', margin: '0 auto', color: 'var(--text-muted)', fontSize: '16px' }}>
            Plans and included limits are configured centrally. Contact our team for campus-wide or
            department-specific licensing and payment options.
          </p>
        </header>

        {/* ── PLAN CARDS ─────────────────────────────────────────── */}
        <div className="cs-pricing-cards-grid" style={{ marginBottom: '64px' }}>
          {planEntries.map(([planKey, p]) => {
            const isPro = planKey === 'pro';
            const monthlyPrice = p.prices.monthly;
            const priceLabel = monthlyPrice === null ? 'Contact us' : `${catalog?.currency} ${monthlyPrice}/month`;
            return (
              <div
                key={planKey}
                className={`cs-plan-card ${isPro ? 'is-featured' : ''}`}
                style={{
                  border: isPro ? '2px solid var(--lagoon-600)' : '1px solid var(--line)',
                  borderRadius: 'var(--radius)',
                  padding: '32px 24px',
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
                      backgroundColor: 'var(--lagoon-600)',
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
                <h2 style={{ fontSize: '20px', fontWeight: '800', margin: '0 0 8px' }}>{p.name}</h2>
                <p style={{ fontSize: '13px', color: 'var(--text-muted)', minHeight: '40px', margin: '0 0 20px' }}>
                  {p.description}
                </p>
                <div style={{ padding: '16px 0', borderTop: '1px solid var(--line)', borderBottom: '1px solid var(--line)', marginBottom: '24px' }}>
                  <span style={{ fontSize: '28px', fontWeight: '800', color: 'var(--text)' }}>
                    {priceLabel}
                  </span>
                  <span style={{ display: 'block', fontSize: '11px', color: 'var(--text-muted)', marginTop: '4px' }}>
                    Monthly pricing is shown when configured
                  </span>
                </div>

                <div style={{ flex: 1, marginBottom: '24px' }}>
                  <span style={{ fontSize: '12px', fontWeight: '700', color: 'var(--text)', textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                    Key Capabilities:
                  </span>
                  <ul style={{ listStyle: 'none', padding: 0, margin: '12px 0 0', display: 'grid', gap: '10px', fontSize: '13px' }}>
                    {p.features.slice(0, 5).map((feature) => (
                      <li key={feature}>✓ {catalog?.featureCatalog[feature] || feature}</li>
                    ))}
                  </ul>
                </div>

                <Link
                  href="/book-demo"
                  className={`cs-button ${isPro ? 'button-primary' : 'button-outline'} button-wide`}
                >
                  Request Institutional Quote
                </Link>
              </div>
            );
          })}
        </div>
        {!catalog && <p role="status" style={{ textAlign: 'center' }}>Plan catalog is unavailable. Please try again later.</p>}

        {/* ── FEATURE COMPARISON ───────────────────────────────────── */}
        <section style={{ marginBottom: '64px' }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-end', marginBottom: '20px', flexWrap: 'wrap', gap: '16px' }}>
            <div>
              <span className="cs-eyebrow">Comprehensive Entitlements Matrix</span>
              <h2 style={{ fontSize: '24px', fontWeight: '800', margin: '4px 0 0' }}>
                Compare included capabilities
              </h2>
            </div>
            <div style={{ display: 'flex', gap: '8px' }}>
              <button
                type="button"
                className={`cs-button ${filterCategory === 'ALL' ? 'button-primary' : 'button-secondary'} button-sm`}
                onClick={() => setFilterCategory('ALL')}
              >
                All ({Object.keys(catalog?.featureCatalog || {}).length})
              </button>
              <button
                type="button"
                className={`cs-button ${filterCategory === 'CORE' ? 'button-primary' : 'button-secondary'} button-sm`}
                onClick={() => setFilterCategory('CORE')}
              >
                Core features
              </button>
            </div>
          </div>

          <div className="cs-datatable-container">
            <div className="cs-datatable-scroll">
              <table className="cs-datatable">
                <thead>
                  <tr>
                    <th style={{ width: '90px' }}>ID</th>
                    <th>Capability Name</th>
                    <th style={{ width: '130px' }}>Module</th>
                    {planEntries.map(([key, plan]) => <th key={key} style={{ width: 110, textAlign: 'center' }}>{plan.name}</th>)}
                    <th style={{ width: '120px', textAlign: 'center' }}>Status</th>
                  </tr>
                </thead>
                <tbody>
                  {filteredFeatures.map(([id, name]) => (
                  <tr key={id}>
                    <td style={{ fontWeight: '700', fontFamily: 'monospace' }}>{id}</td>
                      <td>
                      <strong>{name}</strong>
                      </td>
                    <td style={{ color: 'var(--text-muted)' }}>Platform</td>
                    {planEntries.map(([key, plan]) => (
                      <td key={key} style={{ textAlign: 'center' }}>
                        {plan.features.includes(id) ? <span style={{ color: 'var(--tier-auto)', fontWeight: '700' }}>✓</span> : <span style={{ color: 'var(--line-strong)' }}>—</span>}
                      </td>
                    ))}
                    <td style={{ textAlign: 'center' }}>Available</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </section>

        <section style={{ marginBottom: '64px' }}>
          <div className="cs-datatable-container" style={{ maxWidth: '800px', margin: '0 auto', padding: '24px' }}>
            <span className="cs-eyebrow">Monthly estimate / मासिक अनुमान</span>
            <h2 style={{ margin: '6px 0 20px' }}>Plan calculator</h2>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit,minmax(180px,1fr))', gap: '12px' }}>
              <label>Peak students
                <input type="number" min={1} value={students} onChange={(e) => setStudents(Number(e.target.value))} />
              </label>
              <label>Plan
                <select value={plan} onChange={(e) => setPlan(e.target.value)}>
                  <option value="essential">Essential</option>
                  <option value="pro">Pro</option>
                  <option value="advanced">Advanced</option>
                </select>
              </label>
              <label>Billing term
                <select value={term} onChange={(e) => setTerm(e.target.value)}>
                  <option value="monthly">Monthly</option>
                  <option value="quarterly">Quarterly (-10%)</option>
                  <option value="semester">Semester (-15%)</option>
                  <option value="yearly">Yearly (-20%)</option>
                </select>
              </label>
            </div>
            <div style={{ display: 'flex', gap: '18px', flexWrap: 'wrap', marginTop: '14px' }}>
              <label><input type="checkbox" checked={founding} onChange={(e) => setFounding(e.target.checked)} /> Founding college</label>
              <label><input type="checkbox" checked={publicRural} onChange={(e) => setPublicRural(e.target.checked)} /> Public / rural</label>
            </div>
            <button type="button" className="cs-button button-primary" style={{ marginTop: '16px' }} onClick={calculateQuote}>
              Calculate
            </button>
            {calculation && (
              <div role="status" style={{ marginTop: '16px', padding: '14px', background: 'var(--surface-raised)', borderRadius: 'var(--radius)' }}>
                {calculation.customQuote ? calculation.message : (
                  <>
                    <strong>Subtotal: ₹{Number(calculation.subtotalRupees).toLocaleString('en-IN')}</strong>
                    <span style={{ display: 'block' }}>GST 18%: ₹{Number(calculation.gstRupees).toLocaleString('en-IN')}</span>
                    <strong>Total: ₹{Number(calculation.totalRupees).toLocaleString('en-IN')}</strong>
                  </>
                )}
              </div>
            )}
          </div>
        </section>

        {/* ── FAQ ─────────────────────────────────────────────────── */}
        <section style={{ maxWidth: '800px', margin: '0 auto' }}>
          <h2 style={{ fontSize: '22px', fontWeight: '800', textAlign: 'center', marginBottom: '24px' }}>
            Frequently Asked Pricing Questions
          </h2>
          <Accordion
            items={[
              {
                id: 'pq-1',
                title: 'How is pricing calculated?',
                content: 'Plan limits and subscription details are provided by our team. Usage limits are shown in the tenant administration plan page.',
              },
              {
                id: 'pq-2',
                title: 'Can we pilot ClassSight in a single department first?',
                content: 'Yes. Most universities start with our Essential or Pro pilot covering 2–3 departments for one academic semester before institution-wide rollout.',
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
