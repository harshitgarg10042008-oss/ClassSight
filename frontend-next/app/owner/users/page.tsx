'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { api } from '@/lib/api';
import { useI18n } from '@/lib/i18n';
import { LastUpdatedBar, OwnerError, OwnerLoading, Pager, fmtDate } from '@/components/owner/ownerUi';
import { ExpandableSearch } from '@/components/ui/MotionPrimitives';
import { OwnerDeleteModal, type DeleteTarget } from '@/components/owner/OwnerDeleteModal';

type OwnerUserRow = {
  id: number;
  fullName: string;
  username: string;
  role: string;
  tenantId: number | null;
  institutionName: string | null;
  enabled: boolean;
  createdAt: string | null;
  deletable: boolean;
};

type OwnerStudentRow = {
  id: number;
  name: string;
  tenantId: number;
  institutionName: string;
  active: boolean;
  createdAt: string | null;
};

export default function OwnerUsersPage() {
  const { t } = useI18n();
  const [tab, setTab] = useState<'users' | 'students'>('users');
  const [q, setQ] = useState('');
  const [appliedQ, setAppliedQ] = useState('');
  const [page, setPage] = useState(0);
  const [data, setData] = useState<{ items: any[]; total: number; page: number; size: number } | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [lastUpdated, setLastUpdated] = useState<Date | null>(null);
  const [selectedIds, setSelectedIds] = useState<number[]>([]);
  const [deleteTarget, setDeleteTarget] = useState<DeleteTarget | null>(null);
  const size = 20;

  const load = useCallback(() => {
    setLoading(true);
    setError('');
    const req = tab === 'users'
      ? api.ownerUsers({ q: appliedQ || undefined, page, size })
      : api.ownerStudents({ q: appliedQ || undefined, page, size });
    req
      .then((d) => {
        setData(d);
        setLastUpdated(new Date());
      })
      .catch((e) => setError(e instanceof Error ? e.message : 'Failed to load'))
      .finally(() => setLoading(false));
  }, [tab, appliedQ, page]);

  useEffect(() => {
    setSelectedIds([]);
    load();
  }, [load]);

  function onSearch(e: React.FormEvent) {
    e.preventDefault();
    setAppliedQ(q);
    setPage(0);
  }

  const userRows: OwnerUserRow[] = tab === 'users' ? (data?.items ?? []) : [];
  const deletableIds = userRows.filter((u) => u.deletable).map((u) => u.id);
  const allChecked = deletableIds.length > 0 && deletableIds.every((id) => selectedIds.includes(id));

  function toggleAll() {
    if (allChecked) setSelectedIds([]);
    else setSelectedIds(deletableIds);
  }

  function toggleOne(id: number) {
    setSelectedIds((prev) => prev.includes(id) ? prev.filter((x) => x !== id) : [...prev, id]);
  }

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <h1>{t('ocNavUsers')}</h1>
          <p className="oc-sub">{t('ocUsersSub')}</p>
        </div>
        <LastUpdatedBar lastUpdated={lastUpdated} loading={loading} onRefresh={load} />
      </header>

      <div className="oc-tabs" role="tablist">
        <button
          type="button"
          role="tab"
          aria-selected={tab === 'users'}
          className={`oc-tab ${tab === 'users' ? 'is-active' : ''}`}
          onClick={() => { setTab('users'); setPage(0); }}
        >
          {t('ocTabUsers')}
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === 'students'}
          className={`oc-tab ${tab === 'students' ? 'is-active' : ''}`}
          onClick={() => { setTab('students'); setPage(0); }}
        >
          {t('ocTabStudents')}
        </button>
      </div>

      <form className="oc-filters" onSubmit={onSearch}>
        <ExpandableSearch value={q} onChange={setQ} placeholder={t('ocSearchPh')} ariaLabel={t('ocSearchAria')} />
        <button type="submit" className="oc-btn oc-btn-primary">{t('ocFilter')}</button>
      </form>

      {tab === 'users' && selectedIds.length > 0 && (
        <div className="oc-bulk-bar">
          <strong>{t('ocSelectedCount', { count: selectedIds.length })}</strong>
          <div className="oc-row-actions">
            <button type="button" className="oc-btn oc-btn-sm" onClick={() => setSelectedIds([])}>
              {t('ocClearSelection')}
            </button>
            <button
              type="button"
              className="oc-btn oc-btn-sm oc-btn-danger"
              onClick={() => setDeleteTarget({ entityType: 'USER', entityIds: selectedIds })}
            >
              {t('ocDeleteSelected', { count: selectedIds.length })}
            </button>
          </div>
        </div>
      )}

      {error ? <OwnerError error={error} onRetry={load} /> : loading || !data ? <OwnerLoading /> : (
        <>
          <div className="oc-table-wrap">
            {tab === 'users' ? (
              <table className="oc-table oc-table-sticky">
                <thead>
                  <tr>
                    <th style={{ width: 36 }}>
                      <input type="checkbox" checked={allChecked} onChange={toggleAll} aria-label={t('ocTabUsers')} />
                    </th>
                    <th>{t('ocThUser')}</th>
                    <th>{t('ocThRole')}</th>
                    <th>{t('ocThInstitution')}</th>
                    <th>{t('ocThSince')}</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {userRows.map((u) => (
                    <tr key={u.id}>
                      <td>
                        <input
                          type="checkbox"
                          disabled={!u.deletable}
                          checked={selectedIds.includes(u.id)}
                          onChange={() => toggleOne(u.id)}
                          aria-label={u.fullName}
                        />
                      </td>
                      <td><strong>{u.fullName}</strong><br /><span className="oc-muted">{u.username}</span></td>
                      <td><span className="oc-chip">{u.role}</span></td>
                      <td>{u.institutionName ?? '—'}</td>
                      <td>{fmtDate(u.createdAt)}</td>
                      <td className="oc-row-actions">
                        {u.deletable ? (
                          <button
                            type="button"
                            className="oc-btn oc-btn-sm oc-btn-danger-outline"
                            onClick={() => setDeleteTarget({ entityType: 'USER', entityId: u.id })}
                          >
                            {t('ocDelete')}
                          </button>
                        ) : (
                          <span className="oc-muted">{t('ocOwnerProtected')}</span>
                        )}
                      </td>
                    </tr>
                  ))}
                  {userRows.length === 0 && <tr><td colSpan={6} className="oc-muted">{t('ocNoUsersMatch')}</td></tr>}
                </tbody>
              </table>
            ) : (
              <table className="oc-table oc-table-sticky">
                <thead>
                  <tr>
                    <th>{t('ocThStudent')}</th>
                    <th>{t('ocThInstitution')}</th>
                    <th>{t('ocThStatus')}</th>
                    <th>{t('ocThSince')}</th>
                    <th></th>
                  </tr>
                </thead>
                <tbody>
                  {(data.items as OwnerStudentRow[]).map((s) => (
                    <tr key={s.id}>
                      <td><strong>{s.name}</strong></td>
                      <td>{s.institutionName}</td>
                      <td><span className={`oc-chip ${s.active ? 'oc-chip-ok' : 'oc-chip-bad'}`}>{s.active ? t('ocStatusActive') : t('ocStatusExpired')}</span></td>
                      <td>{fmtDate(s.createdAt)}</td>
                      <td className="oc-row-actions">
                        <button
                          type="button"
                          className="oc-btn oc-btn-sm oc-btn-danger-outline"
                          onClick={() => setDeleteTarget({ entityType: 'STUDENT', entityId: s.id })}
                        >
                          {t('ocDelete')}
                        </button>
                      </td>
                    </tr>
                  ))}
                  {data.items.length === 0 && <tr><td colSpan={5} className="oc-muted">{t('ocNoStudentsMatch')}</td></tr>}
                </tbody>
              </table>
            )}
          </div>
          <Pager page={data.page} size={data.size} total={data.total} onPage={setPage} />
        </>
      )}

      <OwnerDeleteModal
        target={deleteTarget}
        onClose={() => setDeleteTarget(null)}
        onDeleted={() => { setSelectedIds([]); load(); }}
      />
    </div>
  );
}
