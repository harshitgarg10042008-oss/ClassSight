'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { PageLayout } from '@/components/PageLayout';
import { Button } from '@/components/ui/Button';
import { Input } from '@/components/ui/FormControls';
import { RouteState } from '@/components/RouteState';
import { api, type AdminJoinRequest } from '@/lib/api';

const STATUS_FILTERS = ['PENDING', 'APPROVED', 'REJECTED', 'ALL'];

function statusBadge(status: string): string {
  if (status === 'PENDING') return 'badge-amber';
  if (status === 'APPROVED') return 'badge-green';
  if (status === 'REJECTED') return 'badge-red';
  return 'badge-gray';
}

export default function AdminJoinRequestsPage() {
  const [filter, setFilter] = useState('PENDING');
  const [requests, setRequests] = useState<AdminJoinRequest[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [rowBusy, setRowBusy] = useState<number | null>(null);
  const [notes, setNotes] = useState<Record<number, string>>({});

  const load = useCallback(() => {
    setLoading(true);
    setError('');
    api.adminListJoinRequests(filter === 'ALL' ? undefined : filter)
      .then(setRequests)
      .catch((err: unknown) => setError(err instanceof Error ? err.message : 'Unable to load join requests.'))
      .finally(() => setLoading(false));
  }, [filter]);

  useEffect(() => { load(); }, [load]);

  async function handleApprove(request: AdminJoinRequest) {
    setError('');
    setNotice('');
    setRowBusy(request.id);
    try {
      await api.adminApproveJoinRequest(request.id);
      setNotice(`Join request for ${request.email} approved. An invitation email has been sent.`);
      load();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to approve the request.');
    } finally {
      setRowBusy(null);
    }
  }

  async function handleReject(request: AdminJoinRequest) {
    setError('');
    setNotice('');
    setRowBusy(request.id);
    try {
      await api.adminRejectJoinRequest(request.id, notes[request.id]?.trim() || undefined);
      setNotice(`Join request for ${request.email} rejected.`);
      load();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : 'Unable to reject the request.');
    } finally {
      setRowBusy(null);
    }
  }

  return (
    <PageLayout
      title="Join requests"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Administration', href: '/app/admin' }, { label: 'Join requests' }]}
    >
      <div className="section-card">
        <div className="section-head">
          <div>
            <span className="eyebrow">Membership requests</span>
            <h2>Join requests</h2>
          </div>
          <div className="filter-bar" role="group" aria-label="Join request status filter">
            {STATUS_FILTERS.map((status) => (
              <button
                key={status}
                type="button"
                className={`filter-chip ${filter === status ? 'active' : ''}`}
                aria-pressed={filter === status}
                onClick={() => setFilter(status)}
              >
                {status === 'ALL' ? 'All' : status.charAt(0) + status.slice(1).toLowerCase()}
              </button>
            ))}
          </div>
        </div>

        {error && <div className="cs-banner cs-banner-error" role="alert" style={{ borderRadius: '6px', marginBottom: 16 }}><span>{error}</span></div>}
        {notice && <div className="cs-banner cs-banner-success" role="status" style={{ borderRadius: '6px', marginBottom: 16 }}><span>{notice}</span></div>}

        <RouteState loading={loading} error={''} empty={requests.length === 0} emptyMessage="No join requests in this state.">
          <div className="table-wrap">
            <table>
              <caption className="sr-only">Join requests submitted through the public join page</caption>
              <thead>
                <tr>
                  <th scope="col">Name</th>
                  <th scope="col">Email</th>
                  <th scope="col">Requested role</th>
                  <th scope="col">Status</th>
                  <th scope="col">Submitted</th>
                  <th scope="col">Decision</th>
                </tr>
              </thead>
              <tbody>
                {requests.map((request) => (
                  <tr key={request.id}>
                    <td>{request.name}</td>
                    <td>{request.email}</td>
                    <td>{request.requestedRole}</td>
                    <td><span className={`badge ${statusBadge(request.status)}`}>{request.status}</span></td>
                    <td>{request.createdAt ? new Date(request.createdAt).toLocaleString() : '—'}</td>
                    <td>
                      {request.status === 'PENDING' ? (
                        <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexWrap: 'wrap' }}>
                          <Button type="button" variant="primary" disabled={rowBusy === request.id} onClick={() => handleApprove(request)}>
                            Approve
                          </Button>
                          <Input
                            id={`reject-note-${request.id}`}
                            aria-label={`Rejection note for ${request.email}`}
                            placeholder="Optional note"
                            value={notes[request.id] ?? ''}
                            onChange={(e) => setNotes((prev) => ({ ...prev, [request.id]: e.target.value }))}
                            disabled={rowBusy === request.id}
                            style={{ width: 160 }}
                          />
                          <Button type="button" variant="outline" disabled={rowBusy === request.id} onClick={() => handleReject(request)}>
                            Reject
                          </Button>
                        </div>
                      ) : (
                        <span className="hint">{request.note || '—'}</span>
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
