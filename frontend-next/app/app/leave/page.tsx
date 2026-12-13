'use client';

import React, { useCallback, useEffect, useState } from 'react';
import Link from 'next/link';
import { PageLayout } from '@/components/PageLayout';
import { RouteState } from '@/components/RouteState';
import { LockedFeature } from '@/components/LockedFeature';
import { api } from '@/lib/api';

type LeaveRow = {
  id: number;
  studentId?: number;
  studentRollNumber?: string;
  leaveType?: string;
  fromDate?: string;
  toDate?: string;
  reason?: string;
  documentUrl?: string | null;
  status?: string;
  approvalStage?: string;
};

export default function LeaveRequestsPage() {
  const [requests, setRequests] = useState<LeaveRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const [busyId, setBusyId] = useState<number | null>(null);

  const load = useCallback(() => {
    setLoading(true);
    setError('');
    api.getStudentLeaves()
      .then((data) => setRequests(Array.isArray(data) ? (data as LeaveRow[]) : []))
      .catch((reason: unknown) => setError(reason instanceof Error ? reason.message : 'Unable to load leave requests.'))
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => { load(); }, [load]);

  async function handleDecision(id: number, approved: boolean) {
    if (busyId !== null) return;
    setBusyId(id);
    setMessage('');
    try {
      await api.approveStudentLeave(id, approved);
      setMessage(`Leave request #${id} ${approved ? 'approved' : 'rejected'}.`);
      load();
    } catch (reason) {
      setMessage(reason instanceof Error ? reason.message : 'Unable to update the leave request.');
    } finally {
      setBusyId(null);
      setTimeout(() => setMessage(''), 5000);
    }
  }

  const pending = requests.filter((r) => r.status === 'PENDING').length;
  const approved = requests.filter((r) => r.status === 'APPROVED').length;
  const rejected = requests.filter((r) => r.status === 'REJECTED').length;

  return (
    <PageLayout
      title="Student Leave &amp; Condonation Requests"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Leave' }]}
    >
      <div className="section-card" style={{ marginBottom: 24 }}>
        <div className="section-head">
          <div>
            <span className="eyebrow">Attendance Exemption &bull; Feature D15</span>
            <h2>Leave &amp; Condonation Applications</h2>
            <p className="hint">
              Review documented absences submitted by students. Approved leaves adjust attendance percentage calculations and excuse sessions from defaulter tallies.
            </p>
          </div>
        </div>

        <RouteState loading={loading} error={error} empty={!loading && requests.length === 0} emptyMessage="No leave requests have been submitted.">
          <div className="stats-grid" style={{ marginTop: 16 }}>
            <div className="stat-card amber">
              <div className="stat-value">{pending}</div>
              <div className="stat-label">Pending Approval</div>
            </div>
            <div className="stat-card green">
              <div className="stat-value">{approved}</div>
              <div className="stat-label">Approved Condonations</div>
            </div>
            <div className="stat-card red">
              <div className="stat-value">{rejected}</div>
              <div className="stat-label">Rejected Requests</div>
            </div>
            <div className="stat-card blue">
              <div className="stat-value">{requests.length}</div>
              <div className="stat-label">Total Requests</div>
            </div>
          </div>
        </RouteState>
      </div>

      {message && (
        <div className="alert alert-info" style={{ marginBottom: 20 }}>
          {message}
        </div>
      )}

      <div className="section-card" style={{ marginBottom: 24 }}>
        <div className="section-head">
          <div>
            <span className="eyebrow">Student Submissions</span>
            <h2>Leave Applications</h2>
          </div>
        </div>

        <RouteState loading={loading} error={error} empty={!loading && requests.length === 0} emptyMessage="No leave requests have been submitted.">
          <div className="table-wrap" style={{ marginTop: 16 }}>
            <table>
              <thead>
                <tr>
                  <th>Request ID</th>
                  <th>Student</th>
                  <th>Leave Type</th>
                  <th>Dates</th>
                  <th>Reason &amp; Documentation</th>
                  <th>Status</th>
                  <th>Decision</th>
                </tr>
              </thead>
              <tbody>
                {requests.map((r) => (
                  <tr key={r.id}>
                    <td><strong>#{r.id}</strong></td>
                    <td>
                      <Link href={`/app/students/${(r.studentRollNumber || '').toLowerCase()}`} style={{ fontWeight: 700 }}>
                        {r.studentRollNumber || `Student ${r.studentId ?? ''}`}
                      </Link>
                      <div style={{ fontSize: 12, color: 'var(--text-muted)', fontFamily: 'monospace' }}>
                        {r.studentRollNumber || '—'}
                      </div>
                    </td>
                    <td>
                      <span className="badge badge-blue">{(r.leaveType || '—').replace(/_/g, ' ')}</span>
                    </td>
                    <td>
                      <div>{r.fromDate || '—'} → {r.toDate || '—'}</div>
                    </td>
                    <td style={{ maxWidth: 260 }}>
                      <div style={{ fontSize: 12.5, lineHeight: 1.4 }}>{r.reason || '—'}</div>
                      {r.documentUrl && (
                        <div style={{ marginTop: 4 }}>
                          <a href={r.documentUrl} target="_blank" rel="noreferrer" style={{ fontSize: 11, color: 'var(--lagoon-600)', fontFamily: 'monospace' }}>
                            Attachment
                          </a>
                        </div>
                      )}
                    </td>
                    <td>
                      <span
                        className={`badge ${
                          r.status === 'APPROVED' ? 'badge-green' : r.status === 'REJECTED' ? 'badge-red' : 'badge-amber'
                        }`}
                      >
                        {r.status || '—'}
                      </span>
                      {r.approvalStage && r.approvalStage !== 'DONE' && (
                        <div style={{ fontSize: 11, color: 'var(--text-muted)', marginTop: 2 }}>Stage: {r.approvalStage}</div>
                      )}
                    </td>
                    <td>
                      {r.status === 'PENDING' ? (
                        <div style={{ display: 'flex', gap: 6 }}>
                          <button
                            type="button"
                            className="btn-sm"
                            disabled={busyId === r.id}
                            style={{ backgroundColor: 'var(--tier-auto-text)', color: '#fff' }}
                            onClick={() => handleDecision(r.id, true)}
                          >
                            Approve
                          </button>
                          <button
                            type="button"
                            className="btn-sm btn-secondary"
                            disabled={busyId === r.id}
                            style={{ color: '#dc2626' }}
                            onClick={() => handleDecision(r.id, false)}
                          >
                            Reject
                          </button>
                        </div>
                      ) : (
                        <span style={{ fontSize: 12, color: 'var(--text-muted)' }}>Decided</span>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </RouteState>
      </div>

      <LockedFeature
        name="ERP Sync &amp; Automatic Attendance Condonation"
        plan="Advanced"
        description="Synchronizes approved medical slips and official duty entries directly with institution ERPs (e.g. SAP, Ellucian, PeopleSoft) without manual paperwork."
      />
    </PageLayout>
  );
}
