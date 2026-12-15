'use client';

import React, { useEffect, useState } from 'react';
import Link from 'next/link';
import { usePathname, useRouter } from 'next/navigation';
import { api } from '@/lib/api';
import { ThemeToggle } from '../ui/ThemeToggle';
import { LanguageSwitch } from '../ui/ToolsAndBadges';
import { Logo } from '../brand/Logo';

const NAV = [
  { href: '/owner', label: 'Overview', icon: '◈' },
  { href: '/owner/institutions', label: 'Institutions', icon: '🏛' },
  { href: '/owner/payments', label: 'Plans & payments', icon: '💳' },
  { href: '/owner/faculty-students', label: 'Faculty & students', icon: '👥' },
  { href: '/owner/pilots', label: 'Pilots', icon: '🚀' },
  { href: '/owner/profit', label: 'Profit', icon: '📈' },
  { href: '/owner/usage', label: 'Usage & health', icon: '🩺' },
  { href: '/owner/audit', label: 'Audit log', icon: '📋' },
  { href: '/owner/support', label: 'Support', icon: '💬' },
];

/**
 * Platform-owner console shell. Deliberately distinct from the teacher
 * AppShell: dark charcoal rail, emerald accents, "Platform Console" branding.
 * No attendance, classes, timetable or enrolment navigation anywhere.
 */
export function OwnerShell({ children }: { children: React.ReactNode }) {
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
    <nav className="oc-nav" aria-label="Platform console">
      {NAV.map((item) => {
        const active = item.href === '/owner' ? pathname === '/owner' : pathname.startsWith(item.href);
        return (
          <Link
            key={item.href}
            href={item.href}
            className={`oc-nav-link ${active ? 'is-active' : ''}`}
            aria-current={active ? 'page' : undefined}
          >
            <span className="oc-nav-icon" aria-hidden="true">{item.icon}</span>
            <span className="oc-nav-label">{item.label}</span>
          </Link>
        );
      })}
    </nav>
  );

  return (
    <div className="oc-shell">
      <aside className={`oc-sidebar ${open ? 'is-open' : ''}`}>
        <div className="oc-sidebar-header">
          <Link href="/owner" className="oc-brand" aria-label="ClassSight Platform Console">
            <Logo variant="mark" tone="onDark" size={30} decorative />
            <span className="oc-brand-text">
              <strong>ClassSight</strong>
              <em>Platform Console</em>
            </span>
          </Link>
          <button type="button" className="oc-close" onClick={() => setOpen(false)} aria-label="Close menu">✕</button>
        </div>
        {nav}
        <div className="oc-sidebar-footer">
          <div className="oc-user">
            <span className="oc-user-avatar" aria-hidden="true">{(userName || 'O').slice(0, 1).toUpperCase()}</span>
            <span className="oc-user-meta">
              <strong>{userName || 'Platform owner'}</strong>
              <em>PLATFORM_OWNER</em>
            </span>
          </div>
          <button type="button" className="oc-signout" onClick={signOut}>Sign out</button>
        </div>
      </aside>

      {open && <div className="oc-backdrop" onClick={() => setOpen(false)} aria-hidden="true" />}

      <div className="oc-main">
        <header className="oc-topbar">
          <button type="button" className="oc-burger" onClick={() => setOpen(true)} aria-label="Open menu">☰</button>
          <span className="oc-topbar-title">Platform Console</span>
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
