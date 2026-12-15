'use client';

import React from 'react';
import { useOwnerData, OwnerError, OwnerLoading } from '@/components/owner/ownerUi';
import { useI18n } from '@/lib/i18n';

type Row = { tenantId: number; institutionName: string; faculty: number; students: number };

export default function OwnerFacultyStudentsPage() {
  const { t } = useI18n();
  const { data, loading, error, reload } = useOwnerData<Row[]>('/faculty-students');

 return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <span className="oc-eyebrow">{t('ocPlatformConsole')}</span>
          <h1>{t('ocNavFacultyStudents')}</h1>
          <p className="oc-sub">{t('ocFsSub')}</p>
        </div>
      </header>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <div className="oc-table-wrap">
          <table className="oc-table">
            <thead><tr><th>{t('ocThInstitution')}</th><th>{t('ocThFaculty')}</th><th>{t('ocThStudents')}</th></tr></thead>
            <tbody>
              {data.map((r) => (
                <tr key={r.tenantId}>
                  <td><strong>{r.institutionName}</strong></td>
                  <td>{r.faculty}</td>
                  <td>{r.students}</td>
                </tr>
              ))}
              {data.length === 0 && <tr><td colSpan={3} className="oc-muted">{t('ocNoInstitutions')}</td></tr>}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
