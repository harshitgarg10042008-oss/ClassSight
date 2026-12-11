'use client';

import { useEffect, useState } from 'react';
import { api, type PublicPlanCatalog } from '@/lib/api';

const capabilities = ['Capture attendance', 'Review and finalise', 'Enrol students', 'Edit timetable', 'Manage consent', 'View audit log'];

const roles: [role: string, granted: string[]][] = [
  ['Institution admin', ['Review and finalise', 'Enrol students', 'Edit timetable', 'Manage consent', 'View audit log']],
  ['HOD', ['Capture attendance', 'Review and finalise', 'Edit timetable', 'View audit log']],
  ['Faculty', ['Capture attendance', 'Review and finalise', 'Enrol students']],
  ['Student', []],
  ['Platform owner', ['View audit log']],
];

export function RolesMatrix() {
  return (
    <section className="section-card" aria-labelledby="roles-matrix">
      <div className="section-head">
        <div>
          <h2 id="roles-matrix">Role and capability matrix</h2>
          <p className="hint">Every capability below is checked by the API, not only hidden in the interface.</p>
        </div>
      </div>
      <div className="table-wrap">
        <table>
          <caption className="sr-only">Capabilities granted per role</caption>
          <thead>
            <tr><th scope="col">Role</th>{capabilities.map((capability) => <th key={capability} scope="col">{capability}</th>)}</tr>
          </thead>
          <tbody>
            {roles.map(([role, granted]) => (
              <tr key={role}>
                <th scope="row">{role}</th>
                {capabilities.map((capability) => (
                  <td key={`${role}-${capability}`}>{granted.includes(capability) ? <span className="badge badge-green">Allowed</span> : <span className="muted">—</span>}</td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="hint" style={{ marginTop: 12 }}>Students can read their own attendance and raise a dispute; they cannot capture or finalise.</p>
    </section>
  );
}

export function EntitlementMatrix({ interactive = false }: { interactive?: boolean }) {
  const [catalog, setCatalog] = useState<PublicPlanCatalog | null>(null);
  useEffect(() => { api.getPublicPlans().then(setCatalog).catch(() => setCatalog(null)); }, []);
  const plans = Object.entries(catalog?.plans || {});
  const features = Object.entries(catalog?.featureCatalog || {});
  return (
    <section className="section-card" aria-labelledby="entitlement-matrix">
      <div className="section-head">
        <div>
          <h2 id="entitlement-matrix">Plan and entitlement matrix</h2>
          <p className="hint">Loaded from the backend plan catalog. Plan entitlements are enforced by the API.</p>
        </div>
        <span className="badge badge-blue">{features.length} features</span>
      </div>
      <div className="table-wrap">
        <table>
          <caption className="sr-only">Feature availability per plan</caption>
          <thead>
            <tr><th scope="col">Feature</th>{plans.map(([key, plan]) => <th key={key} scope="col">{plan.name}</th>)}</tr>
          </thead>
          <tbody>
            {features.map(([feature, name]) => (
              <tr key={feature}>
                <th scope="row"><code>{feature}</code> {name}</th>
                {plans.map(([key, plan]) => (
                  <td key={`${feature}-${key}`}>
                    {plan.features.includes(feature) ? <span className="badge badge-green">Included</span> : <span className="muted">—</span>}
                  </td>
                ))}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {interactive && <p className="hint" style={{ marginTop: 12 }}>Editing entitlements happens in the configuration files, not in this table.</p>}
    </section>
  );
}

export function FeatureFlags() {
  const [catalog, setCatalog] = useState<PublicPlanCatalog | null>(null);
  useEffect(() => { api.getPublicPlans().then(setCatalog).catch(() => setCatalog(null)); }, []);
  const features = Object.entries(catalog?.featureCatalog || {});
  return (
    <section className="section-card" aria-labelledby="feature-flags">
      <div className="section-head">
        <div>
          <h2 id="feature-flags">Plan feature catalog</h2>
          <p className="hint">Feature availability is configured on the backend and enforced by the API.</p>
        </div>
        <span className="badge badge-blue">{features.length} features</span>
      </div>
      <div className="flag-list">
        {features.map(([id, name]) => <div className="flag-row" key={id}><span><code>{id}</code> {name}</span></div>)}
      </div>
    </section>
  );
}
