'use client';

import React, { useEffect, useState } from 'react';
import { PageLayout } from '@/components/PageLayout';
import { api, type TenantPlan } from '@/lib/api';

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

export default function PlanPage() {
  const [data, setData] = useState<TenantPlan | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    api.getAdminPlan()
      .then(setData)
      .catch((reason) => setError(reason instanceof Error ? reason.message : 'Could not load plan information.'))
      .finally(() => setLoading(false));
  }, []);

  return (
    <PageLayout title="Plan and usage" crumbs={[
      { label: 'Workspace', href: '/app' }, { label: 'Administration', href: '/app/admin' }, { label: 'Plan and usage' },
    ]}>
      {loading && <div role="status" className="empty-state">Loading plan and usage…</div>}
      {error && <div role="alert" className="alert alert-error">{error}</div>}
      {data && (
        <div style={{ display: 'grid', gap: 20 }}>
          <section className="section-card">
            <span className="eyebrow">Current subscription · {data.status}</span>
            <h2>{data.plan.name}</h2>
            <p>{data.plan.description}</p>
            <p style={{ color: 'var(--text-muted)' }}>
              {data.periodEnd ? `Current period ends ${new Date(data.periodEnd).toLocaleDateString()}.` : 'No billing period end is scheduled.'}
            </p>
            <p>Plan changes and payment processing are managed by your ClassSight account representative.</p>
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
                      Plan limit reached. Contact your account representative to discuss an upgrade.
                    </p>}
                  </div>
                );
              })}
            </div>
          </section>

          <section className="section-card">
            <h2>Included features</h2>
            <ul style={{ display: 'grid', gap: 8 }}>
              {Object.entries(data.featureCatalog).map(([feature, description]) => {
                const included = data.plan.features.includes(feature);
                return (
                  <li key={feature} style={{ display: 'flex', justifyContent: 'space-between', gap: 16 }}>
                    <span><strong>{feature}</strong> — {description}</span>
                    <span aria-label={included ? 'Included' : 'Not included'}>{included ? 'Included' : 'Not included'}</span>
                  </li>
                );
              })}
            </ul>
            <p style={{ color: 'var(--text-muted)' }}>A feature or limit restriction is enforced by the service; contact your account representative for plan options.</p>
          </section>
        </div>
      )}
    </PageLayout>
  );
}
