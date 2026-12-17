'use client';

import React, { useEffect, useState } from 'react';
import { api } from '@/lib/api';
import { useI18n } from '@/lib/i18n';
import { CloseIcon, DownloadIcon } from '@/components/ui/Icons';
import { HoldToConfirmButton, ProgressButton } from '@/components/ui/MotionPrimitives';
import { notifyOwnerToast } from '@/components/owner/ownerUi';

export type DeleteEntityType = 'INSTITUTION' | 'USER' | 'STUDENT' | 'ATTENDANCE' | 'PILOT' | 'PAYMENT';

export type DeleteTarget = {
  entityType: DeleteEntityType;
  entityId?: number;
  entityIds?: number[];
};

export async function downloadInstitutionExport(tenantId: number) {
  const blob = await api.ownerExportInstitution(tenantId);
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = `institution-${tenantId}-export.zip`;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

/**
 * Safeguarded owner delete dialog:
 * (1) loads preview row counts,
 * (2) offers Export data first (ZIP) for institutions,
 * (3) requires exact typed name (or "DELETE N ITEMS" for bulk),
 * (4) requires password or TOTP re-authentication.
 */
export function OwnerDeleteModal({
  target,
  onClose,
  onDeleted,
}: {
  target: DeleteTarget | null;
  onClose: () => void;
  onDeleted: (result: any) => void;
}) {
  const { t } = useI18n();
  const [preview, setPreview] = useState<any>(null);
  const [previewErr, setPreviewErr] = useState('');
  const [loadingPreview, setLoadingPreview] = useState(false);
  const [confirmName, setConfirmName] = useState('');
  const [authMode, setAuthMode] = useState<'password' | 'code'>('password');
  const [password, setPassword] = useState('');
  const [code, setCode] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [exporting, setExporting] = useState(false);
  const [err, setErr] = useState('');

  useEffect(() => {
    if (!target) return;
    setPreview(null);
    setPreviewErr('');
    setConfirmName('');
    setPassword('');
    setCode('');
    setErr('');
    setLoadingPreview(true);
    api.ownerTrashPreview(target.entityType, target.entityId, target.entityIds)
      .then((d) => setPreview(d))
      .catch((e) => setPreviewErr(e instanceof Error ? e.message : 'Preview failed'))
      .finally(() => setLoadingPreview(false));
  }, [target]);

  if (!target) return null;

  const isSingleInstitution =
    target.entityType === 'INSTITUTION' &&
    target.entityId != null &&
    (!target.entityIds || target.entityIds.length <= 1);
  const expectedConfirm: string = preview?.confirmText || preview?.displayName || '';
  const countEntries = Object.entries((preview?.counts as Record<string, unknown>) || {})
    .filter(([k]) => !k.startsWith('_'));

  async function handleExport() {
    if (!target?.entityId) return;
    setExporting(true);
    setErr('');
    try {
      await downloadInstitutionExport(target.entityId);
      notifyOwnerToast(t('ocExportDone'));
    } catch (e) {
      setErr(e instanceof Error ? e.message : 'Export failed');
    } finally {
      setExporting(false);
    }
  }

  async function executeSoftDelete() {
    if (!target || !preview) return;
    setErr('');
    if (confirmName.trim() !== expectedConfirm) {
      setErr(t('ocConfirmMismatch'));
      return;
    }
    const pwd = authMode === 'password' ? password : '';
    const totp = authMode === 'code' ? code.trim() : '';
    if (!pwd && !totp) {
      setErr(t('ocReauthRequired'));
      return;
    }
    setSubmitting(true);
    try {
      const res = await api.ownerTrashSoftDelete({
        entityType: target.entityType,
        entityId: target.entityId,
        entityIds: target.entityIds,
        confirmName: confirmName.trim(),
        password: pwd || undefined,
        code: totp || undefined,
      });
      const firstId: number | undefined = res?.items?.[0]?.id;
      const groupKey: string | undefined = res?.items?.[0]?.groupKey;
      notifyOwnerToast(t('ocMovedToTrashToast'), 'ok', firstId ? {
        label: t('ocUndo'),
        onClick: async () => {
          try {
            if (groupKey) await api.ownerTrashUndoGroup(groupKey);
            else await api.ownerTrashUndo(firstId);
            notifyOwnerToast(t('ocRestoredToast'));
            onDeleted({ restored: true });
          } catch (undoErr) {
            notifyOwnerToast(undoErr instanceof Error ? undoErr.message : 'Undo failed', 'error');
          }
        },
      } : undefined);
      onDeleted(res);
      onClose();
    } catch (submitErr) {
      setErr(submitErr instanceof Error ? submitErr.message : 'Delete failed');
    } finally {
      setSubmitting(false);
    }
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    await executeSoftDelete();
  }

  return (
    <div className="oc-modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="oc-delete-modal-title" onClick={onClose}>
      <form className="oc-modal" onSubmit={handleSubmit} onClick={(e) => e.stopPropagation()}>
        <div className="oc-modal-head">
          <h2 id="oc-delete-modal-title">{t('ocDeleteTitle')}</h2>
          <button type="button" className="cs-palette-close-btn" onClick={onClose} aria-label={t('ocCloseMenu')}>
            <CloseIcon size={16} />
          </button>
        </div>

        <p className="oc-muted" style={{ margin: 0 }}>{t('ocDeleteWarning7d')}</p>

        {loadingPreview && <div className="oc-muted">{t('ocPreviewLoading')}</div>}
        {previewErr && <div className="oc-banner oc-banner-error" role="alert">{previewErr}</div>}

        {preview && (
          <>
            <div className="oc-preview-box">
              <strong>{preview.displayName}</strong>
              <span className="oc-muted">{t('ocPreviewCounts')}</span>
              <div className="oc-preview-grid">
                {countEntries.map(([k, v]) => (
                  <div key={k}>
                    <span className="oc-muted">{k}: </span>
                    <strong>{String(v)}</strong>
                  </div>
                ))}
              </div>
            </div>

            {isSingleInstitution && (
              <div>
                <ProgressButton
                  type="button"
                  className="oc-btn oc-btn-sm"
                  onClick={handleExport}
                  busy={exporting}
                  busyLabel={t('ocExportDataFirst')}
                >
                  <DownloadIcon size={14} />
                  <span>{t('ocExportDataFirst')}</span>
                </ProgressButton>
              </div>
            )}

            <div className="oc-field">
              <label htmlFor="oc-delete-confirm">
                {t('ocConfirmTypeLabel', { text: expectedConfirm })}
              </label>
              <input
                id="oc-delete-confirm"
                className="oc-input"
                value={confirmName}
                onChange={(e) => setConfirmName(e.target.value)}
                placeholder={expectedConfirm}
                autoComplete="off"
              />
            </div>

            <div className="oc-field">
              <label>{t('ocReauthLabel')}</label>
              <div className="oc-tabs" style={{ marginBottom: 4 }}>
                <button
                  type="button"
                  className={`oc-tab ${authMode === 'password' ? 'is-active' : ''}`}
                  onClick={() => setAuthMode('password')}
                >
                  {t('ocReauthPasswordTab')}
                </button>
                <button
                  type="button"
                  className={`oc-tab ${authMode === 'code' ? 'is-active' : ''}`}
                  onClick={() => setAuthMode('code')}
                >
                  {t('ocReauthTotpTab')}
                </button>
              </div>
              {authMode === 'password' ? (
                <input
                  id="oc-delete-password"
                  type="password"
                  className="oc-input"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder={t('ocReauthPasswordPh')}
                  autoComplete="current-password"
                />
              ) : (
                <input
                  id="oc-delete-totp"
                  type="text"
                  className="oc-input"
                  value={code}
                  onChange={(e) => setCode(e.target.value)}
                  placeholder={t('ocReauthTotpPh')}
                  autoComplete="one-time-code"
                />
              )}
            </div>
          </>
        )}

        {err && <div className="oc-banner oc-banner-error" role="alert" style={{ margin: 0 }}>{err}</div>}

        <div className="oc-modal-actions">
          <button type="button" className="oc-btn" onClick={onClose}>{t('cpVerbClose')}</button>
          <HoldToConfirmButton
            variant="danger"
            holdHint={t('holdToConfirm')}
            disabled={submitting || !preview || !!previewErr}
            onConfirm={executeSoftDelete}
          >
            {t('ocMoveToTrashBtn')}
          </HoldToConfirmButton>
        </div>
      </form>
    </div>
  );
}
