'use client';

import React, { useEffect, useRef, useState } from 'react';
import Link from 'next/link';
import { usePathname, useRouter } from 'next/navigation';
import { api } from '@/lib/api';
import { ThemeToggle } from '../ui/ThemeToggle';
import { LanguageSwitch } from '../ui/ToolsAndBadges';
import { Logo } from '../brand/Logo';
import { useI18n, translations } from '@/lib/i18n';
import {
  DashboardIcon,
  StudentsIcon,
  SessionsIcon,
  AnalyticsIcon,
  SettingsIcon,
  ReportsIcon,
  BellIcon,
  RiskIcon,
  EnrollIcon,
  SearchIcon,
  CloseIcon,
  KbdIcon,
  LockIcon,
  SignOutIcon,
  ChevronDownIcon,
  TrashIcon,
} from '../ui/Icons';

type TranslationKey = keyof typeof translations.en;

const PLATFORM_NAV: { href: string; labelKey: TranslationKey; icon: React.ComponentType<{ size?: number }> }[] = [
  { href: '/owner', labelKey: 'ocNavOverview', icon: DashboardIcon },
  { href: '/owner/institutions', labelKey: 'ocNavInstitutions', icon: SessionsIcon },
  { href: '/owner/payments', labelKey: 'ocNavPayments', icon: ReportsIcon },
  { href: '/owner/faculty-students', labelKey: 'ocNavFacultyStudents', icon: StudentsIcon },
  { href: '/owner/users', labelKey: 'ocNavUsers', icon: EnrollIcon },
  { href: '/owner/pilots', labelKey: 'ocNavPilots', icon: EnrollIcon },
  { href: '/owner/profit', labelKey: 'ocNavProfit', icon: AnalyticsIcon },
  { href: '/owner/usage', labelKey: 'ocNavUsage', icon: RiskIcon },
  { href: '/owner/audit', labelKey: 'ocNavAudit', icon: ReportsIcon },
  { href: '/owner/trash', labelKey: 'ocNavTrash', icon: TrashIcon },
  { href: '/owner/support', labelKey: 'ocNavSupport', icon: BellIcon },
];

const ACCOUNT_NAV: { href: string; labelKey: TranslationKey; icon: React.ComponentType<{ size?: number }> }[] = [
  { href: '/owner/settings', labelKey: 'ocNavSettings', icon: SettingsIcon },
];

type PaletteTarget = {
  id: string;
  label: string;
  href: string;
  icon: React.ComponentType<{ size?: number }>;
};

/**
 * Platform-owner console shell. Deliberately distinct from the teacher
 * AppShell: dark charcoal rail, emerald accents, monochrome line icons,
 * separate Account section + bottom-left owner menu, Ctrl+K palette, ? shortcuts.
 */
export function OwnerShell({ children }: { children: React.ReactNode }) {
  const { t } = useI18n();
  const pathname = usePathname();
  const router = useRouter();
  const [open, setOpen] = useState(false);
  const [userName, setUserName] = useState('');
  const [menuOpen, setMenuOpen] = useState(false);
  const [paletteOpen, setPaletteOpen] = useState(false);
  const [paletteQuery, setPaletteQuery] = useState('');
  const [paletteIdx, setPaletteIdx] = useState(0);
  const [shortcutsOpen, setShortcutsOpen] = useState(false);
  const [toasts, setToasts] = useState<{ id: number; message: string; tone: 'ok' | 'error'; action?: { label: string; onClick: () => void } }[]>([]);
  const menuRef = useRef<HTMLDivElement>(null);
  const paletteInputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    try { setUserName(localStorage.getItem('classsight_full_name') || ''); } catch {}
  }, []);

  useEffect(() => {
    setOpen(false);
    setMenuOpen(false);
  }, [pathname]);

  useEffect(() => {
    function onToast(e: Event) {
      const detail = (e as CustomEvent<{ message: string; tone?: 'ok' | 'error'; action?: { label: string; onClick: () => void } }>).detail;
      if (!detail?.message) return;
      const id = Date.now() + Math.random();
      setToasts((prev) => [...prev.slice(-3), { id, message: detail.message, tone: detail.tone || 'ok', action: detail.action }]);
      window.setTimeout(() => {
        setToasts((prev) => prev.filter((item) => item.id !== id));
      }, 6000);
    }
    window.addEventListener('classsight-owner-toast', onToast);
    return () => window.removeEventListener('classsight-owner-toast', onToast);
  }, []);

  useEffect(() => {
    function onClickOutside(e: MouseEvent) {
      if (menuRef.current && !menuRef.current.contains(e.target as Node)) {
        setMenuOpen(false);
      }
    }
    document.addEventListener('mousedown', onClickOutside);
    return () => document.removeEventListener('mousedown', onClickOutside);
  }, []);

  useEffect(() => {
    function onGlobalKey(e: KeyboardEvent) {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setPaletteOpen((v) => !v);
        setPaletteQuery('');
        setPaletteIdx(0);
        return;
      }
      if (e.key === 'Escape') {
        setPaletteOpen(false);
        setShortcutsOpen(false);
        setMenuOpen(false);
        return;
      }
      const tag = (e.target as HTMLElement)?.tagName;
      if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') return;
      if (e.key === '?') {
        e.preventDefault();
        setShortcutsOpen((v) => !v);
      }
    }
    window.addEventListener('keydown', onGlobalKey);
    return () => window.removeEventListener('keydown', onGlobalKey);
  }, []);

  useEffect(() => {
    if (paletteOpen) {
      window.setTimeout(() => paletteInputRef.current?.focus(), 40);
    }
  }, [paletteOpen]);

  async function signOut() {
    try { await api.logout(); } catch {}
    try {
      localStorage.removeItem('classsight_authenticated');
      localStorage.removeItem('classsight_role');
      localStorage.removeItem('classsight_full_name');
    } catch {}
    router.replace('/login');
  }

  const paletteTargets: PaletteTarget[] = [
    ...PLATFORM_NAV.map((item) => ({ id: item.href, label: item.href === '/owner/profit' ? `${t(item.labelKey)} / ${t('pfCostsTitle')}` : item.href === '/owner/audit' ? `${t(item.labelKey)} / Logs` : t(item.labelKey), href: item.href, icon: item.icon })),
    { id: '/owner/action-add-cost', label: t('ocActionAddCost'), href: '/owner/profit#pf-cost-name', icon: AnalyticsIcon },
    { id: '/owner/action-clear-logs', label: t('ocActionClearLogs'), href: '/owner/audit?openClear=1', icon: TrashIcon },
    { id: '/owner/settings', label: `${t('ocNavSettings')} — ${t('ocSetSecProfile')}`, href: '/owner/settings', icon: SettingsIcon },
    { id: '/owner/settings-pw', label: `${t('ocNavSettings')} — ${t('ocSetSecPassword')}`, href: '/owner/settings?section=password', icon: LockIcon },
    { id: '/owner/settings-2fa', label: `${t('ocNavSettings')} — ${t('ocSetSecTwoFactor')}`, href: '/owner/settings?section=two-factor', icon: LockIcon },
    { id: '/owner/settings-sess', label: `${t('ocNavSettings')} — ${t('ocSetSecSessions')}`, href: '/owner/settings?section=sessions', icon: SessionsIcon },
    { id: '/owner/settings-hist', label: `${t('ocNavSettings')} — ${t('ocSetSecHistory')}`, href: '/owner/settings?section=history', icon: ReportsIcon },
    { id: '/owner/settings-pref', label: `${t('ocNavSettings')} — ${t('ocSetSecPreferences')}`, href: '/owner/settings?section=preferences', icon: SettingsIcon },
  ];

  const filteredPalette = paletteTargets.filter((item) =>
    !paletteQuery.trim() || item.label.toLowerCase().includes(paletteQuery.trim().toLowerCase())
  );

  function renderNavLink(item: { href: string; labelKey: TranslationKey; icon: React.ComponentType<{ size?: number }> }) {
    const active = item.href === '/owner' ? pathname === '/owner' : pathname.startsWith(item.href);
    const label = t(item.labelKey);
    return (
      <Link
        key={item.href}
        href={item.href}
        className={`oc-nav-link ${active ? 'is-active' : ''}`}
        aria-current={active ? 'page' : undefined}
      >
        <span className="oc-nav-icon" aria-hidden="true"><item.icon size={18} /></span>
        <span className="oc-nav-label">{label}</span>
      </Link>
    );
  }

  return (
    <div className="oc-shell">
      <aside className={`oc-sidebar ${open ? 'is-open' : ''}`}>
        <div className="oc-sidebar-header">
          <Link href="/owner" className="oc-brand" aria-label={t('ocBrandAria')}>
            <Logo variant="mark" tone="onDark" size={30} decorative />
            <span className="oc-brand-text">
              <strong>ClassSight</strong>
              <em>{t('ocPlatformConsole')}</em>
            </span>
          </Link>
          <button type="button" className="oc-close" onClick={() => setOpen(false)} aria-label={t('ocCloseMenu')}>
            <CloseIcon size={18} />
          </button>
        </div>

        <nav className="oc-nav" aria-label={t('ocNavAria')}>
          {PLATFORM_NAV.map(renderNavLink)}
          <div className="oc-nav-section-label">{t('ocSectionAccount')}</div>
          {ACCOUNT_NAV.map(renderNavLink)}
        </nav>

        <div className="oc-sidebar-footer" ref={menuRef}>
          {menuOpen && (
            <div className="oc-account-menu" role="menu" aria-label={t('ocSectionAccount')}>
              <Link href="/owner/settings" className="oc-account-menu-item" role="menuitem" onClick={() => setMenuOpen(false)}>
                <SettingsIcon size={16} />
                <span>{t('ocNavSettings')}</span>
              </Link>
              <Link href="/owner/settings?section=two-factor" className="oc-account-menu-item" role="menuitem" onClick={() => setMenuOpen(false)}>
                <LockIcon size={16} />
                <span>{t('ocMenuSecurity')}</span>
              </Link>
              <button type="button" className="oc-account-menu-item is-danger" role="menuitem" onClick={signOut}>
                <SignOutIcon size={16} />
                <span>{t('shellSignOut')}</span>
              </button>
            </div>
          )}
          <button
            type="button"
            className="oc-user-trigger"
            onClick={() => setMenuOpen((v) => !v)}
            aria-expanded={menuOpen}
            aria-haspopup="menu"
          >
            <span className="oc-user-avatar" aria-hidden="true">{(userName || 'O').slice(0, 1).toUpperCase()}</span>
            <span className="oc-user-meta">
              <strong>{userName || t('ocPlatformOwnerFallback')}</strong>
              <em>{t('ocSetRoleOwner')}</em>
            </span>
            <ChevronDownIcon size={15} />
          </button>
        </div>
      </aside>

      {open && <div className="oc-backdrop" onClick={() => setOpen(false)} aria-hidden="true" />}

      <div className="oc-main">
        <header className="oc-topbar">
          <button type="button" className="oc-burger" onClick={() => setOpen(true)} aria-label={t('ocOpenMenu')}>
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true"><path d="M4 6h16M4 12h16M4 18h16" /></svg>
          </button>
          <div className="oc-topbar-tools">
            <button
              type="button"
              className="oc-tool-btn"
              onClick={() => { setPaletteOpen(true); setPaletteQuery(''); setPaletteIdx(0); }}
              title="Ctrl+K"
              aria-label={t('cpPlaceholder')}
            >
              <SearchIcon size={16} />
              <kbd>Ctrl+K</kbd>
            </button>
            <button
              type="button"
              className="oc-tool-btn"
              onClick={() => setShortcutsOpen(true)}
              title={t('ocShortcutsTitle')}
              aria-label={t('ocShortcutsTitle')}
            >
              <KbdIcon size={16} />
            </button>
            <LanguageSwitch />
            <ThemeToggle />
          </div>
        </header>
        <main id="main-content" className="oc-content">
          {children}
        </main>
      </div>

      {/* Command Palette (Ctrl+K) */}
      {paletteOpen && (
        <div
          className="cs-palette-backdrop"
          role="dialog"
          aria-modal="true"
          aria-labelledby="oc-palette-input"
          onClick={() => setPaletteOpen(false)}
        >
          <div
            className="cs-palette-modal"
            onClick={(e) => e.stopPropagation()}
            onKeyDown={(e) => {
              if (e.key === 'ArrowDown') {
                e.preventDefault();
                setPaletteIdx((i) => (i + 1) % (filteredPalette.length || 1));
              } else if (e.key === 'ArrowUp') {
                e.preventDefault();
                setPaletteIdx((i) => (i - 1 + filteredPalette.length) % (filteredPalette.length || 1));
              } else if (e.key === 'Enter' && filteredPalette[paletteIdx]) {
                e.preventDefault();
                setPaletteOpen(false);
                router.push(filteredPalette[paletteIdx].href);
              } else if (e.key === 'Escape') {
                e.preventDefault();
                setPaletteOpen(false);
              }
            }}
          >
            <div className="cs-palette-header">
              <span className="cs-palette-search-icon" aria-hidden="true"><SearchIcon size={18} /></span>
              <input
                ref={paletteInputRef}
                id="oc-palette-input"
                type="text"
                className="cs-palette-input"
                placeholder={t('cpPlaceholder')}
                value={paletteQuery}
                onChange={(e) => { setPaletteQuery(e.target.value); setPaletteIdx(0); }}
              />
              <button type="button" className="cs-palette-close-btn" onClick={() => setPaletteOpen(false)} aria-label={t('cpCloseAria')}>
                <CloseIcon size={16} />
              </button>
            </div>
            <div className="cs-palette-results" role="listbox">
              {filteredPalette.length === 0 ? (
                <div className="cs-palette-empty">{t('cpEmpty')}</div>
              ) : filteredPalette.map((item, idx) => (
                <div
                  key={item.id}
                  role="option"
                  aria-selected={idx === paletteIdx}
                  className={`cs-palette-item ${idx === paletteIdx ? 'is-selected' : ''}`}
                  onMouseEnter={() => setPaletteIdx(idx)}
                  onClick={() => { setPaletteOpen(false); router.push(item.href); }}
                >
                  <div className="cs-palette-item-icon"><item.icon size={18} /></div>
                  <div className="cs-palette-item-info">
                    <div className="cs-palette-item-title">{item.label}</div>
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}

      {/* Keyboard Shortcuts Help Dialog (?) */}
      {shortcutsOpen && (
        <div
          className="cs-palette-backdrop"
          role="dialog"
          aria-modal="true"
          aria-labelledby="oc-shortcuts-heading"
          onClick={() => setShortcutsOpen(false)}
        >
          <div className="cs-palette-modal" style={{ maxWidth: 460, padding: 20 }} onClick={(e) => e.stopPropagation()}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 14 }}>
              <h2 id="oc-shortcuts-heading" style={{ margin: 0, fontSize: 16 }}>{t('ocShortcutsTitle')}</h2>
              <button type="button" className="cs-palette-close-btn" onClick={() => setShortcutsOpen(false)} aria-label={t('ocCloseMenu')}>
                <CloseIcon size={16} />
              </button>
            </div>
            <ul className="oc-list" style={{ margin: 0 }}>
              <li><span>{t('cpPlaceholder')}</span><kbd>Ctrl + K</kbd></li>
              <li><span>{t('ocShortcutsTitle')}</span><kbd>?</kbd></li>
              <li><span>{t('cpVerbClose')}</span><kbd>Esc</kbd></li>
            </ul>
          </div>
        </div>
      )}

      {/* Toast stack */}
      {toasts.length > 0 && (
        <div className="oc-toast-stack" aria-live="polite">
          {toasts.map((toast) => (
            <div key={toast.id} className={`oc-toast oc-toast-${toast.tone}`}>
              <div className="oc-toast-row">
                <span>{toast.message}</span>
                <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                  {toast.action && (
                    <button
                      type="button"
                      className="oc-btn oc-btn-sm"
                      onClick={() => {
                        toast.action?.onClick();
                        setToasts((prev) => prev.filter((item) => item.id !== toast.id));
                      }}
                    >
                      {toast.action.label}
                    </button>
                  )}
                  <button
                    type="button"
                    className="cs-toast-close"
                    aria-label="Dismiss toast"
                    onClick={() => setToasts((prev) => prev.filter((item) => item.id !== toast.id))}
                  >
                    ×
                  </button>
                </div>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
