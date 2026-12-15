'use client';

import React, { useMemo, useState } from 'react';
import Link from 'next/link';
import { useOwnerData, OwnerError, OwnerLoading, OwnerEmptyState, LastUpdatedBar } from '@/components/owner/ownerUi';
import { useI18n } from '@/lib/i18n';

type Row = { tenantId: number; institutionName: string; faculty: number; students: number };

export default function OwnerFacultyStudentsPage() {
  const { t } = useI18n();
  const { data, loading, error, reload, lastUpdated } = useOwnerData<Row[]>('/faculty-students');
  const [q, setQ] = useState('');
  const [sortKey, setSortKey] = useState<'institutionName' | 'faculty' | 'students'>('students');
  const [sortDesc, setSortDesc] = useState(true);

  const rows = useMemo(() => {
    const filtered = (data ?? []).filter((r) => !q.trim() || r.institutionName.toLowerCase().includes(q.toLowerCase()));
    return [...filtered].sort((a, b) => {
      const mul = sortDesc ? -1 : 1;
      if (sortKey === 'institutionName') return a.institutionName.localeCompare(b.institutionName) * mul;
      return (a[sortKey] - b[sortKey]) * mul;
    });
  }, [data, q, sortKey, sortDesc]);

  function toggle(key: 'institutionName' | 'faculty' | 'students') {
    if (sortKey === key) setSortDesc((v) => !v);
    else { setSortKey(key); setSortDesc(key !== 'institutionName'); }
  }

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <h1>{t('ocNavFacultyStudents')}</h1>
          <p className="oc-sub">{t('ocFsSub')}</p>
        </div>
        <LastUpdatedBar lastUpdated={lastUpdated} loading={loading} onRefresh={reload} />
      </header>

      {data && data.length > 0 && (
        <div className="oc-filters">
          <input className="oc-input" placeholder={t('ocSearchPh')} value={q} onChange={(e) => setQ(e.target.value)} aria-label={t('ocSearchAria')} />
        </div>
      )}

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        data.length === 0 ? (
          <OwnerEmptyState kind="institutions" />
        ) : (
          <div className="oc-table-wrap">
            <table className="oc-table oc-table-sticky">
              <thead>
                <tr>
                  <th><button type="button" className="oc-th-sort" onClick={() => toggle('institutionName')}>{t('ocThInstitution')}</button></th>
                  <th><button type="button" className="oc-th-sort" onClick={() => toggle('faculty')}>{t('ocThFaculty')}</button></th>
                  <th><button type="button" className="oc-th-sort" onClick={() => toggle('students')}>{t('ocThStudents')}</button></th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {rows.map((r) => (
                  <tr key={r.tenantId}>
                    <td><strong>{r.institutionName}</strong></td>
                    <td>{r.faculty}</td>
                    <td>{r.students}</td>
                    <td className="oc-row-actions"><Link href={`/owner/institutions/${r.tenantId}`} className="oc-link">{t('ocDetail')}</Link></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )
      )}
    </div>
  );
}
