'use client';

import React, { useState } from 'react';
import Link from 'next/link';
import { useOwnerData, OwnerError, OwnerLoading, LastUpdatedBar, Pager, fmtDateTime, fmtInr, type Page } from '@/components/owner/ownerUi';
import { OwnerDeleteModal, type DeleteTarget } from '@/components/owner/OwnerDeleteModal';
import { useI18n } from '@/lib/i18n';

type Payment = {
  id: number; tenantId: number; institutionName: string; slug: string; planKey: string;
  months: number; studentCount: number; amountInr: unknown; currency: string;
  status: string; paidAt: string | null; createdAt: string; mode: string;
};

export default function OwnerPaymentsPage() {
  const { t } = useI18n();
  const [page, setPage] = useState(0);
  const [deleteTarget, setDeleteTarget] = useState<DeleteTarget | null>(null);
  const size = 20;
  const { data, loading, error, reload, lastUpdated } = useOwnerData<Page<Payment>>(`/payments?page=${page}&size=${size}`);

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <h1>{t('ocNavPayments')}</h1>
          <p className="oc-sub">{t('ocPaySub')}</p>
        </div>
        <LastUpdatedBar lastUpdated={lastUpdated} loading={loading} onRefresh={reload} />
      </header>

      {error ? <OwnerError error={error} onRetry={reload} /> : loading || !data ? <OwnerLoading /> : (
        <>
          <div className="oc-table-wrap">
            <table className="oc-table oc-table-sticky">
              <thead>
                <tr><th>{t('ocThInstitution')}</th><th>{t('ocThPurchase')}</th><th>{t('ocThStudents')}</th><th>{t('ocThAmount')}</th><th>{t('ocThStatus')}</th><th>{t('ocThPaidAt')}</th><th>{t('ocThMode')}</th><th></th></tr>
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
                    <td className="oc-row-actions">
                      {p.mode === 'test' && (
                        <button
                          type="button"
                          className="oc-btn oc-btn-sm oc-btn-danger-outline"
                          onClick={() => setDeleteTarget({ entityType: 'PAYMENT', entityId: p.id })}
                        >
                          {t('ocDelete')}
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
                {data.items.length === 0 && <tr><td colSpan={8} className="oc-muted">{t('ocNoPaymentsYet')}</td></tr>}
              </tbody>
            </table>
          </div>
          <Pager page={data.page} size={data.size} total={data.total} onPage={setPage} />
        </>
      )}

      <OwnerDeleteModal target={deleteTarget} onClose={() => setDeleteTarget(null)} onDeleted={reload} />
    </div>
  );
}
