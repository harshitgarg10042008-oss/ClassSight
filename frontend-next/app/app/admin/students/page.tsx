'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { PageLayout } from '@/components/PageLayout';
import { RouteState } from '@/components/RouteState';
import { HoldToConfirmButton } from '@/components/ui/MotionPrimitives';
import { api, type AdminStudent } from '@/lib/api';

function isUnder18(dateOfBirth?: string | null): boolean {
  if (!dateOfBirth) return false;
  const dob = new Date(dateOfBirth);
  if (Number.isNaN(dob.getTime())) return false;
  const now = new Date();
  let age = now.getFullYear() - dob.getFullYear();
  const monthDelta = now.getMonth() - dob.getMonth();
  if (monthDelta < 0 || (monthDelta === 0 && now.getDate() < dob.getDate())) age -= 1;
  return age < 18;
}

function consentBadge(student: AdminStudent): { label: string; cls: string } {
  if (student.consentWithdrawnAt) return { label: 'Withdrawn', cls: 'badge-red' };
  if (student.hasActiveConsent === true || (student.consentGiven === true && !student.consentWithdrawnAt)) {
    return { label: 'Active', cls: 'badge-green' };
  }
  if (student.consentGiven === false || student.consentGiven == null) return { label: 'Not recorded', cls: 'badge-amber' };
  return { label: 'Unknown', cls: 'badge-gray' };
}

export default function AdminStudentsPage() {
  const [students, setStudents] = useState<AdminStudent[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [busyId, setBusyId] = useState<number | null>(null);
  // Inline typed-confirm state for the destructive delete action.
  const [deleteTarget, setDeleteTarget] = useState<AdminStudent | null>(null);
  const [deleteTyped, setDeleteTyped] = useState('');
  const [collapsingId, setCollapsingId] = useState<number | null>(null);

  const load = useCallback(() => {
    setLoading(true);
    setError('');
    api.adminListStudents()
      .then((data) => setStudents(Array.isArray(data) ? data : []))
      .catch((err: unknown) => setError(err instanceof Error ? err.message : 'Unable to load students. The endpoint requires an institution admin or HOD role.'))
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => { load(); }, [load]);

  function fail(reason: unknown, fallback: string) {
    setNotice('');
    setError(reason instanceof Error ? reason.message : fallback);
  }

  async function handleWithdraw(student: AdminStudent) {
    if (!window.confirm(
      `Withdraw biometric consent for ${student.name} (${student.rollNumber})? ` +
      'This permanently deletes their face embeddings and stored face photo. Attendance history is kept.'
    )) return;
    setBusyId(student.id);
    setError(''); setNotice('');
    try {
      await api.adminWithdrawStudentConsent(student.id);
      setNotice(`Consent withdrawn for ${student.name}. Face embeddings and photo were deleted.`);
      load();
    } catch (reason) {
      fail(reason, 'Could not withdraw consent.');
    } finally {
      setBusyId(null);
    }
  }

  async function handleGuardianConsent(student: AdminStudent) {
    if (!window.confirm(
      `Record guardian consent for ${student.name} (${student.rollNumber})? ` +
      'This records that a guardian consented on the student\u2019s behalf. It is a record-keeping entry only.'
    )) return;
    setBusyId(student.id);
    setError(''); setNotice('');
    try {
      await api.adminRecordGuardianConsent(student.id);
      setNotice(`Guardian consent recorded for ${student.name}.`);
      load();
    } catch (reason) {
      fail(reason, 'Could not record guardian consent.');
    } finally {
      setBusyId(null);
    }
  }

  async function handleExport(student: AdminStudent) {
    setBusyId(student.id);
    setError(''); setNotice('');
    try {
      await api.adminExportStudent(student.id, student.rollNumber);
      setNotice(`Export downloaded for ${student.name}.`);
    } catch (reason) {
      fail(reason, 'Could not export student data.');
    } finally {
      setBusyId(null);
    }
  }

  function openDelete(student: AdminStudent) {
    setDeleteTarget(student);
    setDeleteTyped('');
    setError(''); setNotice('');
  }

  async function confirmDelete() {
    if (!deleteTarget) return;
    if (deleteTyped.trim() !== deleteTarget.rollNumber) {
      setError(`Type the roll number ${deleteTarget.rollNumber} exactly to confirm deletion.`);
      return;
    }
    setBusyId(deleteTarget.id);
    try {
      const deletedId = deleteTarget.id;
      const deletedName = deleteTarget.name;
      const deletedRoll = deleteTarget.rollNumber;
      await api.adminDeleteStudent(deletedId);
      setNotice(`Student ${deletedName} (${deletedRoll}) was permanently deleted.`);
      setDeleteTarget(null);
      setDeleteTyped('');
      setCollapsingId(deletedId);
      window.setTimeout(() => {
        setCollapsingId(null);
        load();
      }, 200);
    } catch (reason) {
      fail(reason, 'Could not delete the student.');
    } finally {
      setBusyId(null);
    }
  }

  return (
    <PageLayout
      title="Students & privacy"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Administration', href: '/app/admin' }, { label: 'Students' }]}
    >
      <div className="section-card">
        <div className="section-head">
          <div>
            <span className="eyebrow">Data rights (B3)</span>
            <h2>Student privacy actions</h2>
            <p className="hint">
              Consent withdrawal deletes face embeddings and the stored face photo (attendance history is kept).
              Export downloads a ZIP of profile, attendance and consent JSON — never biometric material.
              Delete removes the student and all linked records permanently.
            </p>
          </div>
        </div>

        {error && <div className="cs-banner cs-banner-error" role="alert" style={{ borderRadius: '6px', marginBottom: 16 }}><span>{error}</span></div>}
        {notice && <div className="cs-banner cs-banner-success" role="status" style={{ borderRadius: '6px', marginBottom: 16 }}><span>{notice}</span></div>}

        {deleteTarget && (
          <div className="cs-banner cs-banner-error" role="alert" style={{ borderRadius: '6px', marginBottom: 16 }}>
            <span>
              <strong>Delete {deleteTarget.name} ({deleteTarget.rollNumber})?</strong>{' '}
              This permanently removes the student, attendance records, enrollments, disputes, leaves,
              face embeddings and the stored face photo. This cannot be undone.
              <br />
              Type <code>{deleteTarget.rollNumber}</code> to confirm:{' '}
              <input
                type="text"
                value={deleteTyped}
                onChange={(e) => setDeleteTyped(e.target.value)}
                placeholder={deleteTarget.rollNumber}
                aria-label="Type roll number to confirm deletion"
                style={{ padding: '4px 8px', borderRadius: 6, border: '1px solid var(--line)', margin: '0 6px' }}
                disabled={busyId === deleteTarget.id}
              />
              <HoldToConfirmButton
                variant="danger"
                holdHint="Hold to confirm"
                disabled={busyId === deleteTarget.id}
                onConfirm={confirmDelete}
              >
                {busyId === deleteTarget.id ? 'Deleting…' : 'Delete permanently'}
              </HoldToConfirmButton>
              <button type="button" className="btn-sm btn-secondary" onClick={() => { setDeleteTarget(null); setDeleteTyped(''); }} disabled={busyId === deleteTarget.id}>
                Cancel
              </button>
            </span>
          </div>
        )}

        <RouteState loading={loading} error="" empty={students.length === 0} emptyMessage="No students in this institution.">
          <div className="table-wrap">
            <table>
              <caption className="sr-only">Students with consent and privacy actions</caption>
              <thead>
                <tr>
                  <th scope="col">Roll number</th>
                  <th scope="col">Name</th>
                  <th scope="col">Class</th>
                  <th scope="col">Consent</th>
                  <th scope="col">Guardian consent</th>
                  <th scope="col">Face data</th>
                  <th scope="col">Actions</th>
                </tr>
              </thead>
              <tbody>
                {students.map((student) => {
                  const consent = consentBadge(student);
                  const minor = isUnder18(student.dateOfBirth);
                  const busy = busyId === student.id;
                  return (
                    <tr key={student.id} className={collapsingId === student.id ? 'cs-delete-collapsing' : undefined}>
                      <td style={{ fontWeight: 700, fontFamily: 'monospace' }}>{student.rollNumber}</td>
                      <td>{student.name || `${student.firstName ?? ''} ${student.lastName ?? ''}`.trim()}</td>
                      <td>{student.classSectionName || '—'}</td>
                      <td>
                        <span className={`badge ${consent.cls}`} title={student.consentWithdrawnAt ? `Withdrawn ${student.consentWithdrawnAt}` : student.consentedAt ? `Consented ${student.consentedAt}` : undefined}>
                          {consent.label}
                        </span>
                        {student.consentWithdrawnAt && (
                          <div style={{ fontSize: 12, color: 'var(--text-muted)', marginTop: 2 }}>
                            {new Date(student.consentWithdrawnAt).toLocaleString()}
                          </div>
                        )}
                      </td>
                      <td>
                        {student.guardianConsentRecorded ? (
                          <span className="badge badge-green" title={student.guardianConsentRecordedAt ?? undefined}>
                            Recorded
                          </span>
                        ) : minor ? (
                          <button type="button" className="btn-sm btn-secondary" onClick={() => handleGuardianConsent(student)} disabled={busy}>
                            Record (under 18)
                          </button>
                        ) : (
                          <span style={{ fontSize: 12, color: 'var(--text-muted)' }}>—</span>
                        )}
                      </td>
                      <td>
                        <span className={`badge ${student.faceRegistered ? 'badge-green' : 'badge-amber'}`}>
                          {student.faceRegistered ? `Enrolled (${student.embeddingCount ?? 1})` : 'None'}
                        </span>
                      </td>
                      <td>
                        <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                          {consent.label === 'Active' && (
                            <button type="button" className="btn-sm btn-secondary" onClick={() => handleWithdraw(student)} disabled={busy}>
                              {busy ? 'Working…' : 'Withdraw consent'}
                            </button>
                          )}
                          <button type="button" className="btn-sm btn-secondary" onClick={() => handleExport(student)} disabled={busy}>
                            Export
                          </button>
                          <button type="button" className="btn-sm btn-secondary" onClick={() => openDelete(student)} disabled={busy}>
                            Delete
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </RouteState>
      </div>
    </PageLayout>
  );
}
