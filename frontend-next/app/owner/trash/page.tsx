'use client';

import React, { useCallback, useEffect, useState } from 'react';
import { api } from '@/lib/api';
import { useI18n } from '@/lib/i18n';
import { CloseIcon, DownloadIcon } from '@/components/ui/Icons';
import { HoldToConfirmButton } from '@/components/ui/MotionPrimitives';
import { LastUpdatedBar, OwnerError, OwnerLoading, fmtDateTime, notifyOwnerToast } from '@/components/owner/ownerUi';
import { downloadInstitutionExport } from '@/components/owner/OwnerDeleteModal';

type TrashRow = {
  id: number;
  entityType: string;
  entityId: number;
  groupKey: string | null;
  displayName: string;
  tenantId: number | null;
  counts: Record<string, unknown>;
  deletedAt: string | null;
  purgeAfter: string | null;
  status: 'TRASHED' | 'RESTORED' | 'PURGED';
};

export default function OwnerTrashPage() {
  const { t } = useI18n();
  const [statusFilter, setStatusFilter] = useState<'TRASHED' | 'RESTORED' | 'PURGED' | 'ALL'>('TRASHED');
  const [items, setItems] = useState<TrashRow[] | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [lastUpdated, setLastUpdated] = useState<Date | null>(null);
  const [purgeTarget, setPurgeTarget] = useState<TrashRow | null>(null);
  const [authMode, setAuthMode] = useState<'password' | 'code'>('password');
  const [password, setPassword] = useState('');
  const [code, setCode] = useState('');
  const [purgeErr, setPurgeErr] = useState('');
  const [purging, setPurging] = useState(false);
  const [collapsingId, setCollapsingId] = useState<number | null>(null);

  const load = useCallback(() => {
    setLoading(true);
    setError('');
    api.ownerTrash(statusFilter)
      .then((d) => {
        setItems(d.items || []);
        setLastUpdated(new Date());
      })
      .catch((e) => setError(e instanceof Error ? e.message : 'Failed to load'))
      .finally(() => setLoading(false));
  }, [statusFilter]);

  useEffect(() => { load(); }, [load]);

  async function handleUndo(row: TrashRow) {
    try {
      if (row.groupKey) {
        await api.ownerTrashUndoGroup(row.groupKey);
      } else {
        await api.ownerTrashUndo(row.id);
      }
      notifyOwnerToast(t('ocRestoredToast'));
      setCollapsingId(row.id);
      window.setTimeout(() => {
        setCollapsingId(null);
        load();
      }, 200);
    } catch (e) {
      notifyOwnerToast(e instanceof Error ? e.message : 'Undo failed', 'error');
    }
  }

  async function executePurge() {
    if (!purgeTarget) return;
    setPurgeErr('');
    const pwd = authMode === 'password' ? password : '';
    const totp = authMode === 'code' ? code.trim() : '';
    if (!pwd && !totp) {
      setPurgeErr(t('ocReauthRequired'));
      return;
    }
    setPurging(true);
    try {
      const targetId = purgeTarget.id;
      const res = await api.ownerTrashPurge(targetId, pwd || undefined, totp || undefined);
      notifyOwnerToast(t('ocPurgedToast', { objects: res.objectsRemoved ?? 0 }));
      setPurgeTarget(null);
      setPassword('');
      setCode('');
      setCollapsingId(targetId);
      window.setTimeout(() => {
        setCollapsingId(null);
        load();
      }, 200);
    } catch (err) {
      setPurgeErr(err instanceof Error ? err.message : 'Purge failed');
    } finally {
      setPurging(false);
    }
  }

  async function handlePurgeSubmit(e: React.FormEvent) {
    e.preventDefault();
    await executePurge();
  }

  function formatCounts(counts: Record<string, unknown> | undefined) {
    if (!counts) return '—';
    const parts = Object.entries(counts)
      .filter(([k]) => !k.startsWith('_'))
      .map(([k, v]) => `${k}: ${String(v)}`);
    return parts.length ? parts.join(', ') : '—';
  }

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <h1>{t('ocNavTrash')}</h1>
          <p className="oc-sub">{t('ocTrashSub')}</p>
        </div>
        <LastUpdatedBar lastUpdated={lastUpdated} loading={loading} onRefresh={load} />
      </header>

      <div className="oc-tabs" role="tablist">
        {([
          ['TRASHED', 'ocTrashFilterTrashed'],
          ['RESTORED', 'ocTrashFilterRestored'],
          ['PURGED', 'ocTrashFilterPurged'],
          ['ALL', 'ocTrashFilterAll'],
        ] as const).map(([key, labelKey]) => (
          <button
            key={key}
            type="button"
            role="tab"
            aria-selected={statusFilter === key}
            className={`oc-tab ${statusFilter === key ? 'is-active' : ''}`}
            onClick={() => setStatusFilter(key)}
          >
            {t(labelKey)}
          </button>
        ))}
      </div>

      {error ? <OwnerError error={error} onRetry={load} /> : loading || !items ? <OwnerLoading /> : (
        items.length === 0 ? (
          <div className="oc-panel">
            <p className="oc-muted" style={{ margin: 0 }}>{t('ocTrashEmpty')}</p>
          </div>
        ) : (
          <div className="oc-table-wrap">
            <table className="oc-table oc-table-sticky">
              <thead>
                <tr>
                  <th>{t('ocTrashType')}</th>
                  <th>{t('ocTrashItem')}</th>
                  <th>{t('ocTrashCounts')}</th>
                  <th>{t('ocTrashDeletedAt')}</th>
                  <th>{t('ocTrashPurgeAfter')}</th>
                  <th>{t('ocTrashStatus')}</th>
                  <th></th>
                </tr>
              </thead>
              <tbody>
                {items.map((row) => (
                  <tr key={row.id} className={collapsingId === row.id ? 'cs-delete-collapsing' : undefined}>
                    <td><span className="oc-chip">{row.entityType}</span></td>
                    <td><strong>{row.displayName || `#${row.entityId}`}</strong></td>
                    <td className="oc-muted">{formatCounts(row.counts)}</td>
                    <td>{fmtDateTime(row.deletedAt)}</td>
                    <td>{fmtDateTime(row.purgeAfter)}</td>
                    <td>
                      <span className={`oc-chip ${row.status === 'RESTORED' ? 'oc-chip-ok' : row.status === 'PURGED' ? 'oc-chip-bad' : 'oc-chip-warn'}`}>
                        {row.status}
                      </span>
                    </td>
                    <td className="oc-row-actions">
                      {row.status === 'TRASHED' && (
                        <>
                          {row.entityType === 'INSTITUTION' && (
                            <button
                              type="button"
                              className="oc-btn oc-btn-sm"
                              onClick={() => downloadInstitutionExport(row.entityId).then(() => notifyOwnerToast(t('ocExportDone')))}
                            >
                              <DownloadIcon size={14} />
                              <span>{t('ocExportDataFirst')}</span>
                            </button>
                          )}
                          <button type="button" className="oc-btn oc-btn-sm oc-btn-primary" onClick={() => handleUndo(row)}>
                            {t('ocUndo')}
                          </button>
                          <button
                            type="button"
                            className="oc-btn oc-btn-sm oc-btn-danger"
                            onClick={() => { setPurgeTarget(row); setPurgeErr(''); setPassword(''); setCode(''); }}
                          >
                            {t('ocPurgeNowBtn')}
                          </button>
                        </>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )
      )}

      {purgeTarget && (
        <div className="oc-modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="oc-purge-modal-title" onClick={() => setPurgeTarget(null)}>
          <form className="oc-modal" onSubmit={handlePurgeSubmit} onClick={(e) => e.stopPropagation()}>
            <div className="oc-modal-head">
              <h2 id="oc-purge-modal-title">{t('ocPurgeNowTitle')}</h2>
              <button type="button" className="cs-palette-close-btn" onClick={() => setPurgeTarget(null)} aria-label={t('ocCloseMenu')}>
                <CloseIcon size={16} />
              </button>
            </div>
            <p className="oc-muted" style={{ margin: 0 }}>{t('ocPurgeWarning')}</p>
            <div className="oc-preview-box">
              <strong>{purgeTarget.displayName}</strong>
              <span className="oc-muted">{formatCounts(purgeTarget.counts)}</span>
            </div>
            {purgeTarget.entityType === 'INSTITUTION' && (
              <div>
                <button
                  type="button"
                  className="oc-btn oc-btn-sm"
                  onClick={() => downloadInstitutionExport(purgeTarget.entityId).then(() => notifyOwnerToast(t('ocExportDone')))}
                >
                  <DownloadIcon size={14} />
                  <span>{t('ocExportDataFirst')}</span>
                </button>
              </div>
            )}
            <div className="oc-field">
              <label>{t('ocReauthLabel')}</label>
              <div className="oc-tabs" style={{ marginBottom: 4 }}>
                <button type="button" className={`oc-tab ${authMode === 'password' ? 'is-active' : ''}`} onClick={() => setAuthMode('password')}>
                  {t('ocReauthPasswordTab')}
                </button>
                <button type="button" className={`oc-tab ${authMode === 'code' ? 'is-active' : ''}`} onClick={() => setAuthMode('code')}>
                  {t('ocReauthTotpTab')}
                </button>
              </div>
              {authMode === 'password' ? (
                <input
                  type="password"
                  className="oc-input"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder={t('ocReauthPasswordPh')}
                  autoComplete="current-password"
                />
              ) : (
                <input
                  type="text"
                  className="oc-input"
                  value={code}
                  onChange={(e) => setCode(e.target.value)}
                  placeholder={t('ocReauthTotpPh')}
                  autoComplete="one-time-code"
                />
              )}
            </div>
            {purgeErr && <div className="oc-banner oc-banner-error" role="alert" style={{ margin: 0 }}>{purgeErr}</div>}
            <div className="oc-modal-actions">
              <button type="button" className="oc-btn" onClick={() => setPurgeTarget(null)}>{t('cpVerbClose')}</button>
              <HoldToConfirmButton
                variant="danger"
                holdHint={t('holdToConfirm')}
                disabled={purging}
                onConfirm={executePurge}
              >
                {t('ocPurgeNowBtn')}
              </HoldToConfirmButton>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
