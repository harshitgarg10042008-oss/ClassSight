'use client';

import React from 'react';
import { useOwnerData, OwnerError, OwnerLoading } from '@/components/owner/ownerUi';

type Health = { status: string; httpStatus?: number; detail?: string };
type Usage = {
  database: Health;
  faceService: Health;
  queue: Health & { host?: string; port?: number };
  storage: Health & { backend?: string; path?: string };
  errors24h: { failedLogins24h: number; auditErrors24h: number };
};

function StatusChip({ status }: { status: string }) {
  const cls = status === 'UP' ? 'oc-chip-ok' : status === 'DOWN' || status === 'MISSING' ? 'oc-chip-bad' : 'oc-chip-warn';
  return <span className={`oc-chip ${cls}`}>{status}</span>;
}

export default function OwnerUsagePage() {
  const { data, loading, error, reload } = useOwnerData<Usage>('/usage');

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <span className="oc-eyebrow">Platform Console</span>
          <h1>Usage &amp; health</h1>
          <p className="oc-sub">Service status, storage backend, queue reachability and recent errors.</p>
        </div>
      </header>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <>
          <div className="oc-stat-grid">
            {([
              ['Database', data.database.status],
              ['Face service', data.faceService.status],
              ['Queue (RabbitMQ)', data.queue.status],
              ['Capture storage', data.storage.status],
            ] as const).map(([label, status]) => (
              <div key={label} className="oc-stat">
                <span className="oc-stat-label">{label}</span>
                <strong className="oc-stat-value"><StatusChip status={status} /></strong>
              </div>
            ))}
          </div>

          <div className="oc-grid-2">
            <section className="oc-panel">
              <h2>Services</h2>
              <dl className="oc-facts">
                <div className="oc-fact"><dt>Database</dt><dd><StatusChip status={data.database.status} /></dd></div>
                <div className="oc-fact"><dt>Face service</dt><dd><StatusChip status={data.faceService.status} /> {data.faceService.httpStatus ? <span className="oc-muted">HTTP {data.faceService.httpStatus}</span> : null}</dd></div>
                <div className="oc-fact"><dt>Queue</dt><dd><StatusChip status={data.queue.status} /> <span className="oc-muted">{data.queue.host}:{data.queue.port}</span></dd></div>
                <div className="oc-fact"><dt>Storage backend</dt><dd>{data.storage.backend ?? '—'} <StatusChip status={data.storage.status} /></dd></div>
                {data.storage.path && <div className="oc-fact"><dt>Storage path</dt><dd className="oc-muted">{data.storage.path}</dd></div>}
              </dl>
            </section>

            <section className="oc-panel">
              <h2>Errors (last 24h)</h2>
              <dl className="oc-facts">
                <div className="oc-fact"><dt>Failed logins</dt><dd>{data.errors24h.failedLogins24h}</dd></div>
                <div className="oc-fact"><dt>Audit errors</dt><dd>{data.errors24h.auditErrors24h}</dd></div>
              </dl>
            </section>
          </div>
        </>
      )}
    </div>
  );
}
