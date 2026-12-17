'use client';

import React, { useEffect, useMemo, useState } from 'react';
import Link from 'next/link';
import { PageLayout } from '@/components/PageLayout';
import { api } from '@/lib/api';
import { CameraIcon, ReviewIcon } from '@/components/ui/Icons';
import { NumberOdometer } from '@/components/ui/MotionPrimitives';

type SessionRow = {
  id: number;
  status: string;
  startedAt?: string;
  endedAt?: string;
  qualityWarning?: string;
  classSection?: string;
  subject?: string;
  room?: string;
  camera?: string;
};

function str(v: unknown): string | undefined {
  if (v == null) return undefined;
  if (typeof v === 'string') return v;
  if (typeof v === 'object' && v !== null && 'name' in (v as Record<string, unknown>)) {
    return String((v as Record<string, unknown>).name);
  }
  return undefined;
}

function norm(s: SessionRow): SessionRow {
  const raw = s as unknown as Record<string, unknown>;
  const subject = raw.subject as Record<string, unknown> | undefined;
  return {
    ...s,
    classSection: str(raw.classSection),
    subject: subject ? `${subject.code ?? ''} — ${subject.name ?? ''}`.replace(/^ — | — $/g, '').trim() || undefined : undefined,
    room: str(raw.room),
    camera: str(raw.camera),
  };
}

const STATUS_META: Record<string, { label: string; tone: 'green' | 'amber' | 'red' | 'gray' | 'blue' }> = {
  FINALIZED: { label: 'Finalized', tone: 'green' },
  REVIEW_REQUIRED: { label: 'Awaiting Faculty Review', tone: 'amber' },
  CAPTURED: { label: 'Captured', tone: 'blue' },
  PROCESSING: { label: 'Processing', tone: 'blue' },
  OPEN: { label: 'Open', tone: 'blue' },
  FAILED: { label: 'Failed', tone: 'red' },
  CANCELLED: { label: 'Cancelled', tone: 'gray' },
};

export default function SessionsHistoryPage() {
  const [sessions, setSessions] = useState<SessionRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [filterState, setFilterState] = useState<'all' | 'review' | 'finalized'>('all');

  useEffect(() => {
    api.getMySessions()
      .then((data) => setSessions((Array.isArray(data) ? data : []).map((s) => norm(s as unknown as SessionRow))))
      .catch((reason) => setError(reason instanceof Error ? reason.message : 'Could not load sessions.'))
      .finally(() => setLoading(false));
  }, []);

  const filtered = useMemo(() => sessions.filter((s) => {
    if (filterState === 'review') return s.status === 'REVIEW_REQUIRED';
    if (filterState === 'finalized') return s.status === 'FINALIZED';
    return true;
  }), [sessions, filterState]);

  const counts = useMemo(() => ({
    review: sessions.filter((s) => s.status === 'REVIEW_REQUIRED').length,
    finalized: sessions.filter((s) => s.status === 'FINALIZED').length,
    failed: sessions.filter((s) => s.status === 'FAILED').length,
  }), [sessions]);

  return (
    <PageLayout
      title="Attendance Sessions"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Sessions' }]}
      actions={
        <div style={{ display: 'flex', gap: 10, flexWrap: 'wrap' }}>
          <Link href="/app/review" className="button-secondary cs-button">
            <ReviewIcon size={16} />
            <span>Open Review Queue</span>
          </Link>
          <Link href="/app/teacher" className="button-primary cs-button">
            <CameraIcon size={16} />
            <span>Take Attendance</span>
          </Link>
        </div>
      }
    >
      {error && <div role="alert" className="cs-banner cs-banner-error" style={{ marginBottom: 16 }}>{error}</div>}
      {loading && <p role="status">Loading sessions…</p>}

      {!loading && !error && sessions.length === 0 && (
        <div className="section-card">
          <p className="hint" style={{ margin: 0 }}>
            No attendance sessions yet. Start a capture from <Link href="/app/teacher">Take Attendance</Link> and it will appear here.
          </p>
        </div>
      )}

      {!loading && sessions.length > 0 && (
        <>
          <div className="stats-grid" style={{ marginBottom: 24 }}>
            <div className="stat-card blue">
              <div className="stat-value"><NumberOdometer value={sessions.length} /></div>
              <div className="stat-label">Total Sessions</div>
            </div>
            <div className="stat-card amber">
              <div className="stat-value"><NumberOdometer value={counts.review} /></div>
              <div className="stat-label">Awaiting Faculty Review</div>
            </div>
            <div className="stat-card green">
              <div className="stat-value"><NumberOdometer value={counts.finalized} /></div>
              <div className="stat-label">Finalized Sessions</div>
            </div>
            <div className="stat-card red">
              <div className="stat-value">{counts.failed}</div>
              <div className="stat-label">Failed Captures</div>
            </div>
          </div>

          <div className="section-card">
            <div className="section-head">
              <div>
                <span className="eyebrow">Audit &amp; Verification</span>
                <h2>Captured Sessions Register</h2>
                <p className="hint">
                  Each session keeps the capture photo, recognition diagnostics and review decisions. Attendance cannot be committed without the faculty review step.
                </p>
              </div>
              <div style={{ display: 'flex', gap: 8 }}>
                <button type="button" className={`btn-sm ${filterState === 'all' ? '' : 'btn-secondary'}`} onClick={() => setFilterState('all')}>
                  All ({sessions.length})
                </button>
                <button type="button" className={`btn-sm ${filterState === 'review' ? '' : 'btn-secondary'}`} onClick={() => setFilterState('review')}>
                  Needs Review ({counts.review})
                </button>
                <button type="button" className={`btn-sm ${filterState === 'finalized' ? '' : 'btn-secondary'}`} onClick={() => setFilterState('finalized')}>
                  Finalized ({counts.finalized})
                </button>
              </div>
            </div>

            <div className="table-wrap" style={{ marginTop: 16 }}>
              <table>
                <thead>
                  <tr>
                    <th>Session</th>
                    <th>Class &amp; Subject</th>
                    <th>Conducted</th>
                    <th>Location</th>
                    <th>Quality</th>
                    <th>Status</th>
                    <th>Action</th>
                  </tr>
                </thead>
                <tbody>
                  {filtered.map((s) => {
                    const meta = STATUS_META[s.status] || { label: s.status, tone: 'gray' as const };
                    return (
                      <tr key={s.id}>
                        <td>
                          <Link href={`/app/sessions/${s.id}`} style={{ fontWeight: 700, fontFamily: 'monospace' }}>
                            #{s.id}
                          </Link>
                        </td>
                        <td>
                          <strong>{s.classSection || '—'}</strong>
                          <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>{s.subject || '—'}</div>
                        </td>
                        <td style={{ fontSize: 13 }}>{s.startedAt ? new Date(s.startedAt).toLocaleString() : '—'}</td>
                        <td>
                          <span style={{ fontSize: 12, color: 'var(--text-muted)' }}>{[s.room, s.camera].filter(Boolean).join(' · ') || '—'}</span>
                        </td>
                        <td>
                          <span style={{ fontSize: 12, color: s.qualityWarning ? 'var(--tier-review-text)' : 'var(--text-muted)' }}>
                            {s.qualityWarning || 'OK'}
                          </span>
                        </td>
                        <td>
                          <span className={`badge badge-${meta.tone}`}>{meta.label}</span>
                        </td>
                        <td>
                          {s.status === 'REVIEW_REQUIRED' ? (
                            <Link href={`/app/review?session=${s.id}`} className="btn-sm" style={{ textDecoration: 'none' }}>
                              Review Now
                            </Link>
                          ) : (
                            <Link href={`/app/sessions/${s.id}`} className="btn-sm btn-secondary" style={{ textDecoration: 'none' }}>
                              Detail →
                            </Link>
                          )}
                        </td>
                      </tr>
                    );
                  })}
                  {filtered.length === 0 && (
                    <tr><td colSpan={7} style={{ textAlign: 'center', color: 'var(--text-muted)' }}>No sessions match this filter.</td></tr>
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
