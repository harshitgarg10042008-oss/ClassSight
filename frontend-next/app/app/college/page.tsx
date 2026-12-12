'use client';

import React, { useCallback, useEffect, useRef, useState } from 'react';
import { PageLayout } from '@/components/PageLayout';
import { api } from '@/lib/api';

type Tab = 'roster' | 'import' | 'on-duty' | 'warnings' | 'settings';

async function j<T = any>(path: string, opts: RequestInit = {}): Promise<T> {
  const res = await api.rawFetch(path, opts);
  const text = await res.text();
  let body: any = null;
  try { body = text ? JSON.parse(text) : null; } catch { body = text; }
  if (!res.ok) {
    const msg = body?.message || body?.error || `Request failed (${res.status})`;
    throw new Error(typeof msg === 'string' ? msg : JSON.stringify(msg));
  }
  return body as T;
}

const post = (path: string, payload: unknown) =>
  j(path, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload) });

export default function CollegeOpsPage() {
  const [tab, setTab] = useState<Tab>('roster');
  return (
    <PageLayout
      title="College operations"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'College operations' }]}
      isSampleData={false}
    >
      <div className="inner-tabs" role="tablist" aria-label="College operations sections">
        {(['roster', 'import', 'on-duty', 'warnings', 'settings'] as Tab[]).map((t) => (
          <button key={t} role="tab" aria-selected={tab === t} className={`inner-tab ${tab === t ? 'active' : ''}`} onClick={() => setTab(t)}>
            {t === 'on-duty' ? 'On-duty' : t[0].toUpperCase() + t.slice(1)}
          </button>
        ))}
      </div>
      {tab === 'roster' && <RosterPanel />}
      {tab === 'import' && <ImportPanel />}
      {tab === 'on-duty' && <OnDutyPanel />}
      {tab === 'warnings' && <WarningsPanel />}
      {tab === 'settings' && <SettingsPanel />}
    </PageLayout>
  );
}

/* ── Roster ─────────────────────────────────────────────────────────────── */

function RosterPanel() {
  const [sections, setSections] = useState<any[]>([]);
  const [sectionId, setSectionId] = useState('');
  const [entries, setEntries] = useState<any[]>([]);
  const [students, setStudents] = useState<any[]>([]);
  const [studentId, setStudentId] = useState('');
  const [entryType, setEntryType] = useState('REGULAR');
  const [labBatch, setLabBatch] = useState('');
  const [teacherId, setTeacherId] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    j<any[]>('/admin/class-sections').then(setSections).catch(() => setSections([]));
    j<any[]>('/admin/students').then(setStudents).catch(() => setStudents([]));
  }, []);

  const load = useCallback(async (id: string) => {
    if (!id) { setEntries([]); return; }
    try { setEntries(await j(`/api/classes/${id}/roster`)); setError(null); }
    catch (e) { setError(e instanceof Error ? e.message : 'Could not load roster'); }
  }, []);

  const act = async (fn: () => Promise<unknown>, ok: string) => {
    setError(null); setNotice(null);
    try { await fn(); setNotice(ok); await load(sectionId); }
    catch (e) { setError(e instanceof Error ? e.message : 'Action failed'); }
  };

  return (
    <section className="section-card">
      <h2>Class roster</h2>
      <p className="page-subtitle">Visiting students and lab batches per class. Recognition only searches this lecture's roster.</p>
      <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'end', marginBottom: 12 }}>
        <label>Class section
          <select value={sectionId} onChange={(e) => { setSectionId(e.target.value); void load(e.target.value); }} style={{ display: 'block', marginTop: 4 }}>
            <option value="">Select…</option>
            {sections.map((s) => <option key={s.id} value={s.id}>{s.name ?? `Section ${s.id}`}</option>)}
          </select>
        </label>
        {sectionId && (
          <>
            <label>Student
              <select value={studentId} onChange={(e) => setStudentId(e.target.value)} style={{ display: 'block', marginTop: 4 }}>
                <option value="">Select…</option>
                {students.map((s) => <option key={s.id} value={s.id}>{s.name ?? s.rollNumber} ({s.rollNumber})</option>)}
              </select>
            </label>
            <label>Type
              <select value={entryType} onChange={(e) => setEntryType(e.target.value)} style={{ display: 'block', marginTop: 4 }}>
                <option value="REGULAR">Regular</option>
                <option value="VISITING">Visiting</option>
                <option value="LAB_BATCH">Lab batch</option>
              </select>
            </label>
            {entryType === 'LAB_BATCH' && (
              <label>Lab batch
                <input value={labBatch} onChange={(e) => setLabBatch(e.target.value)} placeholder="e.g. LAB-A" style={{ display: 'block', marginTop: 4 }} />
              </label>
            )}
            <button className="btn btn-primary" disabled={!studentId} onClick={() => act(() => post(`/api/classes/${sectionId}/roster`, { studentId: Number(studentId), entryType, labBatch: labBatch || null }), 'Student added to roster.')}>Add to roster</button>
          </>
        )}
      </div>
      {sectionId && (
        <div style={{ display: 'flex', gap: 8, alignItems: 'end', marginBottom: 12 }}>
          <label>Class teacher user ID
            <input value={teacherId} onChange={(e) => setTeacherId(e.target.value)} inputMode="numeric" placeholder="user id" style={{ display: 'block', marginTop: 4 }} />
          </label>
          <button className="btn btn-secondary" disabled={!teacherId} onClick={() => act(() => j(`/api/classes/${sectionId}/class-teacher`, { method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ teacherId: Number(teacherId) }) }), 'Class teacher assigned.')}>Assign class teacher</button>
        </div>
      )}
      {error && <p role="alert" className="form-error">{error}</p>}
      {notice && <p role="status" className="alert-success">{notice}</p>}
      {entries.length > 0 && (
        <table className="data-table">
          <thead><tr><th>Student</th><th>Type</th><th>Lab batch</th><th>Active</th><th /></tr></thead>
          <tbody>
            {entries.map((e) => (
              <tr key={e.id ?? `${e.student?.id}`}>
                <td>{e.student?.name ?? e.student?.rollNumber ?? `#${e.student?.id ?? e.studentId}`}</td>
                <td>{e.entryType}</td>
                <td>{e.labBatch ?? '—'}</td>
                <td>{e.active ? 'Yes' : 'No'}</td>
                <td><button className="btn btn-secondary btn-sm" onClick={() => act(() => j(`/api/classes/${sectionId}/roster/${e.student?.id ?? e.studentId}`, { method: 'DELETE' }), 'Removed from roster.')}>Remove</button></td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {sectionId && entries.length === 0 && <p className="hint">No roster entries for this section yet.</p>}
    </section>
  );
}

/* ── Bulk import ────────────────────────────────────────────────────────── */

function ImportPanel() {
  const [file, setFile] = useState<File | null>(null);
  const [preview, setPreview] = useState<any>(null);
  const [batches, setBatches] = useState<any[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const fileRef = useRef<HTMLInputElement>(null);

  const loadBatches = useCallback(() => {
    j<any[]>('/api/students/import/batches').then(setBatches).catch(() => setBatches([]));
  }, []);
  useEffect(loadBatches, [loadBatches]);

  const upload = async (mode: 'preview' | 'commit') => {
    if (!file) return;
    setError(null); setNotice(null);
    const fd = new FormData();
    fd.append('file', file);
    try {
      const res = await api.rawFetch(`/api/students/import/${mode}`, { method: 'POST', body: fd });
      const body = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(body?.error || body?.message || `Import ${mode} failed (${res.status})`);
      if (mode === 'preview') setPreview(body);
      else { setNotice(`Imported batch #${body.id} with ${body.rowCount} row(s). Consent is never marked automatically.`); setPreview(null); loadBatches(); }
    } catch (e) { setError(e instanceof Error ? e.message : 'Import failed'); }
  };

  return (
    <section className="section-card">
      <h2>Bulk student import</h2>
      <p className="page-subtitle">
        CSV or Excel with columns: roll no, name, email, branch, year, section, lab batch, student phone, parent name, parent phone.
        Preview shows row errors and duplicates; import never marks consent automatically.
      </p>
      <div style={{ display: 'flex', gap: 8, alignItems: 'center', marginBottom: 12, flexWrap: 'wrap' }}>
        <input ref={fileRef} type="file" accept=".csv,.xlsx,.xls" onChange={(e) => { setFile(e.target.files?.[0] ?? null); setPreview(null); }} />
        <button className="btn btn-secondary" disabled={!file} onClick={() => upload('preview')}>Preview</button>
        <button className="btn btn-primary" disabled={!file} onClick={() => upload('commit')}>Import</button>
      </div>
      {error && <p role="alert" className="form-error">{error}</p>}
      {notice && <p role="status" className="alert-success">{notice}</p>}
      {preview && (
        <div>
          <p>{preview.totalRows} rows, {preview.errorRows} with errors.</p>
          <table className="data-table">
            <thead><tr><th>Row</th><th>Roll no</th><th>Name</th><th>Errors</th><th>Warnings</th></tr></thead>
            <tbody>
              {(preview.rows ?? []).map((r: any, i: number) => (
                <tr key={i}>
                  <td>{r.rowNumber ?? i + 1}</td>
                  <td>{r.rollNumber}</td>
                  <td>{r.name}</td>
                  <td>{(r.errors ?? []).join('; ') || '—'}</td>
                  <td>{(r.warnings ?? []).join('; ') || '—'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {batches.length > 0 && (
        <div style={{ marginTop: 16 }}>
          <h3>Import batches</h3>
          <table className="data-table">
            <thead><tr><th>Batch</th><th>File</th><th>Rows</th><th>Status</th><th>Created</th><th /></tr></thead>
            <tbody>
              {batches.map((b) => (
                <tr key={b.id}>
                  <td>#{b.id}</td>
                  <td>{b.filename}</td>
                  <td>{b.rowCount}</td>
                  <td>{b.status}{b.undoneAt ? ` (undone ${String(b.undoneAt).slice(0, 10)})` : ''}</td>
                  <td>{String(b.createdAt).slice(0, 10)}</td>
                  <td>{b.status === 'COMMITTED' && !b.undoneAt && (
                    <button className="btn btn-secondary btn-sm" onClick={async () => {
                      setError(null); setNotice(null);
                      try { await post(`/api/students/import/${b.id}/undo`, {}); setNotice(`Batch #${b.id} undone.`); loadBatches(); }
                      catch (e) { setError(e instanceof Error ? e.message : 'Undo failed'); }
                    }}>Undo</button>
                  )}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}

/* ── On-duty ────────────────────────────────────────────────────────────── */

function OnDutyPanel() {
  const [events, setEvents] = useState<any[]>([]);
  const [title, setTitle] = useState('');
  const [date, setDate] = useState(new Date().toISOString().slice(0, 10));
  const [wholeDay, setWholeDay] = useState(true);
  const [quotas, setQuotas] = useState('');
  const [detail, setDetail] = useState<any>(null);
  const [studentId, setStudentId] = useState('');
  const [teacherId, setTeacherId] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [planLocked, setPlanLocked] = useState(false);

  const load = useCallback(async () => {
    try { setEvents(await j('/api/on-duty/events')); setPlanLocked(false); setError(null); }
    catch (e) {
      const msg = e instanceof Error ? e.message : '';
      if (/plan|feature|403|upgrade/i.test(msg)) setPlanLocked(true);
      setError(msg || 'Could not load on-duty events');
    }
  }, []);
  useEffect(() => { void load(); }, [load]);

  const act = async (fn: () => Promise<unknown>, ok: string) => {
    setError(null); setNotice(null);
    try { await fn(); setNotice(ok); await load(); if (detail) setDetail(await j(`/api/on-duty/events/${detail.event?.id ?? detail.id}`)); }
    catch (e) { setError(e instanceof Error ? e.message : 'Action failed'); }
  };

  if (planLocked) {
    return (
      <section className="section-card">
        <h2>On-duty</h2>
        <p className="hint">On-duty events are a Pro plan feature. <a href="/app/admin/plan">See plan and usage</a> or upgrade to enable them.</p>
      </section>
    );
  }

  return (
    <section className="section-card">
      <h2>On-duty events</h2>
      <p className="page-subtitle">HOD creates an event and gives each teacher a quota. A student cannot be picked twice; teachers cannot cross quota. No approval step — the HOD can view and remove names.</p>
      <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap', alignItems: 'end', marginBottom: 12 }}>
        <label>Title<input value={title} onChange={(e) => setTitle(e.target.value)} placeholder="e.g. Convocation duty" style={{ display: 'block', marginTop: 4 }} /></label>
        <label>Date<input type="date" value={date} onChange={(e) => setDate(e.target.value)} style={{ display: 'block', marginTop: 4 }} /></label>
        <label><input type="checkbox" checked={wholeDay} onChange={(e) => setWholeDay(e.target.checked)} /> Whole day</label>
        <label>Teacher quotas (teacherId:quota, comma separated)<input value={quotas} onChange={(e) => setQuotas(e.target.value)} placeholder="12:3, 15:2" style={{ display: 'block', marginTop: 4 }} /></label>
        <button className="btn btn-primary" disabled={!title} onClick={() => act(() => post('/api/on-duty/events', {
          title, eventDate: date, wholeDay,
          teacherQuotas: Object.fromEntries(quotas.split(',').map((p) => p.split(':').map((s) => s.trim())).filter((p) => p.length === 2 && p[0] && p[1]).map(([k, v]) => [Number(k), Number(v)])),
        }), 'On-duty event created.')}>Create event</button>
      </div>
      {error && <p role="alert" className="form-error">{error}</p>}
      {notice && <p role="status" className="alert-success">{notice}</p>}
      {events.length > 0 && (
        <table className="data-table">
          <thead><tr><th>Title</th><th>Date</th><th>Whole day</th><th>State</th><th /></tr></thead>
          <tbody>
            {events.map((ev) => (
              <tr key={ev.id}>
                <td>{ev.title}</td>
                <td>{String(ev.eventDate).slice(0, 10)}</td>
                <td>{ev.wholeDay ? 'Yes' : 'Selected lectures'}</td>
                <td>{ev.removedAt ? 'Removed' : 'Active'}</td>
                <td style={{ display: 'flex', gap: 6 }}>
                  <button className="btn btn-secondary btn-sm" onClick={async () => { try { setDetail(await j(`/api/on-duty/events/${ev.id}`)); } catch (e) { setError(e instanceof Error ? e.message : 'Could not load event'); } }}>Details</button>
                  {!ev.removedAt && <button className="btn btn-secondary btn-sm" onClick={() => act(() => j(`/api/on-duty/events/${ev.id}`, { method: 'DELETE' }), 'Event removed.')}>Remove</button>}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {events.length === 0 && <p className="hint">No on-duty events yet.</p>}
      {detail && (
        <div style={{ marginTop: 16, borderTop: '1px solid var(--line)', paddingTop: 12 }}>
          <h3>{detail.event?.title ?? detail.title} — selections</h3>
          <div style={{ display: 'flex', gap: 8, alignItems: 'end', marginBottom: 8, flexWrap: 'wrap' }}>
            <label>Student ID<input value={studentId} onChange={(e) => setStudentId(e.target.value)} inputMode="numeric" style={{ display: 'block', marginTop: 4 }} /></label>
            <label>Teacher ID (quota holder)<input value={teacherId} onChange={(e) => setTeacherId(e.target.value)} inputMode="numeric" style={{ display: 'block', marginTop: 4 }} /></label>
            <button className="btn btn-primary btn-sm" disabled={!studentId} onClick={() => act(() => post(`/api/on-duty/events/${detail.event?.id ?? detail.id}/selections`, { studentId: Number(studentId), teacherId: teacherId ? Number(teacherId) : null }), 'Student marked on-duty.')}>Pick student</button>
          </div>
          <table className="data-table">
            <thead><tr><th>Student</th><th>Teacher</th><th>Quota</th><th /></tr></thead>
            <tbody>
              {(detail.selections ?? []).map((s: any) => (
                <tr key={s.id}>
                  <td>{s.student?.name ?? s.student?.rollNumber ?? `#${s.student?.id ?? s.studentId}`}</td>
                  <td>{s.teacher?.username ?? s.teacher?.fullName ?? (s.teacherId ? `#${s.teacherId}` : '—')}</td>
                  <td>{s.quotaLimit}</td>
                  <td><button className="btn btn-secondary btn-sm" onClick={() => act(() => j(`/api/on-duty/selections/${s.id}`, { method: 'DELETE' }), 'Selection removed.')}>Remove</button></td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}

/* ── Photo warnings ─────────────────────────────────────────────────────── */

function WarningsPanel() {
  const [warnings, setWarnings] = useState<any[]>([]);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(() => {
    j<any[]>('/api/capture-warnings').then(setWarnings).catch((e) => setError(e instanceof Error ? e.message : 'Could not load warnings'));
  }, []);
  useEffect(load, [load]);

  return (
    <section className="section-card">
      <h2>Capture photo warnings</h2>
      <p className="page-subtitle">Photos that look old, have no capture time, or whose file hash was used before. Warnings never block capture; they are recorded here for the HOD.</p>
      {error && <p role="alert" className="form-error">{error}</p>}
      {warnings.length > 0 ? (
        <table className="data-table">
          <thead><tr><th>Session</th><th>Reason</th><th>Capture time</th><th>Lecture time</th><th>Hash</th><th>State</th><th /></tr></thead>
          <tbody>
            {warnings.map((w) => (
              <tr key={w.id}>
                <td>#{w.attendanceSessionId}</td>
                <td>{w.warningReason}</td>
                <td>{w.captureTime ? String(w.captureTime).slice(0, 16).replace('T', ' ') : '—'}</td>
                <td>{w.lectureTime ? String(w.lectureTime).slice(0, 16).replace('T', ' ') : '—'}</td>
                <td><code>{w.fileSha256 ? `${String(w.fileSha256).slice(0, 12)}…` : '—'}</code></td>
                <td>{w.acknowledged ? 'Acknowledged' : 'Open'}</td>
                <td>{!w.acknowledged && <button className="btn btn-secondary btn-sm" onClick={async () => { try { await post(`/api/capture-warnings/${w.id}/acknowledge`, {}); load(); } catch (e) { setError(e instanceof Error ? e.message : 'Failed'); } }}>Acknowledge</button>}</td>
              </tr>
            ))}
          </tbody>
        </table>
      ) : <p className="hint">No photo warnings recorded.</p>}
    </section>
  );
}

/* ── Settings ───────────────────────────────────────────────────────────── */

function SettingsPanel() {
  const [lectures, setLectures] = useState('8');
  const [warning, setWarning] = useState('65');
  const [onDutyPresent, setOnDutyPresent] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  useEffect(() => {
    j<any>('/api/institution/settings').then((s) => {
      setLectures(String(s.lecturesPerDay ?? 8));
      setWarning(String(s.attendanceWarningPercent ?? 65));
      setOnDutyPresent(s.onDutyAsPresent !== false);
    }).catch(() => {});
  }, []);

  return (
    <section className="section-card">
      <h2>Institution settings</h2>
      <div style={{ display: 'flex', gap: 16, flexWrap: 'wrap', alignItems: 'end' }}>
        <label>Lectures per day<input type="number" min={1} max={16} value={lectures} onChange={(e) => setLectures(e.target.value)} style={{ display: 'block', marginTop: 4 }} /></label>
        <label>Attendance warning %<input type="number" min={1} max={100} value={warning} onChange={(e) => setWarning(e.target.value)} style={{ display: 'block', marginTop: 4 }} /></label>
        <label><input type="checkbox" checked={onDutyPresent} onChange={(e) => setOnDutyPresent(e.target.checked)} /> Count on-duty as present in ERP export</label>
        <button className="btn btn-primary" onClick={async () => {
          setError(null); setNotice(null);
          try {
            await j('/api/institution/settings', { method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ lecturesPerDay: Number(lectures), attendanceWarningPercent: Number(warning), onDutyAsPresent: onDutyPresent }) });
            setNotice('Settings saved.');
          } catch (e) { setError(e instanceof Error ? e.message : 'Save failed'); }
        }}>Save</button>
      </div>
      {error && <p role="alert" className="form-error">{error}</p>}
      {notice && <p role="status" className="alert-success">{notice}</p>}
    </section>
  );
}
