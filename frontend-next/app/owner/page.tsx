'use client';

import React, { useEffect, useState } from 'react';
import Link from 'next/link';
import { useOwnerData, OwnerError, OwnerLoading, OwnerEmptyState, LastUpdatedBar, type Page } from '@/components/owner/ownerUi';
import { NumberOdometer } from '@/components/ui/MotionPrimitives';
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

const DEFAULT_ORDER = ['institutions', 'pilots', 'paying', 'students', 'faculty'];
const ORDER_KEY = 'classsight-owner-kpi-order';

function AnimatedStatCard({
  label,
  value,
  href,
  tip,
  idx,
  total,
  isDragging,
  isDropTarget,
  onMove,
  onDragStart,
  onDragEnd,
  onDragEnter,
  onDragLeave,
  onDropCard,
  moveLeftLabel,
  moveRightLabel,
}: {
  label: string;
  value: number;
  href: string;
  tip: string;
  idx: number;
  total: number;
  isDragging?: boolean;
  isDropTarget?: boolean;
  onMove: (delta: -1 | 1) => void;
  onDragStart: () => void;
  onDragEnd: () => void;
  onDragEnter: () => void;
  onDragLeave: () => void;
  onDropCard: () => void;
  moveLeftLabel: string;
  moveRightLabel: string;
}) {
  return (
    <div
      className={`oc-stat-wrap ${isDragging ? 'is-dragging' : ''} ${isDropTarget ? 'is-drop-target' : ''}`}
      draggable
      onDragStart={onDragStart}
      onDragEnd={onDragEnd}
      onDragEnter={onDragEnter}
      onDragLeave={onDragLeave}
      onDragOver={(e) => e.preventDefault()}
      onDrop={onDropCard}
    >
      <Link href={href} className="oc-stat" title={tip}>
        <span className="oc-stat-label">{label}</span>
        <strong className="oc-stat-value"><NumberOdometer value={value} /></strong>
      </Link>
      <div className="oc-card-move-controls">
        <button
          type="button"
          className="oc-card-move-btn"
          disabled={idx === 0}
          onClick={() => onMove(-1)}
          aria-label={`${moveLeftLabel}: ${label}`}
        >
          ←
        </button>
        <button
          type="button"
          className="oc-card-move-btn"
          disabled={idx === total - 1}
          onClick={() => onMove(1)}
          aria-label={`${moveRightLabel}: ${label}`}
        >
          →
        </button>
      </div>
    </div>
  );
}

export default function OwnerOverviewPage() {
  const { t } = useI18n();
  const overview = useOwnerData<Overview>('/overview');
  const pilots = useOwnerData<Pilot[]>('/pilots');
  const institutions = useOwnerData<Page<Institution>>('/institutions?size=5');
  const [order, setOrder] = useState<string[]>(DEFAULT_ORDER);
  const [dragKey, setDragKey] = useState<string | null>(null);
  const [dropKey, setDropKey] = useState<string | null>(null);

  useEffect(() => {
    try {
      const saved = JSON.parse(localStorage.getItem(ORDER_KEY) || '[]');
      if (Array.isArray(saved) && saved.length === DEFAULT_ORDER.length) {
        setOrder(saved);
      }
    } catch {}
  }, []);

  if (overview.error) return <OwnerError error={overview.error} onRetry={overview.reload} />;
  if (overview.loading || !overview.data) return <OwnerLoading />;

  const cardMap: Record<string, { label: string; value: number; href: string; tip: string }> = {
    institutions: { label: t('ocCardInstitutions'), value: overview.data.institutions, href: '/owner/institutions', tip: t('ocInstSub') },
    pilots: { label: t('ocCardPilots'), value: overview.data.activePilots, href: '/owner/pilots', tip: t('ocPilotsSub') },
    paying: { label: t('ocCardPaying'), value: overview.data.payingPlans, href: '/owner/institutions?status=ACTIVE', tip: t('ocPaySub') },
    students: { label: t('ocCardStudents'), value: overview.data.totalStudents, href: '/owner/faculty-students', tip: t('ocFsSub') },
    faculty: { label: t('ocCardFaculty'), value: overview.data.totalFaculty, href: '/owner/faculty-students', tip: t('ocFsSub') },
  };

  function persistOrder(next: string[]) {
    setOrder(next);
    try { localStorage.setItem(ORDER_KEY, JSON.stringify(next)); } catch {}
  }

  function moveCard(idx: number, delta: -1 | 1) {
    const targetIdx = idx + delta;
    if (targetIdx < 0 || targetIdx >= order.length) return;
    const next = [...order];
    [next[idx], next[targetIdx]] = [next[targetIdx], next[idx]];
    persistOrder(next);
  }

  function dropOn(targetKey: string) {
    if (!dragKey || dragKey === targetKey) return;
    const from = order.indexOf(dragKey);
    const to = order.indexOf(targetKey);
    if (from < 0 || to < 0) return;
    const next = [...order];
    const [item] = next.splice(from, 1);
    next.splice(to, 0, item);
    persistOrder(next);
    setDragKey(null);
  }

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
        {order.map((key, idx) => {
          const c = cardMap[key];
          if (!c) return null;
          return (
            <AnimatedStatCard
              key={key}
              label={c.label}
              value={c.value}
              href={c.href}
              tip={c.tip}
              idx={idx}
              total={order.length}
              isDragging={dragKey === key}
              isDropTarget={dropKey === key && dragKey !== key}
              onMove={(delta) => moveCard(idx, delta)}
              onDragStart={() => setDragKey(key)}
              onDragEnd={() => { setDragKey(null); setDropKey(null); }}
              onDragEnter={() => setDropKey(key)}
              onDragLeave={() => setDropKey((cur) => (cur === key ? null : cur))}
              onDropCard={() => { setDropKey(null); dropOn(key); }}
              moveLeftLabel={t('ocMoveLeft')}
              moveRightLabel={t('ocMoveRight')}
            />
          );
        })}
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
                    <span className={`oc-chip ${p.daysLeft <= 3 ? 'oc-chip-warn' : ''}`}>
                      {p.daysLeft <= 3 ? `${t('ocExpiringSoon')} · ` : ''}
                      {t('ocDaysLeftShort', { count: p.daysLeft })}
                    </span>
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
