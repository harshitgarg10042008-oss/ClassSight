'use client';

import React, { useState, Suspense } from 'react';
import { useSearchParams } from 'next/navigation';
import { PageLayout } from '@/components/PageLayout';
import { TabNav, TabItem } from '@/components/ui/TabNav';
import { ThemeToggle } from '@/components/ui/ThemeToggle';
import { useApp } from '@/components/AppContext';
import { SettingsIcon, UserIcon, LockIcon, BellIcon, GlobeIcon, CheckIcon } from '@/components/ui/Icons';
import { api, type NotificationPreferences } from '@/lib/api';

function SettingsContent() {
  const searchParams = useSearchParams();
  const initialTab = searchParams.get('tab') || 'profile';

  const [activeTab, setActiveTab] = useState(initialTab);
  const { user, language, setLanguage } = useApp();
  const [savedMsg, setSavedMsg] = useState('');
  const [notificationPreferences, setNotificationPreferences] = useState<NotificationPreferences | null>(null);
  const [notificationError, setNotificationError] = useState('');
  const [notificationMessage, setNotificationMessage] = useState('');
  const [notificationLoading, setNotificationLoading] = useState(false);
  const [notificationLoaded, setNotificationLoaded] = useState(false);

  React.useEffect(() => {
    if (activeTab !== 'notifications' || notificationLoaded || notificationLoading) return;
    setNotificationLoading(true);
    api.getNotificationPreferences()
      .then(setNotificationPreferences)
      .catch((reason) => setNotificationError(reason instanceof Error ? reason.message : 'Could not load notification preferences.'))
      .finally(() => {
        setNotificationLoaded(true);
        setNotificationLoading(false);
      });
  }, [activeTab, notificationLoaded, notificationLoading]);

  async function saveNotificationPreferences(event: React.FormEvent) {
    event.preventDefault();
    if (!notificationPreferences) return;
    setNotificationError('');
    setNotificationMessage('');
    try {
      const { stubChannels: _stubChannels, ...values } = notificationPreferences;
      setNotificationPreferences(await api.updateNotificationPreferences(values));
      setNotificationMessage('Notification preferences saved.');
    } catch (reason) {
      setNotificationError(reason instanceof Error ? reason.message : 'Could not save notification preferences.');
    }
  }

  const tabs: TabItem[] = [
    { id: 'profile', label: 'Faculty Profile' },
    { id: 'security', label: 'Security & Auth' },
    { id: 'notifications', label: 'Notification Preferences' },
    { id: 'appearance', label: 'Appearance & Theme' },
    { id: 'language', label: 'Language & Locale' },
    { id: 'accessibility', label: 'Accessibility' },
  ];

  function handleSave(e: React.FormEvent) {
    e.preventDefault();
    setSavedMsg('Settings updated. Demo mode, nothing was sent.');
    setTimeout(() => setSavedMsg(''), 4500);
  }

  return (
    <PageLayout
      title="Faculty Account &amp; App Settings"
      crumbs={[{ label: 'Workspace', href: '/app' }, { label: 'Settings' }]}
      isSampleData={true}
    >
      <div className="section-card" style={{ marginBottom: 24 }}>
        <div className="section-head">
          <div>
            <span className="eyebrow">Preferences &amp; Customization</span>
            <h2>Settings &amp; Workspace Controls</h2>
          </div>
        </div>

        {/* Tab Navigation with Arrow Keys & Zero Scrollbar Bug */}
        <TabNav
          items={tabs}
          activeId={activeTab}
          onChange={setActiveTab}
          ariaLabel="Settings sections"
        />

        {savedMsg && (
          <div className="alert alert-success" style={{ marginBottom: 20 }}>
            {savedMsg}
          </div>
        )}

        {/* Profile Tab */}
        {activeTab === 'profile' && (
          <form onSubmit={handleSave} style={{ maxWidth: 640 }}>
            <h3 style={{ fontSize: 16, marginBottom: 16 }}>Personal &amp; Department Information</h3>
            <div style={{ display: 'grid', gap: 14 }}>
              <label>
                <span style={{ display: 'block', fontSize: 13, fontWeight: 700, marginBottom: 4 }}>Full Name</span>
                <input type="text" defaultValue={user.fullName} style={{ width: '100%', padding: '9px 12px', borderRadius: 8, border: '1px solid var(--line)', background: 'var(--surface)' }} />
              </label>
              <label>
                <span style={{ display: 'block', fontSize: 13, fontWeight: 700, marginBottom: 4 }}>Institutional Email</span>
                <input type="email" defaultValue="r.sharma@institution.edu" style={{ width: '100%', padding: '9px 12px', borderRadius: 8, border: '1px solid var(--line)', background: 'var(--surface)' }} />
              </label>
              <label>
                <span style={{ display: 'block', fontSize: 13, fontWeight: 700, marginBottom: 4 }}>Department &amp; Designation</span>
                <input type="text" defaultValue="Computer Science & Engineering — Associate Professor" style={{ width: '100%', padding: '9px 12px', borderRadius: 8, border: '1px solid var(--line)', background: 'var(--surface)' }} />
              </label>
              <label>
                <span style={{ display: 'block', fontSize: 13, fontWeight: 700, marginBottom: 4 }}>Faculty Employee ID</span>
                <input type="text" defaultValue="FAC-2024-089" disabled style={{ width: '100%', padding: '9px 12px', borderRadius: 8, border: '1px solid var(--line)', background: 'var(--surface-raised)', opacity: 0.8 }} />
              </label>
              <div style={{ marginTop: 12 }}>
                <button type="submit" className="button-primary cs-button">Save Changes</button>
                <span style={{ fontSize: 12, color: 'var(--text-muted)', marginLeft: 12 }}>Demo mode, nothing was sent.</span>
              </div>
            </div>
          </form>
        )}

        {/* Security Tab */}
        {activeTab === 'security' && (
          <form onSubmit={handleSave} style={{ maxWidth: 640 }}>
            <h3 style={{ fontSize: 16, marginBottom: 16 }}>Authentication &amp; Password Management</h3>
            <div style={{ display: 'grid', gap: 14 }}>
              <label>
                <span style={{ display: 'block', fontSize: 13, fontWeight: 700, marginBottom: 4 }}>Current Password</span>
                <input type="password" placeholder="••••••••" style={{ width: '100%', padding: '9px 12px', borderRadius: 8, border: '1px solid var(--line)', background: 'var(--surface)' }} />
              </label>
              <label>
                <span style={{ display: 'block', fontSize: 13, fontWeight: 700, marginBottom: 4 }}>New Password</span>
                <input type="password" placeholder="At least 8 characters..." style={{ width: '100%', padding: '9px 12px', borderRadius: 8, border: '1px solid var(--line)', background: 'var(--surface)' }} />
              </label>
              <div style={{ padding: 14, border: '1px solid var(--line)', borderRadius: 8, background: 'var(--surface-raised)' }}>
                <div style={{ fontWeight: 700, fontSize: 13 }}>Two-Factor Authentication (2FA)</div>
                <p style={{ fontSize: 12, color: 'var(--text-muted)', margin: '4px 0 10px' }}>Manage your authenticator app, recovery codes, and administrator policy.</p>
                <a className="button-secondary cs-button" href="/app/settings/two-factor">Manage two-factor authentication</a>
              </div>
              <div style={{ marginTop: 12 }}>
                <button type="submit" className="button-primary cs-button">Update Security Settings</button>
                <span style={{ fontSize: 12, color: 'var(--text-muted)', marginLeft: 12 }}>Demo mode, nothing was sent.</span>
              </div>
            </div>
          </form>
        )}

        {/* Notifications Tab */}
        {activeTab === 'notifications' && (
          <form onSubmit={saveNotificationPreferences} style={{ maxWidth: 640 }}>
            <h3 style={{ fontSize: 16, marginBottom: 16 }}>Alert Channels &amp; Delivery Preferences</h3>
            {notificationLoading && <p role="status">Loading notification preferences…</p>}
            {notificationError && <div role="alert" className="alert alert-error">{notificationError}
              <button type="button" className="button-ghost cs-button" onClick={() => { setNotificationError(''); setNotificationLoaded(false); }}>Retry</button>
            </div>}
            {notificationMessage && <div role="status" className="alert alert-success">{notificationMessage}</div>}
            {notificationPreferences && <div style={{ display: 'grid', gap: 14 }}>
              <label style={{ display: 'flex', alignItems: 'center', gap: 10, fontSize: 13, fontWeight: 600 }}>
                <input type="checkbox" checked={notificationPreferences.emailEnabled} onChange={(event) => setNotificationPreferences({ ...notificationPreferences, emailEnabled: event.target.checked })} style={{ width: 18, height: 18 }} />
                <span>Email low-attendance alerts</span>
              </label>
              <label style={{ display: 'flex', alignItems: 'center', gap: 10, fontSize: 13, fontWeight: 600 }}>
                <input type="checkbox" checked={notificationPreferences.dailyTeacherSummaryEnabled} onChange={(event) => setNotificationPreferences({ ...notificationPreferences, dailyTeacherSummaryEnabled: event.target.checked })} style={{ width: 18, height: 18 }} />
                <span>Daily teacher attendance summary</span>
              </label>
              <label style={{ display: 'flex', alignItems: 'center', gap: 10, fontSize: 13, fontWeight: 600 }}>
                <input type="checkbox" checked={notificationPreferences.smsEnabled} onChange={(event) => setNotificationPreferences({ ...notificationPreferences, smsEnabled: event.target.checked })} style={{ width: 18, height: 18 }} />
                <span>Enable SMS parent alerts (stub only: {notificationPreferences.stubChannels.sms})</span>
              </label>
              <label style={{ display: 'flex', alignItems: 'center', gap: 10, fontSize: 13, fontWeight: 600 }}>
                <input type="checkbox" checked={notificationPreferences.whatsappEnabled} onChange={(event) => setNotificationPreferences({ ...notificationPreferences, whatsappEnabled: event.target.checked })} style={{ width: 18, height: 18 }} />
                <span>Enable WhatsApp parent alerts (stub only: {notificationPreferences.stubChannels.whatsapp})</span>
              </label>
              <label>
                <span style={{ display: 'block', fontSize: 13, fontWeight: 700, marginBottom: 4 }}>Low-attendance threshold (%)</span>
                <input type="number" min="0" max="100" step="0.01" value={notificationPreferences.lowAttendanceThreshold}
                  onChange={(event) => setNotificationPreferences({ ...notificationPreferences, lowAttendanceThreshold: Number(event.target.value) })}
                  style={{ width: 160, padding: '9px 12px', borderRadius: 8, border: '1px solid var(--line)', background: 'var(--surface)' }} />
              </label>
              <div style={{ marginTop: 12 }}>
                <button type="submit" className="button-primary cs-button" disabled={notificationLoading}>Save Notification Rules</button>
                <span style={{ fontSize: 12, color: 'var(--text-muted)', marginLeft: 12 }}>SMS and WhatsApp are recorded as unsent stubs only.</span>
              </div>
            </div>}
          </form>
        )}

        {/* Appearance Tab */}
        {activeTab === 'appearance' && (
          <div style={{ maxWidth: 640 }}>
            <h3 style={{ fontSize: 16, marginBottom: 16 }}>Interface Theme &amp; Color Scheme</h3>
            <div style={{ display: 'flex', alignItems: 'center', gap: 16, padding: 18, border: '1px solid var(--line)', borderRadius: 10, background: 'var(--surface-raised)' }}>
              <div>
                <div style={{ fontWeight: 700, fontSize: 14 }}>Theme Mode Toggle (Sun / Moon)</div>
                <div style={{ fontSize: 12, color: 'var(--text-muted)', marginTop: 4 }}>
                  Switch between ClassSight Light Mode and Dark Cyber-Ink theme. Persists automatically in browser local storage.
                </div>
              </div>
              <ThemeToggle />
            </div>
            <div style={{ marginTop: 16, fontSize: 12, color: 'var(--text-muted)' }}>
              Theme preference is synchronized with your system OS dark mode preferences by default.
            </div>

            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 16, padding: 18, border: '1px solid var(--line)', borderRadius: 10, background: 'var(--surface-raised)', marginTop: 16 }}>
              <div>
                <div style={{ fontWeight: 700, fontSize: 14 }}>Sidebar &amp; Layout State</div>
                <div style={{ fontSize: 12, color: 'var(--text-muted)', marginTop: 4 }}>
                  Reset the collapsed sidebar state and restore default workspace layout dimensions.
                </div>
              </div>
              <button
                type="button"
                className="button-secondary cs-button"
                onClick={() => {
                  try {
                    localStorage.removeItem('classsight-sidebar-collapsed');
                    window.location.reload();
                  } catch {}
                }}
              >
                Reset layout
              </button>
            </div>
          </div>
        )}

        {/* Language Tab */}
        {activeTab === 'language' && (
          <div style={{ maxWidth: 640 }}>
            <h3 style={{ fontSize: 16, marginBottom: 16 }}>Language &amp; Localization</h3>
            <div style={{ padding: 18, border: '1px solid var(--line)', borderRadius: 10, background: 'var(--surface-raised)' }}>
              <div style={{ fontWeight: 700, fontSize: 14, marginBottom: 8 }}>Select Display Language</div>
              <div style={{ display: 'flex', gap: 12 }}>
                <button
                  type="button"
                  className={`btn-sm ${language === 'en' ? '' : 'btn-secondary'}`}
                  onClick={() => setLanguage('en')}
                >
                  English (Default)
                </button>
                <button
                  type="button"
                  className={`btn-sm ${language === 'hi' ? '' : 'btn-secondary'}`}
                  onClick={() => setLanguage('hi')}
                >
                  हिन्दी (Hindi)
                </button>
              </div>
              <div style={{ marginTop: 12, fontSize: 12, color: 'var(--text-muted)' }}>
                Notice: Hindi localization is currently partial (आंशिक). Core headers, navigation, and alerts are translated.
              </div>
            </div>
          </div>
        )}

        {/* Accessibility Tab */}
        {activeTab === 'accessibility' && (
          <form onSubmit={handleSave} style={{ maxWidth: 640 }}>
            <h3 style={{ fontSize: 16, marginBottom: 16 }}>Accessibility &amp; Assistive Features</h3>
            <div style={{ display: 'grid', gap: 14 }}>
              <label style={{ display: 'flex', alignItems: 'center', gap: 10, fontSize: 13, fontWeight: 600 }}>
                <input type="checkbox" style={{ width: 18, height: 18 }} />
                <span>Reduce animations and UI motion effects</span>
              </label>
              <label style={{ display: 'flex', alignItems: 'center', gap: 10, fontSize: 13, fontWeight: 600 }}>
                <input type="checkbox" defaultChecked style={{ width: 18, height: 18 }} />
                <span>High-contrast text badges and status indicators</span>
              </label>
              <label style={{ display: 'flex', alignItems: 'center', gap: 10, fontSize: 13, fontWeight: 600 }}>
                <input type="checkbox" defaultChecked style={{ width: 18, height: 18 }} />
                <span>Enable keyboard focus outline rings</span>
              </label>
              <div style={{ marginTop: 12 }}>
                <button type="submit" className="button-primary cs-button">Save Accessibility Preferences</button>
                <span style={{ fontSize: 12, color: 'var(--text-muted)', marginLeft: 12 }}>Demo mode, nothing was sent.</span>
              </div>
            </div>
          </form>
        )}
      </div>
    </PageLayout>
  );
}

export default function SettingsPage() {
  return (
    <Suspense fallback={<div className="empty-state" style={{ minHeight: '60vh', display: 'flex', alignItems: 'center', justifyContent: 'center' }}><div className="spinner" style={{ width: 28, height: 28, margin: '0 auto 12px' }} /><p>Loading settings…</p></div>}>
      <SettingsContent />
    </Suspense>
  );
}

