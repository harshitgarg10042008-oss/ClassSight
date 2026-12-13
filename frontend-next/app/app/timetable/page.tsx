'use client';

import React, { useCallback, useEffect, useMemo, useState } from 'react';
import Link from 'next/link';
import { PageLayout } from '@/components/PageLayout';
import { RouteState } from '@/components/RouteState';
import { api, type TimetableSlot } from '@/lib/api';
import { TimetableIcon, DownloadIcon } from '@/components/ui/Icons';

const API = process.env.NEXT_PUBLIC_API_BASE_URL || (process.env.NODE_ENV === 'development' ? 'http://localhost:8080' : '');
const DAY_NAMES = ['', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];

function hhmm(time?: string): string {
  if (!time) return '';
  return time.slice(0, 5);
}

export default function TimetablePage() {
  const [slots, setSlots] = useState<TimetableSlot[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [importing, setImporting] = useState(false);
  const [importMsg, setImportMsg] = useState('');
  const [importError, setImportError] = useState('');

  const load = useCallback(() => {
    setLoading(true);
    setError('');
    api.getTimetableSlots()
      .then((data) => setSlots(Array.isArray(data) ? data : []))
      .catch((reason: unknown) => setError(reason instanceof Error ? reason.message : 'Unable to load the timetable.'))
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => { load(); }, [load]);

  const timeRows = useMemo(() => {
    const times = new Set<string>();
    for (const slot of slots) {
      times.add(`${hhmm(slot.startTime)} – ${hhmm(slot.endTime)}`);
    }
    return [...times].sort();
  }, [slots]);

  const cellFor = (day: number, time: string) =>
    slots.filter((s) => s.dayOfWeek === day && `${hhmm(s.startTime)} – ${hhmm(s.endTime)}` === time);

  async function handleImport(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const input = e.currentTarget.elements.namedItem('csv') as HTMLInputElement | null;
    const file = input?.files?.[0];
    if (!file) return;
    setImporting(true);
    setImportMsg('');
    setImportError('');
    try {
      const result = await api.uploadTimetableCsv(file);
      const success = result?.success !== false;
      const summary = typeof result?.message === 'string' ? result.message : JSON.stringify(result);
      if (success) {
        setImportMsg(`Timetable import finished: ${summary}`);
        load();
      } else {
        setImportError(`Import rejected: ${summary}`);
      }
    } catch (reason) {
      setImportError(reason instanceof Error ? reason.message : 'Timetable import failed.');
    } finally {
      setImporting(false);
      setTimeout(() => { setImportMsg(''); setImportError(''); }, 8000);
    }
  }

  return (
    <PageLayout
      title="Weekly Timetable &amp; Schedule"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Timetable' }]}
      actions={
        <div style={{ display: 'flex', gap: 10 }}>
          <a
            href={`${API}/api/timetable/template`}
            download="timetable-template.csv"
            className="button-secondary cs-button"
            title="Download CSV Template for Bulk Import"
          >
            <DownloadIcon size={16} />
            <span>Download CSV Template</span>
          </a>
          <Link href="/app/today" className="button-primary cs-button">
            <TimetableIcon size={16} />
            <span>Today’s Periods</span>
          </Link>
        </div>
      }
    >
      <div className="section-card" style={{ marginBottom: 24 }}>
        <div className="section-head">
          <div>
            <span className="eyebrow">Academic Schedule &bull; Feature D17</span>
            <h2>Weekly Lecture Grid</h2>
            <p className="hint">
              Faculties can only capture attendance during or within 15 minutes of scheduled timetable windows. Captures outside windows are logged as late captures.
            </p>
          </div>
          <span className="badge badge-green">{slots.length} scheduled slot{slots.length === 1 ? '' : 's'}</span>
        </div>

        <RouteState loading={loading} error={error} empty={!loading && slots.length === 0} emptyMessage="No timetable slots yet. Import a CSV schedule below or ask your administrator to publish the term timetable.">
          <div className="table-wrap" style={{ marginTop: 20 }}>
            <table style={{ borderCollapse: 'separate', borderSpacing: 6 }}>
              <thead>
                <tr>
                  <th style={{ width: 140 }}>Period Time</th>
                  {DAY_NAMES.slice(1, 6).map((d) => (
                    <th key={d} style={{ textAlign: 'center' }}>{d}</th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {timeRows.map((time) => (
                  <tr key={time}>
                    <td style={{ fontWeight: 700, fontSize: 12.5, fontFamily: 'monospace' }}>
                      <div>{time}</div>
                    </td>
                    {DAY_NAMES.slice(1, 6).map((_, idx) => {
                      const day = idx + 1;
                      const cell = cellFor(day, time);
                      return (
                        <td key={day} style={{ padding: 6, verticalAlign: 'top' }}>
                          {cell.length === 0 ? (
                            <div style={{ minHeight: 70, borderRadius: 8, border: '1px dashed var(--line)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                              <span style={{ fontSize: 11, color: 'var(--text-muted)' }}>Free</span>
                            </div>
                          ) : (
                            cell.map((slot) => (
                              <div
                                key={slot.id}
                                style={{
                                  padding: '10px 12px',
                                  borderRadius: 8,
                                  border: '1px solid var(--line)',
                                  backgroundColor: 'var(--surface-raised)',
                                  marginBottom: 6,
                                }}
                              >
                                <div style={{ fontWeight: 700, fontSize: 13, color: 'var(--text)' }}>
                                  {slot.subjectCode ?? '—'}
                                </div>
                                <div style={{ fontSize: 11.5, color: 'var(--text-muted)' }}>
                                  {slot.subjectName ?? ''}
                                </div>
                                <div style={{ fontSize: 11, fontWeight: 600, color: 'var(--lagoon-600)', marginTop: 4 }}>
                                  {slot.sectionName ?? '—'} &bull; {slot.roomName ?? '—'}
                                </div>
                                {slot.teacherUsername && (
                                  <div style={{ fontSize: 11, color: 'var(--text-muted)', marginTop: 2 }}>
                                    {slot.teacherName ?? slot.teacherUsername}
                                  </div>
                                )}
                              </div>
                            ))
                          )}
                        </td>
                      );
                    })}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </RouteState>
      </div>

      {importMsg && (
        <div className="alert alert-info" style={{ marginBottom: 20 }}>
          {importMsg}
        </div>
      )}
      {importError && (
        <div className="alert alert-danger" style={{ marginBottom: 20 }} role="alert">
          {importError}
        </div>
      )}

      {/* CSV Bulk Import Form */}
      <div className="section-card">
        <div className="section-head">
          <div>
            <span className="eyebrow">Batch Timetable Management</span>
            <h2>Import Timetable via CSV</h2>
            <p className="hint">
              Columns required: <code>day_of_week, start_time, end_time, subject_code, section_name, teacher_username, room_name</code>
            </p>
          </div>
          <a
            href={`${API}/api/timetable/template`}
            download="timetable-template.csv"
            style={{ fontSize: 13, fontWeight: 700, color: 'var(--lagoon-600)', textDecoration: 'none' }}
          >
            Download CSV Template
          </a>
        </div>

        <form onSubmit={handleImport} style={{ marginTop: 16, display: 'flex', gap: 12, alignItems: 'flex-end', flexWrap: 'wrap' }}>
          <label style={{ flex: 1, minWidth: 260 }}>
            <span style={{ display: 'block', fontSize: 13, fontWeight: 700, marginBottom: 6 }}>Choose CSV File</span>
            <input name="csv" type="file" accept=".csv" required style={{ width: '100%', padding: '8px 12px', borderRadius: 8, border: '1px solid var(--line)', background: 'var(--surface)' }} />
          </label>
          <button type="submit" className="button-primary cs-button" disabled={importing}>
            {importing ? <span className="spinner" /> : <TimetableIcon size={16} />}
            <span>{importing ? 'Processing CSV...' : 'Import Timetable Schedule'}</span>
          </button>
        </form>
      </div>
    </PageLayout>
  );
}
