'use client';

import React, { useEffect, useState } from 'react';
import { PageLayout } from '@/components/PageLayout';
import { RouteState } from '@/components/RouteState';
import { api, type AuthEvent } from '@/lib/api';

function eventBadge(type: string): string {
  const t = type.toUpperCase();
  if (t.includes('FAIL') || t.includes('LOCK') || t.includes('DENIED')) return 'badge-red';
  if (t.includes('LOGIN') || t.includes('LOGOUT')) return 'badge-green';
  if (t.includes('VERIFY') || t.includes('RESET') || t.includes('INVITE')) return 'badge-blue';
  return 'badge-gray';
}

export default function AdminAuthEventsPage() {
  const [events, setEvents] = useState<AuthEvent[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    api.adminAuthEvents()
      .then(setEvents)
      .catch((err: unknown) => setError(err instanceof Error ? err.message : 'Unable to load auth events.'))
      .finally(() => setLoading(false));
  }, []);

  return (
    <PageLayout
      title="Auth events"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Administration', href: '/app/admin' }, { label: 'Auth events' }]}
    >
      <div className="section-card">
        <div className="section-head">
          <div>
            <span className="eyebrow">Security log</span>
            <h2>Recent authentication events</h2>
            <p className="hint">The 100 most recent events for this institution.</p>
          </div>
        </div>
        <RouteState loading={loading} error={error} empty={events.length === 0} emptyMessage="No auth events recorded yet.">
          <div className="table-wrap">
            <table>
              <caption className="sr-only">Authentication and security events</caption>
              <thead>
                <tr>
                  <th scope="col">Time</th>
                  <th scope="col">Type</th>
                  <th scope="col">User</th>
                  <th scope="col">Attempted username</th>
                  <th scope="col">IP</th>
                </tr>
              </thead>
              <tbody>
                {events.map((event) => (
                  <tr key={event.id}>
                    <td>{event.createdAt ? new Date(event.createdAt).toLocaleString() : '—'}</td>
                    <td><span className={`badge ${eventBadge(event.type)}`}>{event.type}</span></td>
                    <td>{event.userId ?? '—'}</td>
                    <td>{event.usernameAttempted || '—'}</td>
                    <td>{event.ip || '—'}</td>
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
