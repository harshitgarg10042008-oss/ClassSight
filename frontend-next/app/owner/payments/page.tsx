'use client';

import React, { useState } from 'react';
import { useOwnerData, OwnerError, OwnerLoading, Pager, fmtDateTime, fmtInr, type Page } from '@/components/owner/ownerUi';
import { useI18n } from '@/lib/i18n';

type Payment = {
  id: number; tenantId: number; institutionName: string; slug: string; planKey: string;
  months: number; studentCount: number; amountInr: unknown; currency: string;
  status: string; paidAt: string | null; createdAt: string; mode: string;
};

export default function OwnerPaymentsPage() {
  const { t } = useI18n();
  const [page, setPage] = useState(0);
  const size = 20;
  const { data, loading, error, reload } = useOwnerData<Page<Payment>>(`/payments?page=${page}&size=${size}`);

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <span className="oc-eyebrow">{t('ocPlatformConsole')}</span>
          <h1>{t('ocNavPayments')}</h1>
          <p className="oc-sub">{t('ocPaySub')}</p>
        </div>
      </header>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <>
          <div className="oc-table-wrap">
            <table className="oc-table">
              <thead>
                <tr><th>{t('ocThInstitution')}</th><th>{t('ocThPurchase')}</th><th>{t('ocThStudents')}</th><th>{t('ocThAmount')}</th><th>{t('ocThStatus')}</th><th>{t('ocThPaidAt')}</th><th>{t('ocThMode')}</th></tr>
              </thead>
              <tbody>
                {data.items.map((p) => (
                  <tr key={p.id}>
                    <td><strong>{p.institutionName}</strong><br /><span className="oc-muted">{p.slug}</span></td>
                    <td>{p.planKey} · {p.months} {p.months === 1 ? t('ocMonthSingular') : t('ocMonthPlural')}</td>
                    <td>{p.studentCount}</td>
                    <td>{fmtInr(p.amountInr)} {p.currency}</td>
                    <td><span className={`oc-chip oc-chip-${p.status === 'PAID' ? 'ok' : p.status === 'FAILED' ? 'bad' : 'warn'}`}>{p.status}</span></td>
                    <td>{fmtDateTime(p.paidAt)}</td>
                    <td>{p.mode === 'test' ? t('ocModeTest') : t('ocModeManual')}</td>
                  </tr>
                ))}
                {data.items.length === 0 && <tr><td colSpan={7} className="oc-muted">{t('ocNoPaymentsYet')}</td></tr>}
              </tbody>
            </table>
          </div>
          <Pager page={data.page} size={data.size} total={data.total} onPage={setPage} />
        </>
      )}
    </div>
  );
}
