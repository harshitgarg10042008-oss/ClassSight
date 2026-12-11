'use client';

import { useEffect, useState } from 'react';
import { api, type PublicPlanCatalog } from '@/lib/api';

export function OwnerEntitlements() {
  const [copied, setCopied] = useState(false);
  const [catalog, setCatalog] = useState<PublicPlanCatalog | null>(null);
  useEffect(() => { api.getPublicPlans().then(setCatalog).catch(() => setCatalog(null)); }, []);
  const plans = Object.entries(catalog?.plans || {});
  const features = Object.entries(catalog?.featureCatalog || {});
  const config = JSON.stringify(catalog, null, 2);
  return <section className="section-card"><div className="section-head"><div><span className="eyebrow">Backend plan catalog</span><h2>Entitlement matrix</h2></div><button className="button button-outline" disabled={!catalog} onClick={() => { navigator.clipboard.writeText(config).then(() => setCopied(true)); }}>{copied ? 'Copied' : 'Copy config'}</button></div><p className="muted">The catalog is served by the backend and is the source used by runtime plan enforcement.</p><div className="feature-table">{features.map(([id, name]) => <div className="feature-row" key={id}><span>{id}</span><strong>{name}</strong>{plans.map(([key, plan]) => <span className={plan.features.includes(id) ? 'badge' : ''} key={key}>{plan.features.includes(id) ? 'Included' : '—'}</span>)}</div>)}</div>{!catalog && <p role="status">Plan catalog is unavailable.</p>}</section>;
}
