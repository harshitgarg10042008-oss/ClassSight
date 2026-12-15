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

export function useCountUp(target: number, durationMs = 450): number {
  const [val, setVal] = useState(target);
  useEffect(() => {
    if (typeof window === 'undefined') return;
    if (window.matchMedia?.('(prefers-reduced-motion: reduce)').matches) {
      setVal(target);
      return;
    }
    let raf = 0;
    const start = performance.now();
    const tick = (now: number) => {
      const p = Math.min(1, (now - start) / durationMs);
      setVal(Math.round(target * (1 - Math.pow(1 - p, 3))));
      if (p < 1) raf = requestAnimationFrame(tick);
      else setVal(target);
    };
    raf = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf);
  }, [target, durationMs]);
  return val;
}

export function LastUpdatedBar({ lastUpdated, loading, onRefresh }: { lastUpdated: Date | null; loading?: boolean; onRefresh: () => void }) {
  const { t } = useI18n();
  const [autoRefresh, setAutoRefresh] = useState(false);

  useEffect(() => {
    if (!autoRefresh) return;
    const id = window.setInterval(onRefresh, 30000);
    return () => window.clearInterval(id);
  }, [autoRefresh, onRefresh]);

  const timeText = lastUpdated
    ? lastUpdated.toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit', second: '2-digit' })
    : '—';
  return (
    <div className="oc-updated-bar">
      <span className="oc-muted">{t('ocLastUpdated', { time: timeText })}</span>
      <button
        type="button"
        className={`oc-btn oc-btn-sm ${autoRefresh ? 'oc-btn-primary' : ''}`}
        aria-pressed={autoRefresh}
        onClick={() => setAutoRefresh((v) => !v)}
      >
        {autoRefresh ? t('ocAutoRefreshOn') : t('ocAutoRefresh')}
      </button>
      <button type="button" className="oc-btn oc-btn-sm" onClick={onRefresh} disabled={loading} aria-label={t('ocRefresh')}>
        <RefreshIcon size={14} />
        <span>{t('ocRefresh')}</span>
      </button>
    </div>
  );
}

export type SavedFilterView<F> = { id: string; name: string; filters: F };

export function OwnerTableTools<F>({
  storageKey,
  columns,
  hiddenCols,
  onToggleCol,
  currentFilters,
  onApplyFilters,
}: {
  storageKey: string;
  columns: { key: string; label: string }[];
  hiddenCols: string[];
  onToggleCol: (key: string) => void;
  currentFilters: F;
  onApplyFilters: (filters: F) => void;
}) {
  const { t } = useI18n();
  const [colOpen, setColOpen] = useState(false);
  const [viewName, setViewName] = useState('');
  const [views, setViews] = useState<SavedFilterView<F>[]>([]);

  useEffect(() => {
    try {
      const raw = localStorage.getItem(`${storageKey}:views`);
      if (raw) setViews(JSON.parse(raw));
    } catch {}
  }, [storageKey]);

  function persistViews(next: SavedFilterView<F>[]) {
    setViews(next);
    try { localStorage.setItem(`${storageKey}:views`, JSON.stringify(next)); } catch {}
  }

  function saveView(e: React.FormEvent) {
    e.preventDefault();
    const name = viewName.trim();
    if (!name) return;
    persistViews([...views.filter((v) => v.name !== name), { id: String(Date.now()), name, filters: currentFilters }]);
    setViewName('');
  }

  return (
    <div className="oc-table-tools">
      <div className="oc-saved-views">
        <form onSubmit={saveView} style={{ display: 'inline-flex', gap: 6, alignItems: 'center' }}>
          <input
            className="oc-input"
            style={{ maxWidth: 150, padding: '5px 10px', fontSize: 12.5 }}
            placeholder={t('ocViewNamePh')}
            value={viewName}
            onChange={(e) => setViewName(e.target.value)}
            aria-label={t('ocViewNamePh')}
          />
          <button type="submit" className="oc-btn oc-btn-sm">{t('ocSaveView')}</button>
        </form>
        {views.map((v) => (
          <span key={v.id} className="oc-view-chip">
            <button type="button" onClick={() => onApplyFilters(v.filters)}>{v.name}</button>
            <button
              type="button"
              aria-label={`Remove ${v.name}`}
              onClick={() => persistViews(views.filter((x) => x.id !== v.id))}
            >
              ×
            </button>
          </span>
        ))}
      </div>

      <div className="oc-col-menu-wrap">
        <button
          type="button"
          className="oc-btn oc-btn-sm"
          aria-expanded={colOpen}
          onClick={() => setColOpen((v) => !v)}
        >
          {t('ocColumns')}
        </button>
        {colOpen && (
          <div className="oc-col-menu" role="group" aria-label={t('ocColumns')}>
            {columns.map((c) => (
              <label key={c.key}>
                <input
                  type="checkbox"
                  checked={!hiddenCols.includes(c.key)}
                  onChange={() => onToggleCol(c.key)}
                />
                <span>{c.label}</span>
              </label>
            ))}
          </div>
        )}
      </div>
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
