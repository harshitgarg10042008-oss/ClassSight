'use client';

import React, { useState } from 'react';
import Link from 'next/link';
import { useParams, useRouter } from 'next/navigation';
import { useOwnerData, OwnerError, OwnerLoading, fmtDate, fmtDateTime, fmtInr, notifyOwnerToast } from '@/components/owner/ownerUi';
import { OwnerDeleteModal, downloadInstitutionExport, type DeleteTarget } from '@/components/owner/OwnerDeleteModal';
import { DownloadIcon } from '@/components/ui/Icons';
import { useI18n } from '@/lib/i18n';

type Detail = {
  id: number; name: string; slug: string; tenantStatus: string; institutionType: string | null;
  city: string | null; state: string | null; createdAt: string; planKey: string;
  derivedStatus: string; bandStudents: number | null; studentCount: number; facultyCount: number;
  pilotDaysLeft: number | null; lastActivityAt: string | null;
  subscription: { planKey: string; status: string; periodStart: string | null; periodEnd: string | null; createdAt: string } | null;
  payments: { id: number; planKey: string; months: number; studentCount: number; amountInr: unknown; currency: string; status: string; paidAt: string | null; createdAt: string; mode: string }[];
};

export default function OwnerInstitutionDetailPage() {
  const { t } = useI18n();
  const params = useParams<{ id: string }>();
  const router = useRouter();
  const id = params?.id ?? '';
  const { data, loading, error, reload } = useOwnerData<Detail>(`/institutions/${encodeURIComponent(id)}`);
  const [deleteTarget, setDeleteTarget] = useState<DeleteTarget | null>(null);

  if (error === 'not-allowed') return <OwnerError error={error} />;
  if (error) return <OwnerError error={error} onRetry={reload} />;
  if (loading || !data) return <OwnerLoading />;

  const sub = data.subscription;
  const facts: [string, React.ReactNode][] = [
    [t('ocFactPlan'), data.planKey],
    [t('ocFactBand'), data.bandStudents ? t('ocBandUpTo', { count: data.bandStudents.toLocaleString('en-IN') }) : '—'],
    [t('ocFactStatus'), data.derivedStatus],
    [t('ocFactTenantStatus'), data.tenantStatus],
    [t('ocFactType'), data.institutionType ?? '—'],
    [t('ocFactLocation'), [data.city, data.state].filter(Boolean).join(', ') || '—'],
    [t('ocFactStudents'), data.studentCount],
    [t('ocFactFaculty'), data.facultyCount],
    [t('ocFactPilotDays'), data.pilotDaysLeft ?? '—'],
    [t('ocFactSubscription'), sub ? `${sub.planKey} · ${sub.status}` : '—'],
    [t('ocFactPeriod'), sub?.periodEnd ? `${fmtDate(sub.periodStart)} → ${fmtDate(sub.periodEnd)}` : '—'],
    [t('ocFactLastActivity'), fmtDateTime(data.lastActivityAt)],
    [t('ocFactJoined'), fmtDate(data.createdAt)],
  ];

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <Link href="/owner/institutions" className="oc-link">← {t('ocNavInstitutions')}</Link>
          <h1>{data.name}</h1>
          <p className="oc-sub">{data.slug} · {t('ocDetailCounts')}</p>
        </div>
        <div className="oc-row-actions">
          <button
            type="button"
            className="oc-btn oc-btn-sm"
            onClick={() => downloadInstitutionExport(data.id).then(() => notifyOwnerToast(t('ocExportDone')))}
          >
            <DownloadIcon size={14} />
            <span>{t('ocExportDataFirst')}</span>
          </button>
          <button
            type="button"
            className="oc-btn oc-btn-sm oc-btn-danger-outline"
            onClick={() => setDeleteTarget({ entityType: 'ATTENDANCE', entityId: data.id })}
          >
            {t('ocDeleteAttendance')}
          </button>
          {data.derivedStatus === 'PILOT' && data.subscription && (
            <button
              type="button"
              className="oc-btn oc-btn-sm oc-btn-danger-outline"
              onClick={() => setDeleteTarget({ entityType: 'PILOT', entityId: data.id })}
            >
              {t('ocDeletePilot')}
            </button>
          )}
          <button
            type="button"
            className="oc-btn oc-btn-sm oc-btn-danger"
            onClick={() => setDeleteTarget({ entityType: 'INSTITUTION', entityId: data.id })}
          >
            {t('ocDeleteInstitution')}
          </button>
        </div>
      </header>

      <section className="oc-panel">
        <h2>{t('ocInstSection')}</h2>
        <dl className="oc-facts">
          {facts.map(([k, v]) => (
            <div key={k} className="oc-fact"><dt>{k}</dt><dd>{v}</dd></div>
          ))}
        </dl>
      </section>

      <section className="oc-panel">
        <h2>{t('ocPaymentsTitle')}</h2>
        <div className="oc-table-wrap">
          <table className="oc-table">
            <thead>
              <tr><th>{t('ocThDate')}</th><th>{t('ocThPurchase')}</th><th>{t('ocThStudents')}</th><th>{t('ocThAmount')}</th><th>{t('ocThStatus')}</th><th>{t('ocThMode')}</th><th></th></tr>
            </thead>
            <tbody>
              {data.payments.map((p) => (
                <tr key={p.id}>
                  <td>{fmtDateTime(p.paidAt ?? p.createdAt)}</td>
                  <td>{p.planKey} × {t('ocMonthsShort', { count: p.months })}</td>
                  <td>{p.studentCount}</td>
                  <td>{fmtInr(p.amountInr)} {p.currency}</td>
                  <td>{p.status}</td>
                  <td>{p.mode}</td>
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
              {data.payments.length === 0 && <tr><td colSpan={7} className="oc-muted">{t('ocNoPayments')}</td></tr>}
            </tbody>
          </table>
        </div>
      </section>

      <OwnerDeleteModal
        target={deleteTarget}
        onClose={() => setDeleteTarget(null)}
        onDeleted={(res) => {
          if (deleteTarget?.entityType === 'INSTITUTION' && !res?.restored) {
            router.push('/owner/institutions');
          } else {
            reload();
          }
        }}
      />
    </div>
  );
}
