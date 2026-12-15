'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { api } from '@/lib/api';
import { useI18n } from '@/lib/i18n';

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

  const reload = useCallback(() => {
    let active = true;
    setLoading(true);
    setError('');
    ownerGet<T>(path)
      .then((d) => { if (active) setData(d); })
      .catch((e) => { if (active) setError(e instanceof Error ? e.message : 'Failed to load'); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [path]); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => { return reload(); }, [reload, ...deps]);

  return { data, loading, error, reload };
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
  const { t } = useI18n();
  return <p className="oc-loading" role="status">{t('commonLoading')}</p>;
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
