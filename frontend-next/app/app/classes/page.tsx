'use client';

import React, { useEffect, useMemo, useState } from 'react';
import Link from 'next/link';
import { PageLayout } from '@/components/PageLayout';
import { api, type Assignment, type AnalyticsAssignment } from '@/lib/api';
import { CameraIcon, EnrollIcon } from '@/components/ui/Icons';
import { ExpandableSearch, NumberOdometer } from '@/components/ui/MotionPrimitives';

type ClassRow = {
  sectionId: number;
  sectionName: string;
  academicYear: number | null;
  subjects: { subjectId: number; code: string; name: string }[];
  conducted: number;
  finalized: number;
  scheduled: number;
  defaulters: number;
};

export default function ClassesPage() {
  const [rows, setRows] = useState<ClassRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [search, setSearch] = useState('');

  useEffect(() => {
    Promise.all([api.getTeacherAssignments(), api.getAnalyticsAssignments().catch(() => [])])
      .then(([assignments, analytics]: [Assignment[], AnalyticsAssignment[]]) => {
        const bySection = new Map<number, ClassRow>();
        for (const a of Array.isArray(assignments) ? assignments : []) {
          if (!a.active) continue;
          const sid = a.classSection?.id;
          if (sid == null) continue;
          let row = bySection.get(sid);
          if (!row) {
            row = {
              sectionId: sid,
              sectionName: a.classSection.name,
              academicYear: a.classSection.academicYear ?? null,
              subjects: [],
              conducted: 0,
              finalized: 0,
              scheduled: 0,
              defaulters: 0,
            };
            bySection.set(sid, row);
          }
          if (a.subject?.id != null && !row.subjects.some((s) => s.subjectId === a.subject.id)) {
            row.subjects.push({ subjectId: a.subject.id, code: a.subject.code, name: a.subject.name });
          }
        }
        for (const an of Array.isArray(analytics) ? analytics : []) {
          const row = bySection.get(an.classSectionId);
          if (!row) continue;
          row.conducted += an.conductedSessionCount || 0;
          row.finalized += an.finalizedSessionCount || 0;
          row.scheduled += an.totalScheduledSessions || 0;
          row.defaulters += (an.defaulters || []).length;
        }
        setRows([...bySection.values()].sort((a, b) => a.sectionName.localeCompare(b.sectionName)));
      })
      .catch((reason) => setError(reason instanceof Error ? reason.message : 'Could not load classes.'))
      .finally(() => setLoading(false));
  }, []);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return rows;
    return rows.filter(
      (r) =>
        r.sectionName.toLowerCase().includes(q) ||
        r.subjects.some((s) => s.code.toLowerCase().includes(q) || s.name.toLowerCase().includes(q))
    );
  }, [rows, search]);

  const totalDefaulters = rows.reduce((n, r) => n + r.defaulters, 0);

  return (
    <PageLayout
      title="Classes & Sections"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Classes' }]}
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
      {loading && <p role="status">Loading classes…</p>}

      {!loading && !error && rows.length === 0 && (
        <div className="section-card">
          <p className="hint" style={{ margin: 0 }}>
            No classes are assigned to your account yet. Ask your institution admin to assign you to a class section
            and subject under <Link href="/app/timetable">Timetable</Link> or the admin panel.
          </p>
        </div>
      )}

      {!loading && rows.length > 0 && (
        <>
          <div className="stats-grid" style={{ marginBottom: 24 }}>
            <div className="stat-card blue">
              <div className="stat-value"><NumberOdometer value={rows.length} /></div>
              <div className="stat-label">Assigned Classes</div>
            </div>
            <div className="stat-card green">
              <div className="stat-value"><NumberOdometer value={rows.reduce((n, r) => n + r.conducted, 0)} /></div>
              <div className="stat-label">Sessions Conducted</div>
            </div>
            <div className="stat-card purple">
              <div className="stat-value"><NumberOdometer value={rows.reduce((n, r) => n + r.scheduled, 0)} /></div>
              <div className="stat-label">Sessions Scheduled</div>
            </div>
            <div className="stat-card amber">
              <div className="stat-value"><NumberOdometer value={totalDefaulters} /></div>
              <div className="stat-label">Defaulters (below threshold)</div>
            </div>
          </div>

          <div className="section-card">
            <div className="section-head">
              <div>
                <span className="eyebrow">Faculty Assignments</span>
                <h2>Active Assigned Classes</h2>
                <p className="hint">Select a class section to view the student roster and attendance summary.</p>
              </div>
              <div>
                <ExpandableSearch
                  placeholder="Search by class or subject..."
                  ariaLabel="Search by class or subject"
                  value={search}
                  onChange={setSearch}
                />
              </div>
            </div>

            <div className="table-wrap" style={{ marginTop: 16 }}>
              <table>
                <thead>
                  <tr>
                    <th>Class Section</th>
                    <th>Subjects</th>
                    <th>Sessions</th>
                    <th>Defaulters</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  {filtered.map((c) => (
                    <tr key={c.sectionId}>
                      <td>
                        <Link href={`/app/classes/${c.sectionId}`} style={{ fontWeight: 700, fontSize: 14 }}>
                          {c.sectionName}
                        </Link>
                        {c.academicYear != null && (
                          <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>AY {c.academicYear}</div>
                        )}
                      </td>
                      <td>
                        {c.subjects.map((s) => (
                          <div key={s.subjectId} style={{ fontSize: 13 }}>
                            <strong>{s.code}</strong> · {s.name}
                          </div>
                        ))}
                      </td>
                      <td>
                        <span className="tabular-nums">{c.conducted}</span>
                        <span style={{ fontSize: 12, color: 'var(--text-muted)' }}> / {c.scheduled} scheduled</span>
                      </td>
                      <td>
                        <span className={`badge ${c.defaulters > 0 ? 'badge-amber' : 'badge-gray'}`}>{c.defaulters}</span>
                      </td>
                      <td>
                        <Link href={`/app/classes/${c.sectionId}`} className="btn-sm btn-secondary" style={{ textDecoration: 'none' }}>
                          View Details →
                        </Link>
                      </td>
                    </tr>
                  ))}
                  {filtered.length === 0 && (
                    <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--text-muted)' }}>No classes match “{search}”.</td></tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </>
      )}
    </PageLayout>
  );
}
