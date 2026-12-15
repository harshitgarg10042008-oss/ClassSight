'use client';

import React, { Suspense, useMemo, useState } from 'react';
import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { useOwnerData, OwnerError, OwnerLoading, OwnerEmptyState, LastUpdatedBar, Pager, fmtDate, type Page } from '@/components/owner/ownerUi';
import { useI18n, translations } from '@/lib/i18n';

type Institution = {
  id: number; name: string; slug: string; tenantStatus: string; institutionType: string | null;
  city: string | null; state: string | null; createdAt: string; planKey: string;
  subscriptionStatus: string | null; periodEnd: string | null; status: string;
  studentCount: number; facultyCount: number;
};

type SortKey = 'name' | 'planKey' | 'status' | 'studentCount' | 'facultyCount' | 'createdAt';

const STATUS_KEYS: Record<string, keyof typeof translations.en> = {
  PILOT: 'ocStatusPilot', ACTIVE: 'ocStatusActive', EXPIRED: 'ocStatusExpired',
};

function InstitutionsContent() {
  const { t } = useI18n();
  const searchParams = useSearchParams();
  const initialStatus = searchParams.get('status') || '';
  const initialPlan = searchParams.get('plan') || '';

  const [plan, setPlan] = useState(initialPlan);
  const [status, setStatus] = useState(initialStatus);
  const [city, setCity] = useState('');
  const [state, setState] = useState('');
  const [type, setType] = useState('');
  const [q, setQ] = useState('');
  const [applied, setApplied] = useState({ plan: initialPlan, status: initialStatus, city: '', state: '', type: '', q: '' });
  const [page, setPage] = useState(0);
  const [sortBy, setSortBy] = useState<SortKey>('createdAt');
  const [sortDir, setSortDir] = useState<'asc' | 'desc'>('desc');
  const size = 20;

  const params = new URLSearchParams({ page: String(page), size: String(size) });
  for (const [k, v] of Object.entries(applied)) if (v) params.set(k, v);
  const { data, loading, error, reload, lastUpdated } = useOwnerData<Page<Institution>>(`/institutions?${params}`);

  function apply(e: React.FormEvent) {
    e.preventDefault();
    setApplied({ plan, status, city, state, type, q });
    setPage(0);
  }

  function toggleSort(key: SortKey) {
    if (sortBy === key) {
      setSortDir((d) => (d === 'asc' ? 'desc' : 'asc'));
    } else {
      setSortBy(key);
      setSortDir(key === 'studentCount' || key === 'facultyCount' || key === 'createdAt' ? 'desc' : 'asc');
    }
  }

  const sortedItems = useMemo(() => {
    const list = [...(data?.items ?? [])];
    list.sort((a, b) => {
      const mul = sortDir === 'asc' ? 1 : -1;
      if (sortBy === 'studentCount' || sortBy === 'facultyCount') {
        return (a[sortBy] - b[sortBy]) * mul;
      }
      return String(a[sortBy] ?? '').localeCompare(String(b[sortBy] ?? '')) * mul;
    });
    return list;
  }, [data?.items, sortBy, sortDir]);

  const sortArrow = (key: SortKey) => (sortBy === key ? (sortDir === 'asc' ? ' ↑' : ' ↓') : '');
  const ariaSort = (key: SortKey): 'ascending' | 'descending' | 'none' =>
    sortBy === key ? (sortDir === 'asc' ? 'ascending' : 'descending') : 'none';

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <h1>{t('ocNavInstitutions')}</h1>
          <p className="oc-sub">{t('ocInstSub')}</p>
        </div>
        <LastUpdatedBar lastUpdated={lastUpdated} loading={loading} onRefresh={reload} />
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
        data.items.length === 0 ? (
          <OwnerEmptyState kind="institutions" />
        ) : (
          <>
            <div className="oc-table-wrap">
              <table className="oc-table oc-table-sticky">
                <thead>
                  <tr>
                    <th aria-sort={ariaSort('name')}><button type="button" className="oc-th-sort" onClick={() => toggleSort('name')}>{t('ocThInstitution')}{sortArrow('name')}</button></th>
                    <th aria-sort={ariaSort('planKey')}><button type="button" className="oc-th-sort" onClick={() => toggleSort('planKey')}>{t('ocThPlan')}{sortArrow('planKey')}</button></th>
                    <th aria-sort={ariaSort('status')}><button type="button" className="oc-th-sort" onClick={() => toggleSort('status')}>{t('ocThStatus')}{sortArrow('status')}</button></th>
                    <th>{t('ocThType')}</th>
                    <th>{t('ocThLocation')}</th>
                    <th aria-sort={ariaSort('studentCount')}><button type="button" className="oc-th-sort" onClick={() => toggleSort('studentCount')}>{t('ocThStudents')}{sortArrow('studentCount')}</button></th>
                    <th aria-sort={ariaSort('facultyCount')}><button type="button" className="oc-th-sort" onClick={() => toggleSort('facultyCount')}>{t('ocThFaculty')}{sortArrow('facultyCount')}</button></th>
                    <th aria-sort={ariaSort('createdAt')}><button type="button" className="oc-th-sort" onClick={() => toggleSort('createdAt')}>{t('ocThSince')}{sortArrow('createdAt')}</button></th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {sortedItems.map((i) => (
                    <tr key={i.id}>
                      <td><strong>{i.name}</strong><br /><span className="oc-muted">{i.slug}</span></td>
                      <td>{i.planKey}</td>
                      <td><span className={`oc-chip oc-chip-${i.status === 'ACTIVE' ? 'ok' : i.status === 'PILOT' ? 'warn' : 'bad'}`}>{STATUS_KEYS[i.status] ? t(STATUS_KEYS[i.status]) : i.status}</span></td>
                      <td>{i.institutionType ?? '—'}</td>
                      <td>{[i.city, i.state].filter(Boolean).join(', ') || '—'}</td>
                      <td>{i.studentCount}</td>
                      <td>{i.facultyCount}</td>
                      <td>{fmtDate(i.createdAt)}</td>
                      <td className="oc-row-actions"><Link href={`/owner/institutions/${i.id}`} className="oc-link">{t('ocDetail')}</Link></td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pager page={data.page} size={data.size} total={data.total} onPage={setPage} />
          </>
        )
      )}
    </div>
  );
}

export default function OwnerInstitutionsPage() {
  return (
    <Suspense fallback={<OwnerLoading />}>
      <InstitutionsContent />
    </Suspense>
  );
}
