'use client';

import React, { Suspense, useEffect, useMemo, useState } from 'react';
import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { useOwnerData, OwnerError, OwnerLoading, OwnerEmptyState, LastUpdatedBar, OwnerTableTools, Pager, fmtDate, type Page } from '@/components/owner/ownerUi';
import { ExpandableSearch } from '@/components/ui/MotionPrimitives';
import { OwnerDeleteModal, type DeleteTarget } from '@/components/owner/OwnerDeleteModal';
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
  const initialQ = searchParams.get('q') || '';

  const [plan, setPlan] = useState(initialPlan);
  const [status, setStatus] = useState(initialStatus);
  const [city, setCity] = useState('');
  const [state, setState] = useState('');
  const [type, setType] = useState('');
  const [q, setQ] = useState(initialQ);
  const [applied, setApplied] = useState({ plan: initialPlan, status: initialStatus, city: '', state: '', type: '', q: initialQ });
  const [page, setPage] = useState(0);
  const [sortBy, setSortBy] = useState<SortKey>('createdAt');
  const [sortDir, setSortDir] = useState<'asc' | 'desc'>('desc');
  const [selectedIds, setSelectedIds] = useState<number[]>([]);
  const [deleteTarget, setDeleteTarget] = useState<DeleteTarget | null>(null);
  const [hiddenCols, setHiddenCols] = useState<string[]>([]);
  const size = 20;

  useEffect(() => {
    try {
      const saved = JSON.parse(localStorage.getItem('oc:inst:cols') || '[]');
      if (Array.isArray(saved)) setHiddenCols(saved);
    } catch {}
  }, []);

  function toggleCol(key: string) {
    setHiddenCols((prev) => {
      const next = prev.includes(key) ? prev.filter((k) => k !== key) : [...prev, key];
      try { localStorage.setItem('oc:inst:cols', JSON.stringify(next)); } catch {}
      return next;
    });
  }
  const showCol = (key: string) => !hiddenCols.includes(key);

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

  const visibleIds = sortedItems.map((i) => i.id);
  const allChecked = visibleIds.length > 0 && visibleIds.every((id) => selectedIds.includes(id));

  function toggleAll() {
    if (allChecked) setSelectedIds([]);
    else setSelectedIds(visibleIds);
  }

  function toggleOne(id: number) {
    setSelectedIds((prev) => prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]);
  }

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
        <ExpandableSearch value={q} onChange={setQ} placeholder={t('ocSearchPh')} ariaLabel={t('ocSearchAria')} />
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

      {selectedIds.length > 0 && (
        <div className="oc-bulk-bar">
          <strong>{t('ocSelectedCount', { count: selectedIds.length })}</strong>
          <div className="oc-row-actions">
            <button type="button" className="oc-btn oc-btn-sm" onClick={() => setSelectedIds([])}>
              {t('ocClearSelection')}
            </button>
            <button
              type="button"
              className="oc-btn oc-btn-sm oc-btn-danger"
              onClick={() => setDeleteTarget({ entityType: 'INSTITUTION', entityIds: selectedIds })}
            >
              {t('ocDeleteSelected', { count: selectedIds.length })}
            </button>
          </div>
        </div>
      )}

      <OwnerTableTools
        storageKey="oc:inst"
        columns={[
          { key: 'type', label: t('ocThType') },
          { key: 'location', label: t('ocThLocation') },
          { key: 'students', label: t('ocThStudents') },
          { key: 'faculty', label: t('ocThFaculty') },
          { key: 'since', label: t('ocThSince') },
        ]}
        hiddenCols={hiddenCols}
        onToggleCol={toggleCol}
        currentFilters={{ plan, status, city, state, type, q }}
        onApplyFilters={(f) => {
          setPlan(f.plan); setStatus(f.status); setCity(f.city); setState(f.state); setType(f.type); setQ(f.q);
          setApplied(f);
          setPage(0);
        }}
      />

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        data.items.length === 0 ? (
          <OwnerEmptyState kind="institutions" />
        ) : (
          <>
            <div className="oc-table-wrap">
              <table className="oc-table oc-table-sticky">
                <thead>
                  <tr>
                    <th style={{ width: 36 }}><input type="checkbox" checked={allChecked} onChange={toggleAll} aria-label={t('ocNavInstitutions')} /></th>
                    <th aria-sort={ariaSort('name')}><button type="button" className="oc-th-sort" onClick={() => toggleSort('name')}>{t('ocThInstitution')}{sortArrow('name')}</button></th>
                    <th aria-sort={ariaSort('planKey')}><button type="button" className="oc-th-sort" onClick={() => toggleSort('planKey')}>{t('ocThPlan')}{sortArrow('planKey')}</button></th>
                    <th aria-sort={ariaSort('status')}><button type="button" className="oc-th-sort" onClick={() => toggleSort('status')}>{t('ocThStatus')}{sortArrow('status')}</button></th>
                    {showCol('type') && <th>{t('ocThType')}</th>}
                    {showCol('location') && <th>{t('ocThLocation')}</th>}
                    {showCol('students') && <th aria-sort={ariaSort('studentCount')}><button type="button" className="oc-th-sort" onClick={() => toggleSort('studentCount')}>{t('ocThStudents')}{sortArrow('studentCount')}</button></th>}
                    {showCol('faculty') && <th aria-sort={ariaSort('facultyCount')}><button type="button" className="oc-th-sort" onClick={() => toggleSort('facultyCount')}>{t('ocThFaculty')}{sortArrow('facultyCount')}</button></th>}
                    {showCol('since') && <th aria-sort={ariaSort('createdAt')}><button type="button" className="oc-th-sort" onClick={() => toggleSort('createdAt')}>{t('ocThSince')}{sortArrow('createdAt')}</button></th>}
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {sortedItems.map((i) => (
                    <tr key={i.id}>
                      <td><input type="checkbox" checked={selectedIds.includes(i.id)} onChange={() => toggleOne(i.id)} aria-label={i.name} /></td>
                      <td><strong>{i.name}</strong><br /><span className="oc-muted">{i.slug}</span></td>
                      <td>{i.planKey}</td>
                      <td><span className={`oc-chip oc-chip-${i.status === 'ACTIVE' ? 'ok' : i.status === 'PILOT' ? 'warn' : 'bad'}`}>{STATUS_KEYS[i.status] ? t(STATUS_KEYS[i.status]) : i.status}</span></td>
                      {showCol('type') && <td>{i.institutionType ?? '—'}</td>}
                      {showCol('location') && <td>{[i.city, i.state].filter(Boolean).join(', ') || '—'}</td>}
                      {showCol('students') && <td>{i.studentCount}</td>}
                      {showCol('faculty') && <td>{i.facultyCount}</td>}
                      {showCol('since') && <td>{fmtDate(i.createdAt)}</td>}
                      <td className="oc-row-actions">
                        <Link href={`/owner/institutions/${i.id}`} className="oc-link">{t('ocDetail')}</Link>
                        <button
                          type="button"
                          className="oc-btn oc-btn-sm oc-btn-danger-outline"
                          onClick={() => setDeleteTarget({ entityType: 'INSTITUTION', entityId: i.id })}
                        >
                          {t('ocDelete')}
                        </button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pager page={data.page} size={data.size} total={data.total} onPage={setPage} />
          </>
        )
      )}

      <OwnerDeleteModal
        target={deleteTarget}
        onClose={() => setDeleteTarget(null)}
        onDeleted={() => { setSelectedIds([]); reload(); }}
      />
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
