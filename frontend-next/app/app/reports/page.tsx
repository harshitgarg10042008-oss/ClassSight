'use client';

import React, { useEffect, useMemo, useState } from 'react';
import Link from 'next/link';
import { PageLayout } from '@/components/PageLayout';
import { RouteState } from '@/components/RouteState';
import { api, type AnalyticsAssignment, type Assignment } from '@/lib/api';
import { ReportsIcon, DownloadIcon } from '@/components/ui/Icons';
import { NumberOdometer } from '@/components/ui/MotionPrimitives';

const API = process.env.NEXT_PUBLIC_API_BASE_URL || (process.env.NODE_ENV === 'development' ? 'http://localhost:8080' : '');
const THRESHOLD = 0.75;

type DefaulterRow = {
  key: string;
  studentId: number;
  name: string;
  rollNumber: string;
  assignmentLabel: string;
  attended: number;
  total: number;
  pct: number;
  needed: number;
  assignmentId?: number;
};

function classesNeeded(present: number, total: number): number {
  // Classes the student must attend from now on to finish at >= 75%,
  // assuming every remaining scheduled class is attended.
  const needed = Math.ceil(THRESHOLD * total - present > 0 ? (THRESHOLD * total - present) / (1 - THRESHOLD) : 0);
  return Math.max(0, needed);
}

export default function ReportsPage() {
  const [rows, setRows] = useState<AnalyticsAssignment[]>([]);
  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [exportMsg, setExportMsg] = useState('');

  useEffect(() => {
    let cancelled = false;
    Promise.all([
      api.getAnalyticsAssignments().catch((reason: unknown) => {
        throw reason instanceof Error ? reason : new Error('Unable to load analytics.');
      }),
      api.getTeacherAssignments().catch(() => [] as Assignment[]),
    ])
      .then(([analytics, asgns]) => {
        if (cancelled) return;
        setRows(Array.isArray(analytics) ? analytics : []);
        setAssignments(Array.isArray(asgns) ? asgns : []);
      })
      .catch((reason: unknown) => {
        if (!cancelled) setError(reason instanceof Error ? reason.message : 'Unable to load reports.');
      })
      .finally(() => { if (!cancelled) setLoading(false); });
    return () => { cancelled = true; };
  }, []);

  const assignmentIdFor = (subjectId: number, classSectionId: number) =>
    assignments.find((a) => a.subject?.id === subjectId && a.classSection?.id === classSectionId)?.id;

  const defaulters = useMemo<DefaulterRow[]>(() => {
    const out: DefaulterRow[] = [];
    for (const row of rows) {
      for (const s of row.students) {
        if (s.attendancePercentage < THRESHOLD * 100) {
          out.push({
            key: `${row.subjectId}-${row.classSectionId}-${s.studentId}`,
            studentId: s.studentId,
            name: s.studentName,
            rollNumber: s.rollNumber,
            assignmentLabel: `Subject ${row.subjectId} · Section ${row.classSectionId}`,
            attended: s.presentCount,
            total: s.sessionCount,
            pct: s.attendancePercentage,
            needed: classesNeeded(s.presentCount, s.sessionCount),
            assignmentId: assignmentIdFor(row.subjectId, row.classSectionId),
          });
        }
      }
    }
    return out.sort((a, b) => a.pct - b.pct);
  }, [rows, assignments]);

  const totals = useMemo(() => ({
    conducted: rows.reduce((sum, row) => sum + row.conductedSessionCount, 0),
    finalized: rows.reduce((sum, row) => sum + row.finalizedSessionCount, 0),
    students: new Set(rows.flatMap((row) => row.students.map((s) => s.studentId))).size,
  }), [rows]);

  function exportCsv() {
    const header = 'Roll Number,Student Name,Assignment,Attended,Total,Attendance %,Classes Needed\n';
    const body = defaulters.map((d) =>
      [d.rollNumber, `"${d.name.replace(/"/g, '""')}"`, `"${d.assignmentLabel}"`, d.attended, d.total, d.pct.toFixed(1), d.needed].join(',')
    ).join('\n');
    const blob = new Blob([header + body], { type: 'text/csv' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'defaulter-register.csv';
    a.click();
    URL.revokeObjectURL(url);
    setExportMsg('CSV defaulter register downloaded.');
    setTimeout(() => setExportMsg(''), 4000);
  }

  function exportPdf(assignmentId?: number) {
    if (!assignmentId) return;
    const a = document.createElement('a');
    a.href = `${API}/api/analytics/assignment/${assignmentId}/pdf`;
    a.download = `attendance-${assignmentId}.pdf`;
    a.click();
    setExportMsg('PDF register download started.');
    setTimeout(() => setExportMsg(''), 4000);
  }

  return (
    <PageLayout
      title="Attendance Reports"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Reports' }]}
      actions={
        <div style={{ display: 'flex', gap: 10 }}>
          <button type="button" className="button-secondary cs-button" onClick={exportCsv} disabled={defaulters.length === 0}>
            <DownloadIcon size={16} />
            <span>Export CSV</span>
          </button>
        </div>
      }
    >
      {exportMsg && (
        <div className="alert alert-info" style={{ marginBottom: 20 }}>
          {exportMsg}
        </div>
      )}

      <RouteState loading={loading} error={error} empty={!loading && rows.length === 0} emptyMessage="No finalized sessions yet. Reports appear after attendance sessions are finalized.">
        <div className="stats-grid" style={{ marginBottom: 24 }}>
          <div className="stat-card red">
            <div className="stat-value"><NumberOdometer value={defaulters.length} /></div>
            <div className="stat-label">Students Below 75% Threshold</div>
          </div>
          <div className="stat-card blue">
            <div className="stat-value"><NumberOdometer value={totals.conducted} /></div>
            <div className="stat-label">Sessions Conducted</div>
          </div>
          <div className="stat-card green">
            <div className="stat-value"><NumberOdometer value={totals.finalized} /></div>
            <div className="stat-label">Sessions Finalised</div>
          </div>
          <div className="stat-card purple">
            <div className="stat-value"><NumberOdometer value={totals.students} /></div>
            <div className="stat-label">Tracked Students</div>
          </div>
        </div>

        <div className="section-card">
          <div className="section-head">
            <div>
              <span className="eyebrow">Institutional Compliance</span>
              <h2>Official Shortfall &amp; Defaulter Register</h2>
              <p className="hint">
                Students falling below the mandatory 75% attendance threshold are listed for deanery submission and mentor counseling.
              </p>
            </div>
          </div>

          {defaulters.length === 0 ? (
            <p role="status" style={{ marginTop: 16 }}>No students are currently below the 75% threshold.</p>
          ) : (
            <div className="table-wrap" style={{ marginTop: 16 }}>
              <table>
                <thead>
                  <tr>
                    <th>Roll Number</th>
                    <th>Student Name</th>
                    <th>Assignment</th>
                    <th>Attended / Total</th>
                    <th>Attendance %</th>
                    <th>Classes to Reach 75%</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  {defaulters.map((d) => (
                    <tr key={d.key}>
                      <td>
                        <span style={{ fontWeight: 700, fontFamily: 'monospace' }}>{d.rollNumber}</span>
                      </td>
                      <td style={{ fontWeight: 600 }}>{d.name}</td>
                      <td style={{ fontSize: 12 }}>{d.assignmentLabel}</td>
                      <td>
                        <span className="tabular-nums">{d.attended} / {d.total}</span>
                      </td>
                      <td>
                        <span className={`badge ${d.pct < 65 ? 'badge-red' : 'badge-amber'}`}>
                          {d.pct.toFixed(1)}%
                        </span>
                      </td>
                      <td>
                        <strong style={{ color: '#dc2626' }}>+{d.needed} classes</strong>
                      </td>
                      <td>
                        <div style={{ display: 'flex', gap: 6 }}>
                          {d.assignmentId && (
                            <button type="button" className="btn-sm btn-secondary" onClick={() => exportPdf(d.assignmentId)}>
                              PDF
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      </RouteState>
    </PageLayout>
  );
}
