'use client';

import { FormEvent, useCallback, useEffect, useState } from 'react';
import { PageLayout } from '@/components/PageLayout';
import { useApp } from '@/components/AppContext';
import { api, type PortalParentStudent, type PortalStudentProfile, type TimetableSession } from '@/lib/api';

type Tab = 'overview' | 'attendance' | 'timetable' | 'disputes' | 'leaves';
type Row = Record<string, unknown>;

const TABS: { id: Tab; label: string }[] = [
  { id: 'overview', label: 'Overview' }, { id: 'attendance', label: 'Attendance' },
  { id: 'timetable', label: 'Timetable' }, { id: 'disputes', label: 'Disputes' }, { id: 'leaves', label: 'Leaves' },
];

export function PortalDashboard() {
  const { user } = useApp();
  const isParent = user.role === 'PARENT';
  const [tab, setTab] = useState<Tab>('overview');
  const [profile, setProfile] = useState<PortalStudentProfile | null>(null);
  const [summary, setSummary] = useState<Row | PortalParentStudent | null>(null);
  const [attendance, setAttendance] = useState<Row[]>([]);
  const [timetable, setTimetable] = useState<TimetableSession[]>([]);
  const [disputes, setDisputes] = useState<Row[]>([]);
  const [leaves, setLeaves] = useState<Row[]>([]);
  const [children, setChildren] = useState<PortalParentStudent[]>([]);
  const [selectedChild, setSelectedChild] = useState<number | null>(null);
  const [alerts, setAlerts] = useState<Row[]>([]);
  const [claimSlug, setClaimSlug] = useState('');
  const [claimRoll, setClaimRoll] = useState('');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);

  const loadParent = useCallback(async () => {
    const linked = await api.getPortalParentStudents();
    setChildren(linked);
    if (linked.length) {
      const selected = linked.find((child) => child.studentId === selectedChild) ?? linked[0];
      setSelectedChild(selected.studentId);
      const [childSummary, childAlerts] = await Promise.all([
        api.getPortalParentSummary(selected.studentId),
        api.getPortalParentAlerts(selected.studentId),
      ]);
      setSummary(childSummary);
      setAlerts(childAlerts);
    } else {
      setSummary(null);
      setAlerts([]);
    }
  }, [selectedChild]);

  const loadStudent = useCallback(async () => {
    const results = await Promise.allSettled([
      api.getPortalStudentProfile(), api.getPortalStudentSummary(), api.getPortalStudentAttendance(),
      api.getPortalStudentTimetable(), api.getPortalStudentDisputes(), api.getPortalStudentLeaves(),
    ] as const);
    if (results[0].status === 'fulfilled') setProfile(results[0].value);
    if (results[1].status === 'fulfilled') setSummary(results[1].value);
    if (results[2].status === 'fulfilled') setAttendance(results[2].value);
    if (results[3].status === 'fulfilled') setTimetable(results[3].value);
    if (results[4].status === 'fulfilled') setDisputes(results[4].value);
    if (results[5].status === 'fulfilled') setLeaves(results[5].value);
    const firstError = results.find((result) => result.status === 'rejected');
    if (firstError?.status === 'rejected') {
      setError(firstError.reason instanceof Error ? firstError.reason.message : 'Student portal data is unavailable.');
    }
  }, []);

  useEffect(() => {
    if (!['STUDENT', 'PARENT'].includes(user.role)) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError('');
    (isParent ? loadParent() : loadStudent())
      .catch((reason: unknown) => setError(reason instanceof Error ? reason.message : 'Unable to load portal data.'))
      .finally(() => setLoading(false));
  }, [isParent, loadParent, loadStudent, user.role]);

  async function submitClaim(event: FormEvent) {
    event.preventDefault();
    setError(''); setNotice(''); setBusy(true);
    try {
      await api.requestPortalStudentClaim(claimSlug.trim(), claimRoll.trim());
      setNotice('Your claim is pending institution administrator approval.');
      setClaimRoll('');
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to submit the claim.');
    } finally { setBusy(false); }
  }

  async function raiseDispute(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    setError(''); setNotice(''); setBusy(true);
    try {
      await api.createPortalStudentDispute(Number(data.get('sessionId')), String(data.get('reason') ?? ''));
      setNotice('Dispute submitted for review.');
      setDisputes(await api.getPortalStudentDisputes());
      form.reset();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to submit dispute.');
    } finally { setBusy(false); }
  }

  async function submitLeave(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    setError(''); setNotice(''); setBusy(true);
    try {
      await api.createPortalStudentLeave({
        leaveType: String(data.get('leaveType')), fromDate: String(data.get('fromDate')),
        toDate: String(data.get('toDate')), reason: String(data.get('reason') ?? ''),
      });
      setNotice('Leave request submitted.');
      setLeaves(await api.getPortalStudentLeaves());
      form.reset();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to submit leave request.');
    } finally { setBusy(false); }
  }

  async function selectChild(studentId: number) {
    setSelectedChild(studentId); setError('');
    try {
      const [childSummary, childAlerts] = await Promise.all([
        api.getPortalParentSummary(studentId), api.getPortalParentAlerts(studentId),
      ]);
      setSummary(childSummary); setAlerts(childAlerts);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to load this linked student.');
    }
  }

  const displayName = profile ? `${profile.firstName} ${profile.lastName}`.trim() : user.fullName;
  const summaryObject = summary as Row | null;
  const percentage = summaryObject?.overallPercentage;

  return (
    <PageLayout title="Student and parent portal" crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Portal' }]}>
      {error && <div className="cs-banner cs-banner-error" role="alert" style={{ marginBottom: 16 }}>{error}</div>}
      {notice && <div className="cs-banner cs-banner-success" role="status" style={{ marginBottom: 16 }}>{notice}</div>}
      {loading ? <div className="empty-state" role="status">Loading your portal…</div> : null}
      {!loading && !['STUDENT', 'PARENT'].includes(user.role) && (
        <section className="section-card"><h2>Portal account required</h2>
          <p>Sign in with a linked student or parent account. Institution administrators can invite student and parent accounts.</p>
        </section>
      )}
      {!loading && user.role === 'STUDENT' && (
        <>
          <section className="section-card">
            <div className="section-head"><div><span className="eyebrow">Student</span><h2>{displayName}</h2></div>
              {profile && <span className="badge badge-blue">{profile.rollNumber}</span>}</div>
            <div className="inner-tabs" role="tablist" aria-label="Student portal sections">
              {TABS.map((item) => <button key={item.id} type="button" className={`inner-tab ${tab === item.id ? 'active' : ''}`}
                role="tab" aria-selected={tab === item.id} onClick={() => setTab(item.id)}>{item.label}</button>)}
            </div>
            {tab === 'overview' && <div className="stats-grid">
              <Stat label="Attendance" value={percentage == null ? '—' : `${percentage}%`} />
              <Stat label="Sessions" value={String(summaryObject?.overallTotal ?? 0)} />
              <Stat label="Present" value={String(summaryObject?.overallPresent ?? 0)} />
            </div>}
            {tab === 'attendance' && <DataTable rows={attendance} columns={['date', 'subjectName', 'status']} />}
            {tab === 'timetable' && <DataTable rows={timetable as unknown as Row[]} columns={['date', 'startTime', 'endTime', 'subjectCode', 'roomName', 'status']} />}
            {tab === 'disputes' && <>
              <DataTable rows={disputes} columns={['id', 'recordId', 'reason', 'status', 'createdAt']} />
              <form onSubmit={raiseDispute} className="portal-form">
                <h3>Raise an attendance dispute</h3>
                <label>Session ID<input name="sessionId" type="number" min="1" required /></label>
                <label>Reason<textarea name="reason" maxLength={2000} required /></label>
                <button className="cs-button button-primary" type="submit" disabled={busy}>Submit dispute</button>
              </form>
            </>}
            {tab === 'leaves' && <>
              <DataTable rows={leaves} columns={['leaveType', 'fromDate', 'toDate', 'status', 'reason']} />
              <form onSubmit={submitLeave} className="portal-form">
                <h3>Request leave</h3>
                <label>Type<select name="leaveType"><option value="MEDICAL">Medical</option><option value="DUTY_OD">Duty / OD</option></select></label>
                <label>From<input name="fromDate" type="date" required /></label>
                <label>To<input name="toDate" type="date" required /></label>
                <label>Reason<textarea name="reason" maxLength={2000} required /></label>
                <button className="cs-button button-primary" type="submit" disabled={busy}>Submit request</button>
              </form>
            </>}
          </section>
          {!profile && <section className="section-card" style={{ marginTop: 16 }}>
            <h2>Claim your student record</h2>
            <p>Submit your institution and roll number. An administrator must approve the link before student data is available.</p>
            <form onSubmit={submitClaim} className="portal-form">
              <label>Institution slug<input value={claimSlug} onChange={(event) => setClaimSlug(event.target.value)} required /></label>
              <label>Roll number<input value={claimRoll} onChange={(event) => setClaimRoll(event.target.value)} required /></label>
              <button className="cs-button button-primary" type="submit" disabled={busy}>Request link</button>
            </form>
          </section>}
        </>
      )}
      {!loading && isParent && (
        <section className="section-card">
          <div className="section-head"><div><span className="eyebrow">Parent access</span><h2>Linked students</h2></div></div>
          {!children.length ? <p>No student records are linked to this account yet. Contact the institution administrator.</p> : <>
            <div className="student-grid">
              {children.map((child) => <button key={child.studentId} type="button"
                className="student-card portal-child" aria-pressed={selectedChild === child.studentId}
                onClick={() => selectChild(child.studentId)}>
                <strong>{child.studentName}</strong><span>Roll {child.rollNumber}</span>
                <span>Attendance {child.overallPercentage}% ({child.overallPresent}/{child.overallTotal})</span>
              </button>)}
            </div>
            {summary && <div className="section-card" style={{ marginTop: 20 }}>
              <h3>Attendance summary</h3>
              <p>{String((summary as Row).studentName)} · {String((summary as Row).overallPercentage)}%</p>
              <h3>Attendance alerts</h3>
              {alerts.length ? <ul>{alerts.map((alert, index) => <li key={`${alert.type}-${index}`}>{String(alert.message)}</li>)}</ul>
                : <p>No attendance alerts for this student.</p>}
            </div>}
          </>}
        </section>
      )}
    </PageLayout>
  );
}

function Stat({ label, value }: { label: string; value: string }) {
  return <div className="stat-card blue"><div className="stat-value">{value}</div><div className="stat-label">{label}</div></div>;
}

function DataTable({ rows, columns }: { rows: Row[]; columns: string[] }) {
  if (!rows.length) return <p className="hint">No records to show.</p>;
  return <div className="table-wrap"><table><thead><tr>{columns.map((column) =>
    <th key={column} scope="col">{column.replace(/[A-Z]/g, (letter) => ` ${letter}`).replace(/^./, (letter) => letter.toUpperCase())}</th>)}</tr></thead>
    <tbody>{rows.map((row, index) => <tr key={String(row.id ?? row.recordId ?? index)}>
      {columns.map((column) => <td key={column}>{String(row[column] ?? '—')}</td>)}
    </tr>)}</tbody></table></div>;
}
