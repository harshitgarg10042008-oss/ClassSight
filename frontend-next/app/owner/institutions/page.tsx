'use client';

import React, { useState } from 'react';
import Link from 'next/link';
import { useOwnerData, OwnerError, OwnerLoading, Pager, fmtDate, type Page } from '@/components/owner/ownerUi';
import { useI18n, translations } from '@/lib/i18n';

type Institution = {
  id: number; name: string; slug: string; tenantStatus: string; institutionType: string | null;
  city: string | null; state: string | null; createdAt: string; planKey: string;
  subscriptionStatus: string | null; periodEnd: string | null; status: string;
  studentCount: number; facultyCount: number;
};

const STATUS_KEYS: Record<string, keyof typeof translations.en> = {
  PILOT: 'ocStatusPilot', ACTIVE: 'ocStatusActive', EXPIRED: 'ocStatusExpired',
};

export default function OwnerInstitutionsPage() {
  const { t } = useI18n();
  const [plan, setPlan] = useState('');
  const [status, setStatus] = useState('');
  const [city, setCity] = useState('');
  const [state, setState] = useState('');
  const [type, setType] = useState('');
  const [q, setQ] = useState('');
  const [applied, setApplied] = useState({ plan: '', status: '', city: '', state: '', type: '', q: '' });
  const [page, setPage] = useState(0);
  const size = 20;

  const params = new URLSearchParams({ page: String(page), size: String(size) });
  for (const [k, v] of Object.entries(applied)) if (v) params.set(k, v);
  const { data, loading, error, reload } = useOwnerData<Page<Institution>>(`/institutions?${params}`);

  function apply(e: React.FormEvent) {
    e.preventDefault();
    setApplied({ plan, status, city, state, type, q });
    setPage(0);
  }

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <span className="oc-eyebrow">{t('ocPlatformConsole')}</span>
          <h1>{t('ocNavInstitutions')}</h1>
          <p className="oc-sub">{t('ocInstSub')}</p>
        </div>
      </header>

      <form className="oc-filters" onSubmit={apply}>
        <input className="oc-input" placeholder={t('ocSearchPh')} value={q} onChange={(e) => setQ(e.target.value)} aria-label={t('ocSearchAria')} />
        <select className="oc-input" value={plan} onChange={(e) => setPlan(e.target.value)} aria-label={t('ocThPlan')}>
          <option value="">{t('ocAllPlans')}</option>
          <option value="essential">Essential</option>
          <option value="pro">Pro</option>
          <option value="advanced">Advanced</option>
        </select>
        <select className="oc-input" value={status} onChange={(e) => setStatus(e.target.value)} aria-label={t('ocThStatus')}>
          <option value="">{t('ocAllStatuses')}</option>
          <option value="PILOT">{t('ocStatusPilot')}</option>
          <option value="ACTIVE">{t('ocStatusActive')}</option>
          <option value="EXPIRED">{t('ocStatusExpired')}</option>
        </select>
        <input className="oc-input" placeholder={t('ocCity')} value={city} onChange={(e) => setCity(e.target.value)} aria-label={t('ocCity')} />
        <input className="oc-input" placeholder={t('ocState')} value={state} onChange={(e) => setState(e.target.value)} aria-label={t('ocState')} />
        <select className="oc-input" value={type} onChange={(e) => setType(e.target.value)} aria-label={t('ocThType')}>
          <option value="">{t('ocAllTypes')}</option>
          <option value="college">{t('ocCampusCollege')}</option>
          <option value="coaching">{t('ocCampusCoaching')}</option>
          <option value="school">{t('ocCampusSchool')}</option>
        </select>
        <button type="submit" className="oc-btn oc-btn-primary">{t('ocFilter')}</button>
      </form>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <>
          <div className="oc-table-wrap">
            <table className="oc-table">
              <thead>
                <tr>
                  <th>{t('ocThInstitution')}</th><th>{t('ocThPlan')}</th><th>{t('ocThStatus')}</th><th>{t('ocThType')}</th>
                  <th>{t('ocThLocation')}</th><th>{t('ocThStudents')}</th><th>{t('ocThFaculty')}</th><th>{t('ocThSince')}</th><th></th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((i) => (
                  <tr key={i.id}>
                    <td><strong>{i.name}</strong><br /><span className="oc-muted">{i.slug}</span></td>
                    <td>{i.planKey}</td>
                    <td><span className={`oc-chip oc-chip-${i.status === 'ACTIVE' ? 'ok' : i.status === 'PILOT' ? 'warn' : 'bad'}`}>{STATUS_KEYS[i.status] ? t(STATUS_KEYS[i.status]) : i.status}</span></td>
                    <td>{i.institutionType ?? '—'}</td>
                    <td>{[i.city, i.state].filter(Boolean).join(', ') || '—'}</td>
                    <td>{i.studentCount}</td>
                    <td>{i.facultyCount}</td>
                    <td>{fmtDate(i.createdAt)}</td>
                    <td><Link href={`/owner/institutions/${i.id}`} className="oc-link">{t('ocDetail')}</Link></td>
                  </tr>
                ))}
                {data.items.length === 0 && (
                  <tr><td colSpan={9} className="oc-muted">{t('ocNoInstMatch')}</td></tr>
                )}
              </tbody>
            </table>
          </div>
          <Pager page={data.page} size={data.size} total={data.total} onPage={setPage} />
        </>
      )}
    </div>
  );
}
