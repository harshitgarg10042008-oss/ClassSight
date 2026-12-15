'use client';

import React, { useCallback, useEffect, useState } from 'react';
import Link from 'next/link';
import { api } from '@/lib/api';
import { useI18n } from '@/lib/i18n';
import { RefreshIcon } from '@/components/ui/Icons';

/** Emit a toast notification inside the owner console (with optional Undo callback). */
export function notifyOwnerToast(
  message: string,
  tone: 'ok' | 'error' = 'ok',
  action?: { label: string; onClick: () => void },
) {
  if (typeof window === 'undefined') return;
  window.dispatchEvent(new CustomEvent('classsight-owner-toast', { detail: { message, tone, action } }));
}

/** GET helper for /api/owner/** — throws on non-2xx with a friendly message. */
export async function ownerGet<T>(path: string): Promise<T> {
  const res = await api.rawFetch(`/api/owner${path}`);
  if (res.status === 401 || res.status === 403) {
    throw new Error('not-allowed');
  }
  if (!res.ok) {
    throw new Error(`Request failed (${res.status})`);
  }
  return res.json() as Promise<T>;
}

export function useOwnerData<T>(path: string, deps: unknown[] = []) {
  const [data, setData] = useState<T | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [lastUpdated, setLastUpdated] = useState<Date | null>(null);

  const reload = useCallback(() => {
    let active = true;
    setLoading(true);
    setError('');
    ownerGet<T>(path)
      .then((d) => {
        if (active) {
          setData(d);
          setLastUpdated(new Date());
        }
      })
      .catch((e) => { if (active) setError(e instanceof Error ? e.message : 'Failed to load'); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [path]); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => { return reload(); }, [reload, ...deps]);

  return { data, loading, error, reload, lastUpdated };
}

export function LastUpdatedBar({ lastUpdated, loading, onRefresh }: { lastUpdated: Date | null; loading?: boolean; onRefresh: () => void }) {
  const { t } = useI18n();
  const timeText = lastUpdated
    ? lastUpdated.toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit', second: '2-digit' })
    : '—';
  return (
    <div className="oc-updated-bar">
      <span className="oc-muted">{t('ocLastUpdated', { time: timeText })}</span>
      <button type="button" className="oc-btn oc-btn-sm" onClick={onRefresh} disabled={loading} aria-label={t('ocRefresh')}>
        <RefreshIcon size={14} />
        <span>{t('ocRefresh')}</span>
      </button>
    </div>
  );
}

export function OwnerEmptyState({ kind = 'institutions' }: { kind?: 'institutions' | 'pilots' }) {
  const { t } = useI18n();
  const [copied, setCopied] = useState(false);

  function copyLink() {
    const url = `${window.location.origin}/signup`;
    navigator.clipboard?.writeText(url).catch(() => {});
    setCopied(true);
    notifyOwnerToast(t('ocCopiedSignupLink'));
    window.setTimeout(() => setCopied(false), 2500);
  }

  return (
    <div className="oc-empty-card" role="status">
      <strong>{kind === 'pilots' ? t('ocEmptyPilotsTitle') : t('ocEmptyTitle')}</strong>
      <p className="oc-muted" style={{ margin: 0 }}>
        {kind === 'pilots' ? t('ocEmptyPilotsBody') : t('ocEmptyBody')}
      </p>
      <div className="oc-empty-actions">
        <button type="button" className="oc-btn oc-btn-primary" onClick={copyLink}>
          {copied ? t('ocCopiedSignupLink') : t('ocCopySignupLink')}
        </button>
        <Link className="oc-link" href="/docs/pilot">
          {t('ocPilotDocsLink')}
        </Link>
      </div>
    </div>
  );
}

export function OwnerSkeleton({ rows = 4 }: { rows?: number }) {
  const { t } = useI18n();
  return (
    <div className="oc-skeleton-wrap" role="status" aria-label={t('commonLoading')}>
      <span className="sr-only">{t('commonLoading')}</span>
      {Array.from({ length: rows }).map((_, i) => (
        <div key={i} className="oc-skeleton-row" />
      ))}
    </div>
  );
}

export function OwnerError({ error, onRetry }: { error: string; onRetry?: () => void }) {
  const { t } = useI18n();
  if (error === 'not-allowed') {
    return (
      <div className="oc-panel oc-panel-error" role="alert">
        <h2>{t('ocNotAllowed')}</h2>
        <p>{t('ocNotAllowedBody')}</p>
      </div>
    );
  }
  return (
    <div className="oc-panel oc-panel-error" role="alert">
      <h2>{t('ocLoadFail')}</h2>
      <p>{error}</p>
      {onRetry && <button type="button" className="oc-btn" onClick={onRetry}>{t('commonRetry')}</button>}
    </div>
  );
}

export function OwnerLoading() {
  return <OwnerSkeleton rows={4} />;
}

export function fmtDate(v?: string | null) {
  if (!v) return '—';
  const d = new Date(v);
  return Number.isNaN(d.getTime()) ? '—' : d.toLocaleDateString('en-IN', { day: '2-digit', month: 'short', year: 'numeric' });
}

export function fmtDateTime(v?: string | null) {
  if (!v) return '—';
  const d = new Date(v);
  return Number.isNaN(d.getTime()) ? '—' : d.toLocaleString('en-IN', { day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit' });
}

export function fmtInr(v: unknown) {
  const n = typeof v === 'number' ? v : Number(v);
  if (!Number.isFinite(n)) return '—';
  return `₹${n.toLocaleString('en-IN', { maximumFractionDigits: 2 })}`;
}

export type Page<T> = { items: T[]; total: number; page: number; size: number };

export function Pager({ page, size, total, onPage }: { page: number; size: number; total: number; onPage: (p: number) => void }) {
  const { t } = useI18n();
  const pages = Math.max(1, Math.ceil(total / size));
  if (pages <= 1) return null;
  return (
    <div className="oc-pager">
      <button type="button" className="oc-btn" disabled={page <= 0} onClick={() => onPage(page - 1)}>{t('ocPagerPrevious')}</button>
      <span>{t('ocPagerInfo', { page: page + 1, total: pages, count: total })}</span>
      <button type="button" className="oc-btn" disabled={page + 1 >= pages} onClick={() => onPage(page + 1)}>{t('ocPagerNext')}</button>
    </div>
  );
}
