'use client';

import React, { useEffect, useMemo, useState } from 'react';
import Link from 'next/link';
import { useParams } from 'next/navigation';
import { PageLayout } from '@/components/PageLayout';
import { api, type Review, type ReviewRecord } from '@/lib/api';
import { ReviewIcon } from '@/components/ui/Icons';

const STATUS_LABEL: Record<string, string> = {
  PRESENT: 'Present',
  ABSENT: 'Absent',
  REVIEW: 'Awaiting review',
  LATE: 'Late',
  ON_DUTY: 'On duty',
  APPROVED_LEAVE: 'Approved leave',
};

function tone(status: string | undefined): 'green' | 'amber' | 'red' | 'gray' | 'blue' {
  switch (status) {
    case 'PRESENT': case 'APPROVED_LEAVE': case 'ON_DUTY': return 'green';
    case 'REVIEW': return 'amber';
    case 'ABSENT': case 'LATE': return 'red';
    default: return 'gray';
  }
}

export default function SessionDetailPage() {
  const params = useParams();
  const sessionId = (Array.isArray(params?.id) ? params.id[0] : params?.id) || '';

  const [review, setReview] = useState<Review | null>(null);
  const [sessionMeta, setSessionMeta] = useState<Record<string, unknown> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!sessionId) { setError('Missing session id.'); setLoading(false); return; }
    Promise.all([
      api.getReview(Number(sessionId)).catch((e) => { throw e; }),
      api.rawFetch(`/api/attendance-sessions/${sessionId}`).then((r) => (r.ok ? r.json() : null)).catch(() => null),
    ])
      .then(([r, meta]) => { setReview(r); setSessionMeta(meta); })
      .catch((reason) => setError(reason instanceof Error ? reason.message : 'Could not load session.'))
      .finally(() => setLoading(false));
  }, [sessionId]);

  const records = useMemo(() => review?.records ?? review?.allRecords ?? [], [review]);
  const counts = useMemo(() => {
    const c: Record<string, number> = {};
    for (const r of records) {
      const key = r.status || 'UNKNOWN';
      c[key] = (c[key] || 0) + 1;
    }
    return c;
  }, [records]);
  const absent = records.filter((r) => r.status === 'ABSENT');
  const awaiting = records.filter((r) => r.status === 'REVIEW' || r.recognitionState === 'REVIEW');
  const diagnostics = review?.diagnostics ?? [];

  const meta = sessionMeta as Record<string, unknown> | null;
  const pick = (v: unknown): string => {
    if (v == null) return '—';
    if (typeof v === 'object' && 'name' in (v as Record<string, unknown>)) return String((v as Record<string, unknown>).name);
    return String(v);
  };
  const subjectObj = meta?.subject as Record<string, unknown> | undefined;
  const subjectLabel = subjectObj ? `${subjectObj.code ?? ''} — ${subjectObj.name ?? ''}`.replace(/^ — | — $/g, '') : '—';
  const startedAt = meta?.startedAt ? new Date(String(meta.startedAt)).toLocaleString() : '—';

  return (
    <PageLayout
      title={`Session #${sessionId} Attendance Detail`}
      crumbs={[
        { label: 'Workspace', href: '/app' },
        { label: 'Sessions', href: '/app/sessions' },
        { label: `#${sessionId}` },
      ]}
      actions={
        <div style={{ display: 'flex', gap: 10 }}>
          {review?.status === 'REVIEW_REQUIRED' && (
            <Link href={`/app/review?session=${sessionId}`} className="button-primary cs-button">
              <ReviewIcon size={16} />
              <span>Proceed to Faculty Review</span>
            </Link>
          )}
          {review?.status === 'FINALIZED' && (
            <span className="badge badge-green" style={{ padding: '8px 14px', fontSize: 13 }}>Attendance Committed</span>
          )}
        </div>
      }
    >
      {error && <div role="alert" className="cs-banner cs-banner-error" style={{ marginBottom: 16 }}>{error}</div>}
      {loading && <p role="status">Loading session…</p>}

      {!loading && review && (
        <>
          <div className="section-card" style={{ marginBottom: 24 }}>
            <div className="section-head">
              <div>
                <span className="eyebrow">Session Metadata</span>
                <h2>{subjectLabel}</h2>
                <p className="hint">
                  {pick(meta?.classSection)} · {pick(meta?.room)} · {startedAt}
                  {review.quality?.warning ? ` · Quality warning: ${review.quality.warning}` : ''}
                </p>
              </div>
              <span className={`badge ${review.status === 'REVIEW_REQUIRED' ? 'badge-amber' : review.status === 'FINALIZED' ? 'badge-green' : 'badge-gray'}`}>
                {review.status}
              </span>
            </div>

            <div className="stats-grid" style={{ marginTop: 16 }}>
              <div className="stat-card green"><div className="stat-value">{counts.PRESENT ?? 0}</div><div className="stat-label">Present</div></div>
              <div className="stat-card amber"><div className="stat-value">{awaiting.length}</div><div className="stat-label">Awaiting Review</div></div>
              <div className="stat-card red"><div className="stat-value">{counts.ABSENT ?? 0}</div><div className="stat-label">Absent</div></div>
              <div className="stat-card blue"><div className="stat-value">{records.length}</div><div className="stat-label">Records</div></div>
            </div>

            <div style={{ marginTop: 14, padding: '10px 14px', border: '1px solid var(--line)', borderRadius: 8, background: 'var(--surface-raised)', fontSize: 12, color: 'var(--text-muted)' }}>
              Single-capture attendance cannot be committed without the faculty review step; multi-shot finalise can finalise a clean accumulator by explicit faculty action.
              {review.unknownDetections != null && review.unknownDetections > 0 && ` ${review.unknownDetections} unknown face detection(s) were ignored.`}
            </div>
          </div>

          <div className="section-card" style={{ marginBottom: 24 }}>
            <div className="section-head">
              <div>
                <span className="eyebrow">Roster</span>
                <h2>Session Records ({records.length})</h2>
              </div>
            </div>
            <div className="table-wrap" style={{ marginTop: 16 }}>
              <table>
                <thead>
                  <tr><th>Roll Number</th><th>Student</th><th>Status</th><th>Confidence</th><th>Action</th></tr>
                </thead>
                <tbody>
                  {records.map((r: ReviewRecord) => (
                    <tr key={r.recordId}>
                      <td style={{ fontFamily: 'monospace' }}>{r.rollNumber || '—'}</td>
                      <td><strong>{r.studentName || '—'}</strong></td>
                      <td><span className={`badge badge-${tone(r.status)}`}>{STATUS_LABEL[r.status ?? ''] ?? r.status ?? '—'}</span></td>
                      <td style={{ fontFamily: 'monospace', fontSize: 12 }}>{r.confidenceScore != null ? Number(r.confidenceScore).toFixed(2) : '—'}</td>
                      <td><Link href={`/app/students/${r.studentId}`} className="btn-sm btn-secondary" style={{ textDecoration: 'none' }}>Profile →</Link></td>
                    </tr>
                  ))}
                  {records.length === 0 && (
                    <tr><td colSpan={5} style={{ textAlign: 'center', color: 'var(--text-muted)' }}>No attendance records for this session.</td></tr>
                  )}
                </tbody>
              </table>
            </div>
          </div>

          {absent.length > 0 && (
            <div className="section-card" style={{ marginBottom: 24 }}>
              <div className="section-head">
                <div><span className="eyebrow">Absent</span><h2>Absent Students ({absent.length})</h2></div>
              </div>
              <div className="table-wrap" style={{ marginTop: 16 }}>
                <table>
                  <thead><tr><th>Roll Number</th><th>Student</th><th>Action</th></tr></thead>
                  <tbody>
                    {absent.map((r) => (
                      <tr key={r.recordId}>
                        <td style={{ fontFamily: 'monospace' }}>{r.rollNumber || '—'}</td>
                        <td><Link href={`/app/students/${r.studentId}`} style={{ fontWeight: 600 }}>{r.studentName || '—'}</Link></td>
                        <td><Link href={`/app/students/${r.studentId}`} className="btn-sm btn-secondary" style={{ textDecoration: 'none' }}>Student Profile →</Link></td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}

          {diagnostics.length > 0 && (
            <div className="section-card">
              <div className="section-head">
                <div>
                  <span className="eyebrow">Pipeline Trace</span>
                  <h2>Recognition Diagnostics</h2>
                </div>
              </div>
              <div className="table-wrap" style={{ marginTop: 16 }}>
                <table>
                  <thead>
                    <tr><th>Face #</th><th>Match</th><th>Distance</th><th>State</th><th>Rejection</th></tr>
                  </thead>
                  <tbody>
                    {diagnostics.map((d, i) => (
                      <tr key={i}>
                        <td><strong>#{d.face_index ?? i + 1}</strong></td>
                        <td>{d.student_id != null ? `Student #${d.student_id}` : '—'}</td>
                        <td style={{ fontFamily: 'monospace', fontWeight: 700 }}>{d.distance != null ? Number(d.distance).toFixed(2) : '—'}</td>
                        <td><span className={`badge ${d.recognition_state === 'AUTO' ? 'badge-green' : d.recognition_state === 'REVIEW' ? 'badge-amber' : 'badge-red'}`}>{d.recognition_state ?? '—'}</span></td>
                        <td style={{ fontSize: 12, color: 'var(--text-muted)' }}>{d.rejection_reason || '—'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </div>
          )}
        </>
      )}
    </PageLayout>
  );
}
