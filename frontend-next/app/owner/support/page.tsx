'use client';

import React from 'react';
import { useOwnerData, OwnerError, OwnerLoading, LastUpdatedBar, fmtDateTime } from '@/components/owner/ownerUi';
import { useI18n } from '@/lib/i18n';

type Support = {
  contactEmail: string;
  joinRequests: { id: number; name: string; requestedRole: string; status: string; createdAt: string }[];
};

export default function OwnerSupportPage() {
  const { t } = useI18n();
  const { data, loading, error, reload, lastUpdated } = useOwnerData<Support>('/support');

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <h1>{t('ocNavSupport')}</h1>
          <p className="oc-sub">{t('ocSupportSub')}</p>
        </div>
        <LastUpdatedBar lastUpdated={lastUpdated} loading={loading} onRefresh={reload} />
      </header>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <>
          <section className="oc-panel">
            <h2>{t('ocContact')}</h2>
            <p>{t('ocSupportGoTo')} <a className="oc-link" href={`mailto:${data.contactEmail}`}>{data.contactEmail}</a>.</p>
          </section>

          <section className="oc-panel">
            <h2>{t('ocJoinRequests')}</h2>
            <div className="oc-table-wrap">
              <table className="oc-table">
                <thead><tr><th>{t('ocThName')}</th><th>{t('ocThRequestedRole')}</th><th>{t('ocThStatus')}</th><th>{t('ocThReceived')}</th></tr></thead>
                <tbody>
                  {data.joinRequests.map((r) => (
                    <tr key={r.id}>
                      <td>{r.name}</td>
                      <td>{r.requestedRole}</td>
                      <td><span className={`oc-chip ${r.status === 'PENDING' ? 'oc-chip-warn' : 'oc-chip-ok'}`}>{r.status}</span></td>
                      <td>{fmtDateTime(r.createdAt)}</td>
                    </tr>
                  ))}
                  {data.joinRequests.length === 0 && <tr><td colSpan={4} className="oc-muted">{t('ocNoJoin')}</td></tr>}
                </tbody>
              </table>
            </div>
          </section>
        </>
      )}
    </div>
  );
}
