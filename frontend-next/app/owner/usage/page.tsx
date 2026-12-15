'use client';

import React from 'react';
import Link from 'next/link';
import { useOwnerData, OwnerError, OwnerLoading, LastUpdatedBar } from '@/components/owner/ownerUi';
import { useI18n } from '@/lib/i18n';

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
  const { t } = useI18n();
  const { data, loading, error, reload, lastUpdated } = useOwnerData<Usage>('/usage');

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <h1>{t('ocNavUsage')}</h1>
          <p className="oc-sub">{t('ocUsageSub')}</p>
        </div>
        <LastUpdatedBar lastUpdated={lastUpdated} loading={loading} onRefresh={reload} />
      </header>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <>
          <div className="oc-stat-grid">
            {([
              [t('ocSvcDatabase'), data.database.status],
              [t('ocSvcFace'), data.faceService.status],
              [t('ocSvcQueue'), data.queue.status],
              [t('ocSvcStorage'), data.storage.status],
            ] as const).map(([label, status]) => (
              <div key={label} className="oc-stat">
                <span className="oc-stat-label">{label}</span>
                <strong className="oc-stat-value"><StatusChip status={status} /></strong>
              </div>
            ))}
          </div>

          <div className="oc-grid-2">
            <section className="oc-panel">
              <h2>{t('ocServices')}</h2>
              <dl className="oc-facts">
                <div className="oc-fact"><dt>{t('ocSvcDatabase')}</dt><dd><StatusChip status={data.database.status} /></dd></div>
                <div className="oc-fact"><dt>{t('ocSvcFace')}</dt><dd><StatusChip status={data.faceService.status} /> {data.faceService.httpStatus ? <span className="oc-muted">HTTP {data.faceService.httpStatus}</span> : null}</dd></div>
                <div className="oc-fact"><dt>{t('ocSvcQueueShort')}</dt><dd><StatusChip status={data.queue.status} /> <span className="oc-muted">{data.queue.host}:{data.queue.port}</span></dd></div>
                <div className="oc-fact"><dt>{t('ocSvcStorageBackend')}</dt><dd>{data.storage.backend ?? '—'} <StatusChip status={data.storage.status} /></dd></div>
                {data.storage.path && <div className="oc-fact"><dt>{t('ocSvcStoragePath')}</dt><dd className="oc-muted">{data.storage.path}</dd></div>}
              </dl>
            </section>

            <section className="oc-panel">
              <div className="oc-panel-head">
                <h2>{t('ocErrors24')}</h2>
                <Link href="/owner/audit?type=USAGE_ERRORS" className="oc-link">{t('ocClearLogsBtn')}</Link>
              </div>
              <dl className="oc-facts">
                <div className="oc-fact"><dt>{t('ocFailedLogins')}</dt><dd>{data.errors24h.failedLogins24h}</dd></div>
                <div className="oc-fact"><dt>{t('ocAuditErrors')}</dt><dd>{data.errors24h.auditErrors24h}</dd></div>
              </dl>
            </section>
          </div>
        </>
      )}
    </div>
  );
}
