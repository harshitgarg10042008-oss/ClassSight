'use client';

import React, { useCallback, useEffect, useState, Suspense } from 'react';
import Link from 'next/link';
import { useSearchParams } from 'next/navigation';
import { PageLayout } from '@/components/PageLayout';
import { RouteState } from '@/components/RouteState';
import { api, type Review, type ReviewRecord } from '@/lib/api';
import { ReviewIcon, CameraIcon, CheckIcon } from '@/components/ui/Icons';
import { CheckmarkDraw, ProgressButton, SwipeActionCard } from '@/components/ui/MotionPrimitives';

type SessionRow = {
  id: number;
  status?: string;
  startedAt?: string;
  subject?: { name?: string; code?: string };
  classSection?: { name?: string };
  room?: { name?: string };
};

const DECISIONS = ['PRESENT', 'ABSENT', 'LATE', 'ON_DUTY', 'APPROVED_LEAVE'] as const;
type Decision = (typeof DECISIONS)[number];

function ReviewQueueContent() {
  const searchParams = useSearchParams();
  const requestedSession = searchParams.get('session');

  const [sessionId, setSessionId] = useState<number | null>(requestedSession ? Number(requestedSession) : null);
  const [sessionInput, setSessionInput] = useState(requestedSession ?? '');
  const [review, setReview] = useState<Review | null>(null);
  const [sessions, setSessions] = useState<SessionRow[]>([]);
  const [decisions, setDecisions] = useState<Record<number, Decision>>({});
  const [ackUnknown, setAckUnknown] = useState(false);
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [msg, setMsg] = useState('');

  const loadSessions = useCallback(() => {
    api.getMySessions()
      .then((data) => setSessions(Array.isArray(data) ? (data as SessionRow[]) : []))
      .catch(() => setSessions([]));
  }, []);

  const loadReview = useCallback((id: number) => {
    setLoading(true);
    setError('');
    setMsg('');
    api.getReview(id)
      .then((data) => {
        setReview(data);
        const initial: Record<number, Decision> = {};
        for (const record of data.records ?? []) {
          initial[record.studentId] = 'PRESENT';
        }
        setDecisions(initial);
        setAckUnknown(false);
      })
      .catch((reason: unknown) => {
        setReview(null);
        setError(reason instanceof Error ? reason.message : 'Unable to load this session for review.');
      })
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => {
    loadSessions();
    if (sessionId) {
      loadReview(sessionId);
    } else {
      api.getLatestSession()
        .then((latest) => {
          if (latest && typeof latest.id === 'number') {
            setSessionId(latest.id);
            loadReview(latest.id);
          }
        })
        .catch(() => { /* no sessions yet */ });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  function openSession(id: number) {
    setSessionId(id);
    setSessionInput(String(id));
    loadReview(id);
  }

  function handleSessionInput(e: React.FormEvent) {
    e.preventDefault();
    const id = Number(sessionInput);
    if (!Number.isFinite(id) || id <= 0) {
      setError('Enter a valid session ID.');
      return;
    }
    openSession(id);
  }

  async function handleFinalize() {
    if (!sessionId || busy) return;
    setBusy(true);
    setMsg('');
    try {
      const csrf = await api.getCsrf();
      const decisionsList = Object.entries(decisions).map(([studentId, decision]) => ({
        studentId: Number(studentId),
        decision,
      }));
      const result = await api.submitReview(sessionId, decisionsList, csrf.token, ackUnknown);
      setMsg(`Session #${sessionId} review submitted. Status: ${result?.status ?? 'updated'}.`);
      loadReview(sessionId);
      loadSessions();
    } catch (err: unknown) {
      setMsg(err instanceof Error ? err.message : 'Review submission failed.');
    } finally {
      setBusy(false);
      setTimeout(() => setMsg(''), 6000);
    }
  }

  const reviewRecords: ReviewRecord[] = review?.records ?? [];
  const unknownCount = review?.unknownDetections ?? 0;
  const awaitingReview = review?.status === 'REVIEW_REQUIRED';
  const allDecided = reviewRecords.every((record) => decisions[record.studentId]);

  return (
    <PageLayout
      title="Faculty Review Queue"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Review Queue' }]}
      actions={
        <Link href="/app/teacher" className="button-primary cs-button">
          <CameraIcon size={16} />
          <span>New Camera Capture</span>
        </Link>
      }
    >
      <div className="section-card" style={{ marginBottom: 24 }}>
        <div className="section-head">
          <div>
            <span className="eyebrow">Human-in-the-Loop Oversight</span>
            <h2>{sessionId ? `Review: Session #${sessionId}` : 'Review Queue'}</h2>
            <p className="hint">
              Review uncertain detections below. Single-capture attendance cannot be committed without the faculty review call; multi-shot finalise can finalise a clean accumulator by explicit faculty action.
            </p>
          </div>
          {review && (
            <span className={`badge ${awaitingReview ? 'badge-amber' : 'badge-green'}`}>
              {review.status}
            </span>
          )}
        </div>

        <form onSubmit={handleSessionInput} style={{ display: 'flex', gap: 8, marginTop: 12, maxWidth: 360 }}>
          <input
            type="number"
            min={1}
            value={sessionInput}
            onChange={(e) => setSessionInput(e.target.value)}
            placeholder="Session ID"
            style={{ flex: 1, padding: '8px 12px', borderRadius: 8, border: '1px solid var(--line)', background: 'var(--surface)', color: 'var(--text)' }}
          />
          <button type="submit" className="btn-sm btn-secondary">Load</button>
        </form>

        {msg && (
          <div className={`alert ${msg.includes('failed') || msg.includes('Unable') ? 'alert-danger' : 'alert-success'}`} style={{ marginTop: 16, display: 'flex', alignItems: 'center', gap: 8 }}>
            {!(msg.includes('failed') || msg.includes('Unable')) && <CheckmarkDraw size={18} />}
            <span>{msg}</span>
          </div>
        )}

        <RouteState loading={loading} error={error} empty={false} emptyMessage="">
          {review && (
            <div style={{ marginTop: 20 }}>
              {review.photoUrl && (
                <div style={{ marginBottom: 16 }}>
                  <img
                    src={`${process.env.NEXT_PUBLIC_API_BASE_URL || ''}${review.photoUrl}`}
                    alt={`Captured photo for session ${review.sessionId}`}
                    style={{ maxWidth: 480, width: '100%', borderRadius: 12, border: '1px solid var(--line)' }}
                  />
                </div>
              )}

              <h3 style={{ fontSize: 15, marginBottom: 12 }}>
                Records Awaiting Faculty Decision ({reviewRecords.length})
                {unknownCount > 0 && <span className="badge badge-amber" style={{ marginLeft: 8 }}>{unknownCount} unknown faces</span>}
              </h3>

              {reviewRecords.length === 0 ? (
                <p role="status">No records are waiting for review in this session.</p>
              ) : (
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(300px, 1fr))', gap: 16 }}>
                  {reviewRecords.map((record) => {
                    const current = decisions[record.studentId];
                    return (
                      <SwipeActionCard
                        key={record.recordId}
                        onSwipeRight={() => setDecisions((d) => ({ ...d, [record.studentId]: 'PRESENT' }))}
                        onSwipeLeft={() => setDecisions((d) => ({ ...d, [record.studentId]: 'ABSENT' }))}
                      >
                        <div className="student-card" style={{ padding: 18, border: '1px solid var(--line)' }}>
                          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' }}>
                            <div>
                              <div style={{ fontWeight: 700, fontSize: 15 }}>{record.studentName}</div>
                              <div className="cs-mono" style={{ fontSize: 12, color: 'var(--text-muted)' }}>
                                {record.rollNumber}
                              </div>
                            </div>
                            <span className="badge badge-amber" style={{ fontSize: 12 }}>
                              {record.recognitionState || record.status}
                            </span>
                          </div>

                          <div style={{ marginTop: 8, fontSize: 12, color: 'var(--text-muted)' }}>
                            {record.qualityWarning && <span>Note: {record.qualityWarning}</span>}
                            {record.confidenceScore != null && <span> · Confidence: {(record.confidenceScore * 100).toFixed(0)}%</span>}
                          </div>

                          <div style={{ display: 'flex', gap: 8, marginTop: 14, flexWrap: 'wrap' }}>
                            {DECISIONS.map((decision) => (
                              <button
                                key={decision}
                                type="button"
                                className={`btn-sm ${current === decision ? '' : 'btn-secondary'}`}
                                style={
                                  current === decision
                                    ? {
                                        backgroundColor: decision === 'ABSENT' ? '#dc2626' : 'var(--tier-auto-text)',
                                        color: '#fff',
                                      }
                                    : undefined
                                }
                                onClick={() => setDecisions({ ...decisions, [record.studentId]: decision })}
                              >
                                {decision === 'PRESENT' && <CheckIcon size={14} />}
                                <span>{decision.replace(/_/g, ' ')}</span>
                              </button>
                            ))}
                          </div>
                        </div>
                      </SwipeActionCard>
                    );
                  })}
                </div>
              )}

              <div style={{ marginTop: 24, padding: 16, border: '1px solid var(--line)', borderRadius: 10, background: 'var(--surface-raised)' }}>
                <label style={{ display: 'flex', alignItems: 'center', gap: 10, cursor: 'pointer', fontSize: 13, fontWeight: 600 }}>
                  <input
                    type="checkbox"
                    checked={ackUnknown}
                    onChange={(e) => setAckUnknown(e.target.checked)}
                    style={{ width: 18, height: 18 }}
                  />
                  <span>
                    I reviewed unknown detections; unassigned faces are intentionally ignored.
                    {unknownCount > 0 && ` (${unknownCount} unknown face${unknownCount === 1 ? '' : 's'} detected)`}
                  </span>
                </label>
              </div>

              {awaitingReview && (
                <div style={{ marginTop: 20, display: 'flex', gap: 12, alignItems: 'center', flexWrap: 'wrap' }}>
                  <ProgressButton
                    type="button"
                    className="btn-lg"
                    busy={busy}
                    busyLabel="Finalizing…"
                    disabled={!ackUnknown || !allDecided}
                    onClick={handleFinalize}
                    style={{ minWidth: 200 }}
                  >
                    <ReviewIcon size={18} />
                    <span>Finalize &amp; Commit Attendance</span>
                  </ProgressButton>
                  {!ackUnknown && <span className="hint">Acknowledge unknown faces to continue.</span>}
                  {ackUnknown && !allDecided && <span className="hint">Choose a decision for every record.</span>}
                </div>
              )}
              {!awaitingReview && review.status === 'FINALIZED' && (
                <p className="hint" style={{ marginTop: 16 }}>This session is already finalized.</p>
              )}
            </div>
          )}
        </RouteState>
      </div>

      <div className="section-card">
        <div className="section-head">
          <div>
            <span className="eyebrow">Pending Sessions</span>
            <h2>Sessions Awaiting Review</h2>
          </div>
        </div>

        <RouteState loading={false} error="" empty={sessions.length === 0} emptyMessage="No sessions found for your account yet.">
          <div className="table-wrap" style={{ marginTop: 14 }}>
            <table>
              <thead>
                <tr>
                  <th>Session</th>
                  <th>Class Section</th>
                  <th>Subject</th>
                  <th>Started</th>
                  <th>Status</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {sessions.map((item) => (
                  <tr key={item.id}>
                    <td><strong>#{item.id}</strong></td>
                    <td>{item.classSection?.name ?? '—'}</td>
                    <td>{item.subject ? `${item.subject.code ?? ''} ${item.subject.name ?? ''}`.trim() : '—'}</td>
                    <td>{item.startedAt ? new Date(item.startedAt).toLocaleString() : '—'}</td>
                    <td><span className={`badge ${item.status === 'REVIEW_REQUIRED' ? 'badge-amber' : 'badge-gray'}`}>{item.status ?? '—'}</span></td>
                    <td>
                      <button type="button" className="btn-sm btn-secondary" onClick={() => openSession(item.id)}>
                        Open
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </RouteState>
      </div>
    </PageLayout>
  );
}

export default function ReviewQueuePage() {
  return (
    <Suspense fallback={<div className="empty-state" style={{ minHeight: '60vh', display: 'flex', alignItems: 'center', justifyContent: 'center' }}><div className="spinner" style={{ width: 28, height: 28, margin: '0 auto 12px' }} /><p>Loading review queue…</p></div>}>
      <ReviewQueueContent />
    </Suspense>
  );
}
