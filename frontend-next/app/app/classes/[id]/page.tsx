'use client';

import React, { useEffect, useMemo, useState } from 'react';
import Link from 'next/link';
import { useParams } from 'next/navigation';
import { PageLayout } from '@/components/PageLayout';
import { api, type Assignment, type AnalyticsAssignment, type StudentRosterItem } from '@/lib/api';
import { CameraIcon, EnrollIcon } from '@/components/ui/Icons';

export default function ClassDetailPage() {
  const params = useParams();
  const rawId = Array.isArray(params?.id) ? params.id[0] : params?.id;
  const sectionId = rawId ? Number(rawId) : NaN;

  const [assignments, setAssignments] = useState<Assignment[]>([]);
  const [analytics, setAnalytics] = useState<AnalyticsAssignment[]>([]);
  const [roster, setRoster] = useState<StudentRosterItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [activeTab, setActiveTab] = useState<'roster' | 'attendance'>('roster');
  const [search, setSearch] = useState('');

  useEffect(() => {
    if (!Number.isFinite(sectionId)) {
      setError('Invalid class section.');
      setLoading(false);
      return;
    }
    Promise.all([
      api.getTeacherAssignments(),
      api.getAnalyticsAssignments().catch(() => [] as AnalyticsAssignment[]),
      api.getStudentRoster().catch(() => [] as StudentRosterItem[]),
    ])
      .then(([a, an, r]) => {
        setAssignments((Array.isArray(a) ? a : []).filter((x) => x.classSection?.id === sectionId));
        setAnalytics((Array.isArray(an) ? an : []).filter((x) => x.classSectionId === sectionId));
        setRoster((Array.isArray(r) ? r : []).filter((s) =>
          s.classSectionIds?.includes(sectionId) || (!s.classSectionIds?.length && s.classSectionId === sectionId)
        ));
      })
      .catch((reason) => setError(reason instanceof Error ? reason.message : 'Could not load class details.'))
      .finally(() => setLoading(false));
  }, [sectionId]);

  const sectionName = assignments[0]?.classSection?.name || roster[0]?.classSectionNames?.[0] || roster[0]?.classSectionName || `Section ${sectionId}`;
  const subjects = useMemo(() => {
    const map = new Map<number, { id: number; code: string; name: string }>();
    for (const a of assignments) {
      if (a.subject?.id != null) map.set(a.subject.id, { id: a.subject.id, code: a.subject.code, name: a.subject.name });
    }
    return [...map.values()];
  }, [assignments]);

  const filteredRoster = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return roster;
    return roster.filter((s) => s.name.toLowerCase().includes(q) || s.rollNumber.toLowerCase().includes(q));
  }, [roster, search]);

  const totalConducted = analytics.reduce((n, a) => n + (a.conductedSessionCount || 0), 0);
  const totalScheduled = analytics.reduce((n, a) => n + (a.totalScheduledSessions || 0), 0);
  const totalDefaulters = analytics.reduce((n, a) => n + (a.defaulters || []).length, 0);

  return (
    <PageLayout
      title={sectionName}
      crumbs={[
        { label: 'Workspace', href: '/app' },
        { label: 'Classes', href: '/app/classes' },
        { label: sectionName },
      ]}
      actions={
        <div style={{ display: 'flex', gap: 10 }}>
          <Link href="/app/enrollment" className="button-secondary cs-button">
            <EnrollIcon size={16} />
            <span>Enrol Student</span>
          </Link>
          <Link href="/app/teacher" className="button-primary cs-button">
            <CameraIcon size={16} />
            <span>Take Attendance</span>
          </Link>
        </div>
      }
    >
      {error && <div role="alert" className="cs-banner cs-banner-error" style={{ marginBottom: 16 }}>{error}</div>}
      {loading && <p role="status">Loading class…</p>}

      {!loading && !error && (
        <>
          <div className="stats-grid" style={{ marginBottom: 24 }}>
            <div className="stat-card blue">
              <div className="stat-value">{roster.length}</div>
              <div className="stat-label">Enrolled Students</div>
            </div>
            <div className="stat-card green">
              <div className="stat-value">{totalConducted}</div>
              <div className="stat-label">Sessions Conducted</div>
            </div>
            <div className="stat-card purple">
              <div className="stat-value">{totalScheduled}</div>
              <div className="stat-label">Sessions Scheduled</div>
            </div>
            <div className="stat-card amber">
              <div className="stat-value">{totalDefaulters}</div>
              <div className="stat-label">Defaulters</div>
            </div>
          </div>

          {subjects.length > 0 && (
            <div className="section-card" style={{ marginBottom: 24 }}>
              <div className="section-head"><div><span className="eyebrow">Subjects</span><h2>Assigned Subjects</h2></div></div>
              <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', marginTop: 12 }}>
                {subjects.map((s) => (
                  <span key={s.id} className="badge badge-blue">{s.code} — {s.name}</span>
                ))}
              </div>
            </div>
          )}

          <div className="section-card">
            <div className="section-head">
              <div style={{ display: 'flex', gap: 8 }}>
                <button type="button" className={`btn-sm ${activeTab === 'roster' ? '' : 'btn-secondary'}`} onClick={() => setActiveTab('roster')}>
                  Roster ({roster.length})
                </button>
                <button type="button" className={`btn-sm ${activeTab === 'attendance' ? '' : 'btn-secondary'}`} onClick={() => setActiveTab('attendance')}>
                  Attendance by Subject
                </button>
              </div>
              {activeTab === 'roster' && (
                <div style={{ minWidth: 220 }}>
                  <input
                    type="text"
                    placeholder="Search roster…"
                    value={search}
                    onChange={(e) => setSearch(e.target.value)}
                    style={{ width: '100%', padding: '8px 12px', borderRadius: 8, border: '1px solid var(--line)' }}
                  />
                </div>
              )}
            </div>

            {activeTab === 'roster' && (
              <div className="table-wrap" style={{ marginTop: 16 }}>
                <table>
                  <thead>
                    <tr><th>Roll No.</th><th>Name</th><th>Face</th><th>Consent</th><th>Action</th></tr>
                  </thead>
                  <tbody>
                    {filteredRoster.map((s) => (
                      <tr key={s.id}>
                        <td style={{ fontFamily: 'monospace' }}>{s.rollNumber}</td>
                        <td><strong>{s.name}</strong>{!s.active && <span className="badge badge-gray" style={{ marginLeft: 8 }}>inactive</span>}</td>
                        <td><span className={`badge ${s.faceRegistered ? 'badge-green' : 'badge-amber'}`}>{s.faceRegistered ? 'Enrolled' : 'Pending'}</span></td>
                        <td><span className={`badge ${s.consentGiven ? 'badge-green' : 'badge-red'}`}>{s.consentGiven ? 'Given' : 'Missing'}</span></td>
                        <td><Link href={`/app/students/${s.id}`} className="btn-sm btn-secondary" style={{ textDecoration: 'none' }}>Profile →</Link></td>
                      </tr>
                    ))}
                    {filteredRoster.length === 0 && (
                      <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--text-muted)' }}>
                        {roster.length === 0 ? 'No students are enrolled in this section yet.' : `No students match “${search}”.`}
                      </td></tr>
                    )}
                  </tbody>
                </table>
              </div>
            )}

            {activeTab === 'attendance' && (
              <div className="table-wrap" style={{ marginTop: 16 }}>
                {analytics.length === 0 ? (
                  <p className="hint">No attendance analytics for this section yet.</p>
                ) : (
                  <table>
                    <thead>
                      <tr><th>Subject</th><th>Conducted</th><th>Finalized</th><th>Scheduled</th><th>Defaulters</th><th>Window</th></tr>
                    </thead>
                    <tbody>
                      {analytics.map((a) => {
                        const subj = subjects.find((s) => s.id === a.subjectId);
                        return (
                          <tr key={`${a.subjectId}-${a.classSectionId}`}>
                            <td><strong>{subj ? `${subj.code} — ${subj.name}` : `Subject #${a.subjectId}`}</strong></td>
                            <td className="tabular-nums">{a.conductedSessionCount}</td>
                            <td className="tabular-nums">{a.finalizedSessionCount}</td>
                            <td className="tabular-nums">{a.totalScheduledSessions}</td>
                            <td><span className={`badge ${(a.defaulters || []).length > 0 ? 'badge-amber' : 'badge-gray'}`}>{(a.defaulters || []).length}</span></td>
                            <td style={{ fontSize: 12, color: 'var(--text-muted)' }}>{a.from} → {a.to}</td>
                          </tr>
                        );
                      })}
                    </tbody>
                  </table>
                )}
              </div>
            )}
          </div>
        </>
      )}
    </PageLayout>
  );
}
