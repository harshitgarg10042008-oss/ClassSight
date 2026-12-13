'use client';

import React, { useEffect, useMemo, useState } from 'react';
import Link from 'next/link';
import { useParams } from 'next/navigation';
import { PageLayout } from '@/components/PageLayout';
import { api, type AnalyticsAssignment, type AuditLog, type StudentRosterItem } from '@/lib/api';

export default function StudentDetailPage() {
  const params = useParams();
  const rawId = Array.isArray(params?.id) ? params.id[0] : params?.id;
  const studentId = rawId ? Number(rawId) : NaN;

  const [student, setStudent] = useState<StudentRosterItem | null>(null);
  const [assignments, setAssignments] = useState<AnalyticsAssignment[]>([]);
  const [audit, setAudit] = useState<AuditLog[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!Number.isFinite(studentId)) {
      setError('Invalid student.');
      setLoading(false);
      return;
    }
    Promise.all([
      api.getStudentRoster().catch(() => [] as StudentRosterItem[]),
      api.getAnalyticsAssignments().catch(() => [] as AnalyticsAssignment[]),
      api.getAuditLogs(studentId).catch(() => [] as AuditLog[]),
    ])
      .then(([roster, an, logs]) => {
        setStudent((Array.isArray(roster) ? roster : []).find((s) => s.id === studentId) ?? null);
        setAssignments((Array.isArray(an) ? an : []).filter((a) =>
          (a.students || []).some((s) => s.studentId === studentId)
        ));
        setAudit(Array.isArray(logs) ? logs : []);
      })
      .catch((reason) => setError(reason instanceof Error ? reason.message : 'Could not load student.'))
      .finally(() => setLoading(false));
  }, [studentId]);

  const perSubject = useMemo(() => {
    const rows: { subjectId: number; classSectionId: number; attended: number; total: number; pct: number }[] = [];
    for (const a of assignments) {
      const s = (a.students || []).find((x) => x.studentId === studentId);
      if (s) {
        rows.push({
          subjectId: a.subjectId,
          classSectionId: a.classSectionId,
          attended: s.presentCount || 0,
          total: s.sessionCount || 0,
          pct: s.attendancePercentage ?? (s.sessionCount ? (100 * (s.presentCount || 0)) / s.sessionCount : 0),
        });
      }
    }
    return rows;
  }, [assignments, studentId]);

  const overall = useMemo(() => {
    const attended = perSubject.reduce((n, r) => n + r.attended, 0);
    const total = perSubject.reduce((n, r) => n + r.total, 0);
    return { attended, total, pct: total ? (100 * attended) / total : null };
  }, [perSubject]);

  const sectionName = student?.classSectionNames?.[0] || student?.classSectionName || null;
  const firstSectionId = student?.classSectionIds?.[0] ?? student?.classSectionId ?? null;

  return (
    <PageLayout
      title={student ? `${student.name} (${student.rollNumber})` : `Student #${studentId}`}
      crumbs={[
        { label: 'Workspace', href: '/app' },
        { label: 'Students', href: '/app/students' },
        { label: student?.rollNumber || `#${studentId}` },
      ]}
      actions={
        firstSectionId != null ? (
          <Link href={`/app/classes/${firstSectionId}`} className="button-secondary cs-button">
            <span>Back to {sectionName || 'Class'} Roster</span>
          </Link>
        ) : undefined
      }
    >
      {error && <div role="alert" className="cs-banner cs-banner-error" style={{ marginBottom: 16 }}>{error}</div>}
      {loading && <p role="status">Loading student…</p>}

      {!loading && !error && !student && (
        <div className="section-card"><p className="hint" style={{ margin: 0 }}>Student not found in your roster.</p></div>
      )}

      {!loading && student && (
        <>
          <div className="stats-grid" style={{ marginBottom: 24 }}>
            <div className="stat-card blue">
              <div className="stat-value">{student.rollNumber}</div>
              <div className="stat-label">{sectionName || '—'}</div>
            </div>
            <div className={`stat-card ${overall.pct != null && overall.pct >= 75 ? 'green' : 'red'}`}>
              <div className="stat-value">{overall.pct != null ? `${overall.pct.toFixed(1)}%` : '—'}</div>
              <div className="stat-label">Attendance ({overall.attended}/{overall.total} sessions)</div>
            </div>
            <div className="stat-card purple">
              <div className="stat-value">{student.faceRegistered ? 'Enrolled' : 'Pending'}</div>
              <div className="stat-label">Face Biometrics</div>
            </div>
            <div className={`stat-card ${student.consentGiven ? 'green' : 'red'}`}>
              <div className="stat-value">{student.consentGiven ? 'Given' : 'Missing'}</div>
              <div className="stat-label">Biometric Consent</div>
            </div>
          </div>

          {overall.pct != null && overall.pct < 75 && (
            <div className="alert alert-danger" style={{ marginBottom: 24 }}>
              <strong>Attendance shortfall:</strong> {student.name} is at {overall.pct.toFixed(1)}%, below the 75% threshold, across {perSubject.length} subject{perSubject.length === 1 ? '' : 's'}.
            </div>
          )}

          <div className="section-card" style={{ marginBottom: 24 }}>
            <div className="section-head">
              <div>
                <span className="eyebrow">Profile</span>
                <h2>Enrollment &amp; Consent</h2>
              </div>
              {!student.active && <span className="badge badge-gray">Inactive</span>}
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(240px, 1fr))', gap: 16, marginTop: 16 }}>
              <div style={{ padding: 16, border: '1px solid var(--line)', borderRadius: 10, background: 'var(--surface-raised)', fontSize: 13, color: 'var(--text-muted)', lineHeight: 1.7 }}>
                <div><strong>Status:</strong> {student.active ? 'Active' : 'Inactive'}</div>
                <div><strong>Sections:</strong> {(student.classSectionNames?.length ? student.classSectionNames : [sectionName].filter(Boolean)).join(', ') || '—'}</div>
                <div><strong>Enrolled:</strong> {student.createdAt ? new Date(student.createdAt).toLocaleDateString() : '—'}</div>
                <div><strong>Face samples:</strong> {student.embeddingCount ?? '—'}</div>
              </div>
              <div style={{ padding: 16, border: '1px solid var(--line)', borderRadius: 10, background: 'var(--surface-raised)', fontSize: 13, color: 'var(--text-muted)', lineHeight: 1.7 }}>
                <div><strong>Consent:</strong> {student.consentGiven ? 'Recorded' : 'Not recorded'}</div>
                <div style={{ marginTop: 6, color: 'var(--tier-review-text)', fontWeight: 600 }}>
                  Face embeddings are encrypted at rest. Students can withdraw consent from the student portal.
                </div>
              </div>
            </div>
          </div>

          <div className="section-card" style={{ marginBottom: 24 }}>
            <div className="section-head">
              <div>
                <span className="eyebrow">Attendance</span>
                <h2>Per-Subject Summary</h2>
              </div>
              <Link href="/app/disputes" className="btn-sm btn-secondary" style={{ textDecoration: 'none' }}>Disputes</Link>
            </div>
            <div className="table-wrap" style={{ marginTop: 16 }}>
              {perSubject.length === 0 ? (
                <p className="hint">No finalized attendance sessions recorded for this student yet.</p>
              ) : (
                <table>
                  <thead><tr><th>Class Section</th><th>Subject</th><th>Present</th><th>Sessions</th><th>Attendance</th></tr></thead>
                  <tbody>
                    {perSubject.map((r) => {
                      const a = assignments.find((x) => x.subjectId === r.subjectId && x.classSectionId === r.classSectionId);
                      const subjName = a ? `Subject #${a.subjectId}` : `Subject #${r.subjectId}`;
                      return (
                        <tr key={`${r.subjectId}-${r.classSectionId}`}>
                          <td>{r.classSectionId}</td>
                          <td>{subjName}</td>
                          <td className="tabular-nums">{r.attended}</td>
                          <td className="tabular-nums">{r.total}</td>
                          <td><span className={`badge ${r.pct >= 75 ? 'badge-green' : 'badge-red'}`}>{r.pct.toFixed(1)}%</span></td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              )}
            </div>
          </div>

          <div className="section-card">
            <div className="section-head">
              <div>
                <span className="eyebrow">Audit Trail</span>
                <h2>Record Changes ({audit.length})</h2>
              </div>
            </div>
            <div className="table-wrap" style={{ marginTop: 16 }}>
              {audit.length === 0 ? (
                <p className="hint">No audit entries for this student.</p>
              ) : (
                <table>
                  <thead><tr><th>When</th><th>Field</th><th>Change</th><th>By</th></tr></thead>
                  <tbody>
                    {audit.map((l) => (
                      <tr key={l.id}>
                        <td style={{ fontSize: 12 }}>{l.changedAt ? new Date(l.changedAt).toLocaleString() : '—'}</td>
                        <td>{l.fieldChanged}</td>
                        <td style={{ fontSize: 12 }}>{[l.oldValue, l.newValue].filter(Boolean).join(' → ') || '—'}</td>
                        <td style={{ fontSize: 12, color: 'var(--text-muted)' }}>{l.changedByUsername || '—'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </div>
          </div>
        </>
      )}
    </PageLayout>
  );
}
