'use client';

import React, { useEffect, useState } from 'react';
import Link from 'next/link';
import { usePathname, useRouter } from 'next/navigation';
import { api } from '@/lib/api';
import { ThemeToggle } from '../ui/ThemeToggle';
import { LanguageSwitch } from '../ui/ToolsAndBadges';
import { Logo } from '../brand/Logo';
import { useI18n, translations } from '@/lib/i18n';

type TranslationKey = keyof typeof translations.en;

const NAV: { href: string; labelKey: TranslationKey; icon: string }[] = [
  { href: '/owner', labelKey: 'ocNavOverview', icon: '◈' },
  { href: '/owner/institutions', labelKey: 'ocNavInstitutions', icon: '🏛' },
  { href: '/owner/payments', labelKey: 'ocNavPayments', icon: '💳' },
  { href: '/owner/faculty-students', labelKey: 'ocNavFacultyStudents', icon: '👥' },
  { href: '/owner/pilots', labelKey: 'ocNavPilots', icon: '🚀' },
  { href: '/owner/profit', labelKey: 'ocNavProfit', icon: '📈' },
  { href: '/owner/usage', labelKey: 'ocNavUsage', icon: '🩺' },
  { href: '/owner/audit', labelKey: 'ocNavAudit', icon: '📋' },
  { href: '/owner/support', labelKey: 'ocNavSupport', icon: '💬' },
];

/**
 * Platform-owner console shell. Deliberately distinct from the teacher
 * AppShell: dark charcoal rail, emerald accents, "Platform Console" branding.
 * No attendance, classes, timetable or enrolment navigation anywhere.
 */
export function OwnerShell({ children }: { children: React.ReactNode }) {
  const { t } = useI18n();
  const pathname = usePathname();
  const router = useRouter();
  const [open, setOpen] = useState(false);
  const [userName, setUserName] = useState('');

  useEffect(() => {
    try { setUserName(localStorage.getItem('classsight_full_name') || ''); } catch {}
  }, []);

  useEffect(() => { setOpen(false); }, [pathname]);

  async function signOut() {
    try { await api.logout(); } catch {}
    try {
      localStorage.removeItem('classsight_authenticated');
      localStorage.removeItem('classsight_role');
      localStorage.removeItem('classsight_full_name');
    } catch {}
    router.replace('/login');
  }

  const nav = (
    <nav className="oc-nav" aria-label={t('ocNavAria')}>
      {NAV.map((item) => {
        const active = item.href === '/owner' ? pathname === '/owner' : pathname.startsWith(item.href);
        const label = t(item.labelKey);
        return (
          <Link
            key={item.href}
            href={item.href}
            className={`oc-nav-link ${active ? 'is-active' : ''}`}
            aria-current={active ? 'page' : undefined}
          >
            <span className="oc-nav-icon" aria-hidden="true">{item.icon}</span>
            <span className="oc-nav-label">{label}</span>
          </Link>
        );
      })}
    </nav>
  );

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
          <button type="button" className="oc-close" onClick={() => setOpen(false)} aria-label={t('ocCloseMenu')}>✕</button>
        </div>
        {nav}
        <div className="oc-sidebar-footer">
          <div className="oc-user">
            <span className="oc-user-avatar" aria-hidden="true">{(userName || 'O').slice(0, 1).toUpperCase()}</span>
            <span className="oc-user-meta">
              <strong>{userName || t('ocPlatformOwnerFallback')}</strong>
              <em>PLATFORM_OWNER</em>
            </span>
          </div>
          <button type="button" className="oc-signout" onClick={signOut}>{t('shellSignOut')}</button>
        </div>
      </aside>

      {open && <div className="oc-backdrop" onClick={() => setOpen(false)} aria-hidden="true" />}

      <div className="oc-main">
        <header className="oc-topbar">
          <button type="button" className="oc-burger" onClick={() => setOpen(true)} aria-label={t('ocOpenMenu')}>☰</button>
          <span className="oc-topbar-title">{t('ocPlatformConsole')}</span>
          <div className="oc-topbar-tools">
            <LanguageSwitch />
            <ThemeToggle />
          </div>
        </header>
        <main id="main-content" className="oc-content">
          {children}
        </main>
      </div>
    </div>
  );
}
