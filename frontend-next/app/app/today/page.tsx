'use client';

import React, { useEffect, useMemo, useState } from 'react';
import Link from 'next/link';
import { PageLayout } from '@/components/PageLayout';
import { api, type TimetablePeriod, type TimetableSlot } from '@/lib/api';
import { CameraIcon } from '@/components/ui/Icons';

function nowHm(): string {
  const d = new Date();
  return `${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}`;
}

export default function TodayPage() {
  const [period, setPeriod] = useState<TimetablePeriod | null>(null);
  const [slots, setSlots] = useState<TimetableSlot[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    Promise.all([api.getCurrentPeriod(), api.getTimetableSlots()])
      .then(([p, s]) => {
        setPeriod(p);
        setSlots(Array.isArray(s) ? s : []);
      })
      .catch((reason) => setError(reason instanceof Error ? reason.message : 'Could not load today\'s schedule.'))
      .finally(() => setLoading(false));
  }, []);

  const todayDow = new Date().getDay() === 0 ? 7 : new Date().getDay();
  const todaySlots = useMemo(
    () => slots
      .filter((s) => s.dayOfWeek === todayDow)
      .sort((a, b) => a.startTime.localeCompare(b.startTime)),
    [slots, todayDow]
  );
  const now = nowHm();
  const active = period?.session ? period : null;

  return (
    <PageLayout
      title="Today’s Schedule"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Today' }]}
      actions={
        <Link href="/app/teacher" className="button-primary cs-button">
          <CameraIcon size={16} />
          <span>Launch Camera Capture</span>
        </Link>
      }
    >
      {error && <div role="alert" className="cs-banner cs-banner-error" style={{ marginBottom: 16 }}>{error}</div>}
      {loading && <p role="status">Loading today’s schedule…</p>}

      {!loading && (
        <>
          <div className="section-card" style={{ marginBottom: 24 }}>
            <div className="section-head">
              <div>
                <span className="eyebrow">Active Period Window</span>
                <h2>Current Timetable Window</h2>
                <p className="hint">
                  Faculties can capture attendance while the scheduled window is open. Capture outside the scheduled window is logged as a late capture.
                </p>
              </div>
              {active ? (
                <span className="badge badge-green">{period?.captureAllowed ? 'Capture Allowed' : 'Window Closed'}</span>
              ) : (
                <span className="badge badge-gray">No Active Period</span>
              )}
            </div>

            {active?.session ? (
              <div className="stats-grid" style={{ marginTop: 16 }}>
                <div className="stat-card green">
                  <div className="stat-value">{active.session.startTime} – {active.session.endTime}</div>
                  <div className="stat-label">Active Period ({active.session.sectionName})</div>
                </div>
                <div className="stat-card blue">
                  <div className="stat-value">{active.session.subjectCode}</div>
                  <div className="stat-label">{active.session.subjectName}</div>
                </div>
                <div className="stat-card amber">
                  <div className="stat-value">{active.session.roomName || '—'}</div>
                  <div className="stat-label">Room</div>
                </div>
                <div className="stat-card purple">
                  <div className="stat-value">{todaySlots.length}</div>
                  <div className="stat-label">Periods Scheduled Today</div>
                </div>
              </div>
            ) : (
              <p className="hint" style={{ marginTop: 16 }}>
                {period === null
                  ? 'No timetable session is active right now.'
                  : 'No class is scheduled for the current time.'}
              </p>
            )}

            <div style={{ marginTop: 20, display: 'flex', gap: 12, alignItems: 'center', flexWrap: 'wrap' }}>
              {active?.captureAllowed && (
                <Link href="/app/teacher" className="button-primary cs-button">
                  <CameraIcon size={16} />
                  <span>Take Attendance Now</span>
                </Link>
              )}
              <Link href="/app/timetable" className="button-secondary cs-button">
                <span>View Full Weekly Timetable</span>
              </Link>
            </div>
          </div>

          <div className="section-card">
            <div className="section-head">
              <div>
                <span className="eyebrow">Day Schedule</span>
                <h2>Today’s Periods</h2>
              </div>
              <span className="badge badge-blue">{todaySlots.length} period{todaySlots.length === 1 ? '' : 's'}</span>
            </div>

            {todaySlots.length === 0 ? (
              <p className="hint" style={{ marginTop: 16 }}>
                No periods are scheduled for today. Upload a timetable under <Link href="/app/timetable">Timetable</Link> to see the day schedule here.
              </p>
            ) : (
              <div className="table-wrap" style={{ marginTop: 16 }}>
                <table>
                  <thead>
                    <tr>
                      <th>Time</th>
                      <th>Subject</th>
                      <th>Section</th>
                      <th>Teacher</th>
                      <th>Room</th>
                      <th>Status</th>
                    </tr>
                  </thead>
                  <tbody>
                    {todaySlots.map((slot) => {
                      const isNow = slot.startTime <= now && now <= slot.endTime;
                      const isPast = slot.endTime < now;
                      const isCurrentSession = active?.session?.id != null
                        && active.session.subjectId != null
                        && slot.subjectCode === active.session.subjectCode
                        && slot.sectionName === active.session.sectionName
                        && slot.startTime === active.session.startTime;
                      return (
                        <tr key={slot.id}>
                          <td><strong style={{ fontFamily: 'monospace' }}>{slot.startTime} – {slot.endTime}</strong></td>
                          <td>
                            <strong>{slot.subjectName || slot.subjectCode || '—'}</strong>
                            {slot.subjectCode && <div style={{ fontSize: 12, color: 'var(--text-muted)' }}>{slot.subjectCode}</div>}
                          </td>
                          <td>{slot.sectionName || '—'}</td>
                          <td style={{ fontSize: 13, color: 'var(--text-muted)' }}>{slot.teacherName || slot.teacherUsername || '—'}</td>
                          <td style={{ fontSize: 13, color: 'var(--text-muted)' }}>{slot.roomName || '—'}</td>
                          <td>
                            <span className={`badge ${isCurrentSession || (isNow && !isCurrentSession) ? 'badge-green' : isPast ? 'badge-gray' : 'badge-blue'}`}>
                              {isCurrentSession ? (active?.captureAllowed ? 'Capture Open' : 'In Progress') : isNow ? 'In Progress' : isPast ? 'Completed' : 'Upcoming'}
                            </span>
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </>
      )}
    </PageLayout>
  );
}
