'use client';

import React from 'react';
import Link from 'next/link';
import { useOwnerData, OwnerError, OwnerLoading, OwnerEmptyState, LastUpdatedBar, type Page } from '@/components/owner/ownerUi';
import { useI18n } from '@/lib/i18n';

type Overview = {
  institutions: number;
  activePilots: number;
  payingPlans: number;
  totalStudents: number;
  totalFaculty: number;
};

type Pilot = { tenantId: number; institutionName: string; planKey: string; startedAt: string; daysLeft: number };
type Institution = { id: number; name: string; status: string; planKey: string; studentCount: number; facultyCount: number };

export default function OwnerOverviewPage() {
  const { t } = useI18n();
  const overview = useOwnerData<Overview>('/overview');
  const pilots = useOwnerData<Pilot[]>('/pilots');
  const institutions = useOwnerData<Page<Institution>>('/institutions?size=5');

  if (overview.error) return <OwnerError error={overview.error} onRetry={overview.reload} />;
  if (overview.loading || !overview.data) return <OwnerLoading />;

  const cards = [
    { label: t('ocCardInstitutions'), value: overview.data.institutions, href: '/owner/institutions', tip: t('ocInstSub') },
    { label: t('ocCardPilots'), value: overview.data.activePilots, href: '/owner/pilots', tip: t('ocPilotsSub') },
    { label: t('ocCardPaying'), value: overview.data.payingPlans, href: '/owner/institutions?status=ACTIVE', tip: t('ocPaySub') },
    { label: t('ocCardStudents'), value: overview.data.totalStudents, href: '/owner/faculty-students', tip: t('ocFsSub') },
    { label: t('ocCardFaculty'), value: overview.data.totalFaculty, href: '/owner/faculty-students', tip: t('ocFsSub') },
  ];

  function reloadAll() {
    overview.reload();
    pilots.reload();
    institutions.reload();
  }

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <h1>{t('ocNavOverview')}</h1>
          <p className="oc-sub">{t('ocOverviewSub')}</p>
        </div>
        <LastUpdatedBar lastUpdated={overview.lastUpdated} loading={overview.loading} onRefresh={reloadAll} />
      </header>

      <div className="oc-stat-grid">
        {cards.map((c) => (
          <Link key={c.label} href={c.href} className="oc-stat" title={c.tip}>
            <span className="oc-stat-label">{c.label}</span>
            <strong className="oc-stat-value">{c.value}</strong>
          </Link>
        ))}
      </div>

      <div className="oc-grid-2">
        <section className="oc-panel">
          <div className="oc-panel-head">
            <h2>{t('ocRunningPilots')}</h2>
            <Link href="/owner/pilots" className="oc-link">{t('commonViewAll')}</Link>
          </div>
          {pilots.loading ? <OwnerLoading /> : pilots.error ? <OwnerError error={pilots.error} /> : (
            (pilots.data ?? []).length === 0 ? (
              <OwnerEmptyState kind="pilots" />
            ) : (
              <ul className="oc-list">
                {(pilots.data ?? []).slice(0, 6).map((p) => (
                  <li key={p.tenantId}>
                    <div>
                      <Link href={`/owner/institutions/${p.tenantId}`} style={{ fontWeight: 700, color: 'inherit', textDecoration: 'none' }}>{p.institutionName}</Link>
                      <span className="oc-muted"> · {p.planKey}</span>
                    </div>
                    <span className={`oc-chip ${p.daysLeft <= 3 ? 'oc-chip-warn' : ''}`}>{t('ocDaysLeftShort', { count: p.daysLeft })}</span>
                  </li>
                ))}
              </ul>
            )
          )}
        </section>

        <section className="oc-panel">
          <div className="oc-panel-head">
            <h2>{t('ocLatestInstitutions')}</h2>
            <Link href="/owner/institutions" className="oc-link">{t('commonViewAll')}</Link>
          </div>
          {institutions.loading ? <OwnerLoading /> : institutions.error ? <OwnerError error={institutions.error} /> : (
            (institutions.data?.items ?? []).length === 0 ? (
              <OwnerEmptyState kind="institutions" />
            ) : (
              <ul className="oc-list">
                {(institutions.data?.items ?? []).map((i) => (
                  <li key={i.id}>
                    <div>
                      <Link href={`/owner/institutions/${i.id}`} style={{ fontWeight: 700, color: 'inherit', textDecoration: 'none' }}>{i.name}</Link>
                      <span className="oc-muted"> · {i.planKey}</span>
                    </div>
                    <span className={`oc-chip oc-chip-${i.status === 'ACTIVE' ? 'ok' : 'warn'}`}>{i.status}</span>
                  </li>
                ))}
              </ul>
            )
          )}
        </section>
      </div>
    </div>
  );
}
