'use client';

import React, { useCallback, useEffect, useState } from 'react';
import Link from 'next/link';
import { PageLayout } from '@/components/PageLayout';
import { RouteState } from '@/components/RouteState';
import { api, type Dispute } from '@/lib/api';
import { DisputesIcon } from '@/components/ui/Icons';

export default function DisputesPage() {
  const [disputes, setDisputes] = useState<Dispute[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [msg, setMsg] = useState('');
  const [resolvingId, setResolvingId] = useState<number | null>(null);
  const [resolutionNote, setResolutionNote] = useState('');
  const [busy, setBusy] = useState(false);

  const load = useCallback(() => {
    setLoading(true);
    setError('');
    api.getDisputes()
      .then((data) => setDisputes(Array.isArray(data) ? data : []))
      .catch((reason: unknown) => setError(reason instanceof Error ? reason.message : 'Unable to load disputes.'))
      .finally(() => setLoading(false));
  }, []);

  useEffect(() => { load(); }, [load]);

  async function handleResolve(decision: 'APPROVED' | 'REJECTED') {
    if (!resolvingId || busy) return;
    setBusy(true);
    setMsg('');
    try {
      await api.resolveDispute(resolvingId, decision, resolutionNote);
      setMsg(`Dispute #${resolvingId} marked as ${decision}.`);
      setResolvingId(null);
      setResolutionNote('');
      load();
    } catch (reason) {
      setMsg(reason instanceof Error ? reason.message : 'Unable to resolve the dispute.');
    } finally {
      setBusy(false);
      setTimeout(() => setMsg(''), 4500);
    }
  }

  return (
    <PageLayout
      title="Attendance Disputes &amp; Grievances"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Disputes' }]}
    >
      <div className="section-card" style={{ marginBottom: 24 }}>
        <div className="section-head">
          <div>
            <span className="eyebrow">Contested Records &bull; Feature D16</span>
            <h2>Attendance Grievance Ledger</h2>
            <p className="hint">
              Students who were marked absent can contest their attendance within 48 hours of session finalization. HODs and assigned faculty resolve disputes with an audit trail.
            </p>
          </div>
        </div>

        <RouteState loading={loading} error={error} empty={!loading && disputes.length === 0} emptyMessage="No disputes have been raised yet.">
          <div className="stats-grid" style={{ marginTop: 16 }}>
            <div className="stat-card amber">
              <div className="stat-value">{disputes.filter((d) => d.status === 'PENDING').length}</div>
              <div className="stat-label">Pending Faculty Review</div>
            </div>
            <div className="stat-card green">
              <div className="stat-value">{disputes.filter((d) => d.status === 'APPROVED').length}</div>
              <div className="stat-label">Resolved (Approved)</div>
            </div>
            <div className="stat-card red">
              <div className="stat-value">{disputes.filter((d) => d.status === 'REJECTED').length}</div>
              <div className="stat-label">Resolved (Rejected)</div>
            </div>
            <div className="stat-card purple">
              <div className="stat-value">{disputes.length}</div>
              <div className="stat-label">Total Historical Disputes</div>
            </div>
          </div>
        </RouteState>
      </div>

      {msg && (
        <div className="alert alert-info" style={{ marginBottom: 20 }}>
          {msg}
        </div>
      )}

      {resolvingId && (
        <div className="section-card" style={{ marginBottom: 24, border: '2px solid var(--lagoon-500)' }}>
          <div className="section-head">
            <div>
              <span className="eyebrow">Resolution Workspace</span>
              <h2>Resolving Dispute #{resolvingId}</h2>
            </div>
            <button type="button" className="btn-sm btn-secondary" onClick={() => setResolvingId(null)}>
              Cancel
            </button>
          </div>

          <div style={{ marginTop: 14 }}>
            <label style={{ display: 'block', fontSize: 13, fontWeight: 700, marginBottom: 6 }}>
              Faculty / HOD Resolution Note:
            </label>
            <textarea
              rows={3}
              placeholder="State evidence or reason for decision..."
              value={resolutionNote}
              onChange={(e) => setResolutionNote(e.target.value)}
              style={{ width: '100%', padding: '10px 14px', borderRadius: 8, border: '1px solid var(--line)', background: 'var(--surface)', color: 'var(--text)' }}
            />
            <div style={{ display: 'flex', gap: 10, marginTop: 12 }}>
              <button
                type="button"
                className="btn-sm"
                disabled={busy}
                style={{ backgroundColor: 'var(--tier-auto-text)', color: '#fff' }}
                onClick={() => handleResolve('APPROVED')}
              >
                Grant Attendance (Approve)
              </button>
              <button
                type="button"
                className="btn-sm btn-secondary"
                disabled={busy}
                style={{ color: '#dc2626' }}
                onClick={() => handleResolve('REJECTED')}
              >
                Uphold Absence (Reject)
              </button>
            </div>
            <div style={{ fontSize: 12, color: 'var(--text-muted)', marginTop: 8 }}>
              Resolutions are logged with timestamp and username in compliance audit registers.
            </div>
          </div>
        </div>
      )}

      <div className="section-card">
        <div className="section-head">
          <div>
            <span className="eyebrow">Dispute Records</span>
            <h2>Recent Student Grievances</h2>
          </div>
        </div>

        <RouteState loading={loading} error={error} empty={!loading && disputes.length === 0} emptyMessage="No disputes have been raised yet.">
          <div className="table-wrap" style={{ marginTop: 16 }}>
            <table>
              <thead>
                <tr>
                  <th>ID</th>
                  <th>Student</th>
                  <th>Reason</th>
                  <th>Resolution Note</th>
                  <th>Status</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {disputes.map((d) => (
                  <tr key={d.id}>
                    <td><strong>#{d.id}</strong></td>
                    <td>
                      <div style={{ fontWeight: 700 }}>{d.studentName || 'Student'}</div>
                      <div style={{ fontSize: 12, color: 'var(--text-muted)', fontFamily: 'monospace' }}>
                        {d.rollNumber || '—'}
                      </div>
                    </td>
                    <td style={{ maxWidth: 260, fontSize: 12.5, lineHeight: 1.4 }}>
                      {d.reason}
                    </td>
                    <td style={{ maxWidth: 220, fontSize: 12, color: 'var(--text-muted)' }}>
                      {d.resolvedNote || 'Pending review'}
                    </td>
                    <td>
                      <span
                        className={`badge ${
                          d.status === 'APPROVED' ? 'badge-green' : d.status === 'REJECTED' ? 'badge-red' : 'badge-amber'
                        }`}
                      >
                        {d.status}
                      </span>
                    </td>
                    <td>
                      {d.status === 'PENDING' ? (
                        <button
                          type="button"
                          className="btn-sm"
                          onClick={() => {
                            setResolvingId(d.id);
                            setResolutionNote('');
                          }}
                        >
                          Resolve
                        </button>
                      ) : (
                        <span style={{ fontSize: 12, color: 'var(--text-muted)' }}>Resolved</span>
                      )}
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
