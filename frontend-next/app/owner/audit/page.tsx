'use client';

import React, { Suspense, useCallback, useEffect, useState } from 'react';
import { useSearchParams } from 'next/navigation';
import { api } from '@/lib/api';
import { useI18n } from '@/lib/i18n';
import { CloseIcon, DownloadIcon } from '@/components/ui/Icons';
import { HoldToConfirmButton, ProgressButton } from '@/components/ui/MotionPrimitives';
import { LastUpdatedBar, OwnerError, OwnerLoading, Pager, fmtDateTime, notifyOwnerToast } from '@/components/owner/ownerUi';

type LogType = 'AUDIT_LOG' | 'LOGIN_HISTORY' | 'USAGE_ERRORS' | 'EMAIL_OUTBOX' | 'WEBHOOK_LOGS';

type LogRow = {
  type: string;
  id: number;
  actorId: number | null;
  actor: string | null;
  action: string;
  entityType: string;
  entityId: number | null;
  tenantId: number | null;
  ts: string;
  permanent: boolean;
};

type RetentionRow = { logType: string; retentionDays: number | null; updatedAt: string | null };

const LOG_TABS: { key: LogType; labelKey: 'ocLogTabAudit' | 'ocLogTabLogin' | 'ocLogTabErrors' | 'ocLogTabEmail' | 'ocLogTabWebhooks' }[] = [
  { key: 'AUDIT_LOG', labelKey: 'ocLogTabAudit' },
  { key: 'LOGIN_HISTORY', labelKey: 'ocLogTabLogin' },
  { key: 'USAGE_ERRORS', labelKey: 'ocLogTabErrors' },
  { key: 'EMAIL_OUTBOX', labelKey: 'ocLogTabEmail' },
  { key: 'WEBHOOK_LOGS', labelKey: 'ocLogTabWebhooks' },
];

function AuditLogsContent() {
  const { t } = useI18n();
  const searchParams = useSearchParams();
  const initialType = (searchParams.get('type') || 'AUDIT_LOG').toUpperCase() as LogType;
  const validInitial = LOG_TABS.some((x) => x.key === initialType) ? initialType : 'AUDIT_LOG';

  const [logType, setLogType] = useState<LogType>(validInitial);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [actor, setActor] = useState('');
  const [action, setAction] = useState('');
  const [tenantId, setTenantId] = useState('');
  const [applied, setApplied] = useState({ from: '', to: '', actor: '', action: '', tenantId: '' });
  const [page, setPage] = useState(0);
  const size = 25;

  const [data, setData] = useState<{ items: LogRow[]; total: number; page: number; size: number } | null>(null);
  const [institutions, setInstitutions] = useState<{ id: number; name: string }[]>([]);
  const [retention, setRetention] = useState<RetentionRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [lastUpdated, setLastUpdated] = useState<Date | null>(null);

  // Clear logs dialog state
  const [clearOpen, setClearOpen] = useState(searchParams.get('openClear') === '1');
  const [clearType, setClearType] = useState<LogType>(validInitial);
  const [cutoffMode, setCutoffMode] = useState<'30d' | '90d' | '180d' | 'custom' | 'all'>('30d');
  const [cutoffDate, setCutoffDate] = useState('');
  const [previewCount, setPreviewCount] = useState<number | null>(null);
  const [previewErr, setPreviewErr] = useState('');
  const [confirmText, setConfirmText] = useState('');
  const [authMode, setAuthMode] = useState<'password' | 'code'>('password');
  const [password, setPassword] = useState('');
  const [code, setCode] = useState('');
  const [clearErr, setClearErr] = useState('');
  const [clearing, setClearing] = useState(false);
  const [exportingCsv, setExportingCsv] = useState(false);

  const load = useCallback(() => {
    setLoading(true);
    setError('');
    api.ownerLogs({
      type: logType,
      from: applied.from || undefined,
      to: applied.to || undefined,
      actor: applied.actor || undefined,
      action: applied.action || undefined,
      tenantId: applied.tenantId || undefined,
      page,
      size,
    })
      .then((d) => {
        setData(d);
        setLastUpdated(new Date());
      })
      .catch((e) => setError(e instanceof Error ? e.message : 'Failed to load'))
      .finally(() => setLoading(false));
  }, [logType, applied, page]);

  const loadMeta = useCallback(() => {
    api.ownerInstitutions({ page: 0, size: 100 })
      .then((d) => setInstitutions(d.items || []))
      .catch(() => {});
    api.ownerLogsRetention()
      .then((r) => setRetention(r || []))
      .catch(() => {});
  }, []);

  useEffect(() => { load(); }, [load]);
  useEffect(() => { loadMeta(); }, [loadMeta]);

  useEffect(() => {
    if (!clearOpen) return;
    if (cutoffMode === 'custom' && !cutoffDate) {
      setPreviewCount(null);
      return;
    }
    setPreviewErr('');
    api.ownerLogsClearPreview(clearType, cutoffMode, cutoffDate || undefined)
      .then((d) => setPreviewCount(typeof d.count === 'number' ? d.count : 0))
      .catch((e) => setPreviewErr(e instanceof Error ? e.message : 'Preview failed'));
  }, [clearOpen, clearType, cutoffMode, cutoffDate]);

  async function downloadCsv(customCutoffMode?: string, customCutoffDate?: string, typeOverride?: LogType) {
    setExportingCsv(true);
    try {
      const targetType = typeOverride ?? logType;
      const blob = await api.ownerLogsExportCsv({
        type: targetType,
        from: applied.from || undefined,
        to: applied.to || undefined,
        actor: applied.actor || undefined,
        action: applied.action || undefined,
        tenantId: applied.tenantId || undefined,
        cutoffMode: customCutoffMode,
        cutoffDate: customCutoffDate,
      });
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `owner-logs-${targetType.toLowerCase()}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
    } catch (e) {
      notifyOwnerToast(e instanceof Error ? e.message : 'CSV export failed', 'error');
    } finally {
      setExportingCsv(false);
    }
  }

  async function executeClearLogs() {
    setClearErr('');
    if (cutoffMode === 'all' && confirmText.trim() !== 'CLEAR ALL') {
      setClearErr(t('ocClearAllLabel'));
      return;
    }
    const pwd = authMode === 'password' ? password : '';
    const totp = authMode === 'code' ? code.trim() : '';
    if (!pwd && !totp) {
      setClearErr(t('ocReauthRequired'));
      return;
    }
    setClearing(true);
    try {
      const res = await api.ownerLogsClear({
        logType: clearType,
        cutoffMode,
        cutoffDate: cutoffMode === 'custom' ? cutoffDate : undefined,
        confirmText: cutoffMode === 'all' ? confirmText.trim() : undefined,
        password: pwd || undefined,
        code: totp || undefined,
      });
      notifyOwnerToast(t('ocClearSuccessToast', { count: res.deletedCount ?? 0 }));
      setClearOpen(false);
      setPassword('');
      setCode('');
      setConfirmText('');
      load();
    } catch (err) {
      setClearErr(err instanceof Error ? err.message : 'Clear logs failed');
    } finally {
      setClearing(false);
    }
  }

  async function handleClearSubmit(e: React.FormEvent) {
    e.preventDefault();
    await executeClearLogs();
  }

  async function saveRetention(type: string, days: number | null) {
    try {
      await api.ownerLogsUpdateRetention(type, days);
      notifyOwnerToast(t('ocRetentionSaved'));
      loadMeta();
    } catch (err) {
      notifyOwnerToast(err instanceof Error ? err.message : 'Update failed', 'error');
    }
  }

  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <h1>{t('ocNavAudit')}</h1>
          <p className="oc-sub">{t('ocAuditSub')}</p>
        </div>
        <div className="oc-row-actions">
          <ProgressButton type="button" className="oc-btn oc-btn-sm" busy={exportingCsv} busyLabel={t('ocLogExportCsv')} onClick={() => downloadCsv()}>
            <DownloadIcon size={14} />
            <span>{t('ocLogExportCsv')}</span>
          </ProgressButton>
          <button
            type="button"
            className="oc-btn oc-btn-sm oc-btn-danger"
            onClick={() => {
              setClearType(logType);
              setClearErr('');
              setPassword('');
              setCode('');
              setConfirmText('');
              setClearOpen(true);
            }}
          >
            {t('ocClearLogsBtn')}
          </button>
          <LastUpdatedBar lastUpdated={lastUpdated} loading={loading} onRefresh={load} />
        </div>
      </header>

      <div className="oc-tabs" role="tablist">
        {LOG_TABS.map((tab) => (
          <button
            key={tab.key}
            type="button"
            role="tab"
            aria-selected={logType === tab.key}
            className={`oc-tab ${logType === tab.key ? 'is-active' : ''}`}
            onClick={() => { setLogType(tab.key); setPage(0); }}
          >
            {t(tab.labelKey)}
          </button>
        ))}
      </div>

      <p className="oc-muted" style={{ marginTop: 0, marginBottom: 12 }}>
        {t('ocClearPermanentNotice')}
      </p>

      <form
        className="oc-filters"
        onSubmit={(e) => {
          e.preventDefault();
          setApplied({ from, to, actor, action, tenantId });
          setPage(0);
        }}
      >
        <input type="date" className="oc-input" value={from} onChange={(e) => setFrom(e.target.value)} aria-label="From date" />
        <input type="date" className="oc-input" value={to} onChange={(e) => setTo(e.target.value)} aria-label="To date" />
        <input className="oc-input" placeholder={t('ocLogActorPh')} value={actor} onChange={(e) => setActor(e.target.value)} aria-label={t('ocThActor')} />
        <input className="oc-input" placeholder={t('ocAuditFilterPh')} value={action} onChange={(e) => setAction(e.target.value)} aria-label={t('ocAuditFilterAria')} />
        <select className="oc-input" value={tenantId} onChange={(e) => setTenantId(e.target.value)} aria-label={t('ocThInstitution')}>
          <option value="">{t('ocLogAllInstitutions')}</option>
          {institutions.map((i) => (
            <option key={i.id} value={i.id}>{i.name}</option>
          ))}
        </select>
        <button type="submit" className="oc-btn oc-btn-primary">{t('ocFilter')}</button>
      </form>

      {error ? <OwnerError error={error} onRetry={load} /> : loading || !data ? <OwnerLoading /> : (
        <>
          <div className="oc-table-wrap" style={{ marginBottom: 18 }}>
            <table className="oc-table oc-table-sticky">
              <thead>
                <tr>
                  <th>{t('ocThTime')}</th>
                  <th>{t('ocThActor')}</th>
                  <th>{t('ocThAction')}</th>
                  <th>{t('ocThEntity')}</th>
                  <th>{t('ocThTenant')}</th>
                </tr>
              </thead>
              <tbody>
                {data.items.map((a) => (
                  <tr key={`${a.type}-${a.id}`}>
                    <td>{fmtDateTime(a.ts)}</td>
                    <td>{a.actor ?? t('ocSystem')}</td>
                    <td>
                      <code>{a.action}</code>
                      {a.permanent && (
                        <span className="oc-chip oc-chip-ok" style={{ marginLeft: 8 }}>{t('ocPermanentRowBadge')}</span>
                      )}
                    </td>
                    <td>{a.entityType}{a.entityId ? ` #${a.entityId}` : ''}</td>
                    <td>{a.tenantId ?? '—'}</td>
                  </tr>
                ))}
                {data.items.length === 0 && <tr><td colSpan={5} className="oc-muted">{t('ocNoAudit')}</td></tr>}
              </tbody>
            </table>
          </div>
          <Pager page={data.page} size={data.size} total={data.total} onPage={setPage} />
        </>
      )}

      {/* Optional Automatic Retention Settings */}
      <section className="oc-panel" style={{ marginTop: 20 }}>
        <h2>{t('ocRetentionTitle')}</h2>
        <p className="oc-muted" style={{ marginTop: 0 }}>{t('ocRetentionSub')}</p>
        <div className="oc-table-wrap">
          <table className="oc-table">
            <thead>
              <tr><th>Log type</th><th>Retention</th></tr>
            </thead>
            <tbody>
              {retention.map((r) => (
                <tr key={r.logType}>
                  <td><strong>{r.logType}</strong></td>
                  <td>
                    <select
                      className="oc-input"
                      style={{ maxWidth: 220 }}
                      aria-label={`Retention for ${r.logType}`}
                      value={r.retentionDays == null ? '' : String(r.retentionDays)}
                      onChange={(e) => saveRetention(r.logType, e.target.value ? Number(e.target.value) : null)}
                    >
                      <option value="">{t('ocRetentionKeepForever')}</option>
                      <option value="30">{t('ocRetentionDaysSuffix', { days: 30 })}</option>
                      <option value="90">{t('ocRetentionDaysSuffix', { days: 90 })}</option>
                      <option value="180">{t('ocRetentionDaysSuffix', { days: 180 })}</option>
                      <option value="365">{t('ocRetentionDaysSuffix', { days: 365 })}</option>
                    </select>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>

      {/* Clear Logs Safeguarded Modal */}
      {clearOpen && (
        <div className="oc-modal-backdrop" role="dialog" aria-modal="true" aria-labelledby="oc-clear-logs-title" onClick={() => setClearOpen(false)}>
          <form className="oc-modal" onSubmit={handleClearSubmit} onClick={(e) => e.stopPropagation()}>
            <div className="oc-modal-head">
              <h2 id="oc-clear-logs-title">{t('ocClearLogsTitle')}</h2>
              <button type="button" className="cs-palette-close-btn" onClick={() => setClearOpen(false)} aria-label={t('ocCloseMenu')}>
                <CloseIcon size={16} />
              </button>
            </div>

            <div className="oc-field">
              <label htmlFor="oc-clear-type">Log type</label>
              <select id="oc-clear-type" className="oc-input" value={clearType} onChange={(e) => setClearType(e.target.value as LogType)}>
                {LOG_TABS.map((tab) => (
                  <option key={tab.key} value={tab.key}>{t(tab.labelKey)}</option>
                ))}
              </select>
            </div>

            <div className="oc-field">
              <label htmlFor="oc-clear-cutoff">{t('ocClearCutoffLabel')}</label>
              <select
                id="oc-clear-cutoff"
                className="oc-input"
                value={cutoffMode}
                onChange={(e) => setCutoffMode(e.target.value as '30d' | '90d' | '180d' | 'custom' | 'all')}
              >
                <option value="30d">{t('ocCutoff30d')}</option>
                <option value="90d">{t('ocCutoff90d')}</option>
                <option value="180d">{t('ocCutoff180d')}</option>
                <option value="custom">{t('ocCutoffCustom')}</option>
                <option value="all">{t('ocCutoffAll')}</option>
              </select>
            </div>

            {cutoffMode === 'custom' && (
              <div className="oc-field">
                <label htmlFor="oc-clear-date">{t('ocCutoffCustom')}</label>
                <input id="oc-clear-date" type="date" required className="oc-input" value={cutoffDate} onChange={(e) => setCutoffDate(e.target.value)} />
              </div>
            )}

            <div className="oc-preview-box">
              <strong>{previewCount != null ? t('ocClearPreviewCount', { count: previewCount }) : '—'}</strong>
              <span className="oc-muted">{t('ocClearPermanentNotice')}</span>
            </div>

            {previewErr && <div className="oc-banner oc-banner-error" role="alert" style={{ margin: 0 }}>{previewErr}</div>}

            <div>
              <button
                type="button"
                className="oc-btn oc-btn-sm"
                onClick={() => downloadCsv(cutoffMode, cutoffDate || undefined, clearType)}
              >
                <DownloadIcon size={14} />
                <span>{t('ocClearExportFirst')}</span>
              </button>
            </div>

            {cutoffMode === 'all' && (
              <div className="oc-field">
                <label htmlFor="oc-clear-phrase">{t('ocClearAllLabel')}</label>
                <input
                  id="oc-clear-phrase"
                  className="oc-input"
                  value={confirmText}
                  onChange={(e) => setConfirmText(e.target.value)}
                  placeholder="CLEAR ALL"
                  autoComplete="off"
                />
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
                  id="oc-clear-password"
                  type="password"
                  className="oc-input"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder={t('ocReauthPasswordPh')}
                  autoComplete="current-password"
                />
              ) : (
                <input
                  id="oc-clear-totp"
                  type="text"
                  className="oc-input"
                  value={code}
                  onChange={(e) => setCode(e.target.value)}
                  placeholder={t('ocReauthTotpPh')}
                  autoComplete="one-time-code"
                />
              )}
            </div>

            {clearErr && <div className="oc-banner oc-banner-error" role="alert" style={{ margin: 0 }}>{clearErr}</div>}

            <div className="oc-modal-actions">
              <button type="button" className="oc-btn" onClick={() => setClearOpen(false)}>{t('cpVerbClose')}</button>
              <HoldToConfirmButton
                variant="danger"
                holdHint={t('holdToConfirm')}
                disabled={clearing}
                onConfirm={executeClearLogs}
              >
                {t('ocClearConfirmBtn')}
              </HoldToConfirmButton>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}

export default function OwnerAuditPage() {
  return (
    <Suspense fallback={<OwnerLoading />}>
      <AuditLogsContent />
    </Suspense>
  );
}
