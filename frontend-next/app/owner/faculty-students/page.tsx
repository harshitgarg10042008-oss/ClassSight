'use client';

import React from 'react';
import { useOwnerData, OwnerError, OwnerLoading } from '@/components/owner/ownerUi';

type Row = { tenantId: number; institutionName: string; faculty: number; students: number };

export default function OwnerFacultyStudentsPage() {
  const { data, loading, error, reload } = useOwnerData<Row[]>('/faculty-students');

 return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <span className="oc-eyebrow">Platform Console</span>
          <h1>Faculty &amp; students</h1>
          <p className="oc-sub">Head-counts per institution. No personal data is shown here.</p>
        </div>
      </header>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <div className="oc-table-wrap">
          <table className="oc-table">
            <thead><tr><th>Institution</th><th>Faculty</th><th>Students</th></tr></thead>
            <tbody>
              {data.map((r) => (
                <tr key={r.tenantId}>
                  <td><strong>{r.institutionName}</strong></td>
                  <td>{r.faculty}</td>
                  <td>{r.students}</td>
                </tr>
              ))}
              {data.length === 0 && <tr><td colSpan={3} className="oc-muted">No institutions yet.</td></tr>}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}
