'use client';

import React, { useState, useEffect, useRef, useCallback } from 'react';
import Link from 'next/link';
import { usePathname, useRouter } from 'next/navigation';
import { site } from '@/config/site';
import { ThemeToggle } from '../ui/ThemeToggle';
import { Avatar } from '../ui/NavigationAndFeedback';
import { Breadcrumbs, Crumb } from '../ui/NavigationAndFeedback';
import { CommandPalette } from './CommandPalette';
import { useApp } from '../AppContext';
import { useI18n, isFullyTranslated, translations } from '@/lib/i18n';
import { api } from '@/lib/api';
import { Logo } from '../brand/Logo';
import {
  DashboardIcon,
  TodayIcon,
  CameraIcon,
  ReviewIcon,
  SessionsIcon,
  ClassesIcon,
  EnrollIcon,
  StudentsIcon,
  TimetableIcon,
  CamerasIcon,
  AnalyticsIcon,
  ReportsIcon,
  RiskIcon,
  LeaveIcon,
  DisputesIcon,
  BellIcon,
  SettingsIcon,
  HelpIcon,
  SearchIcon,
  SignOutIcon,
  LockIcon,
  ChevronLeftIcon,
  ChevronRightIcon,
  UserIcon,
  CheckIcon,
  KbdIcon,
} from '../ui/Icons';

export interface NavLinkItem {
  href: string;
  label: string;
  icon: React.ReactNode;
  badge?: string;
  badgeTone?: 'blue' | 'amber' | 'green' | 'purple';
  planGate?: 'Pro' | 'Advanced';
}

export interface NavGroup {
  name: string;
  items: NavLinkItem[];
}

export interface AppShellProps {
  children: React.ReactNode;
  title?: string;
  crumbs?: Crumb[];
  actions?: React.ReactNode;
}

// ── Sidebar state helpers ─────────────────────────────────────────────────────
// B1 fix: separate userPreference (persisted) from autoCollapsed (viewport only)

const SIDEBAR_KEY = 'classsight-sidebar-collapsed';
const MOBILE_BREAKPOINT = 1024; // below this: off-canvas drawer, not rail

function readSidebarPref(): boolean {
  try {
    const v = localStorage.getItem(SIDEBAR_KEY);
    // B1 fix: validate; anything unexpected → fallback to expanded (false)
    if (v === 'true') return true;
    if (v === 'false') return false;
    return false; // invalid/null → expanded
  } catch {
    return false; // storage unavailable → expanded
  }
}

function writeSidebarPref(collapsed: boolean) {
  try {
    localStorage.setItem(SIDEBAR_KEY, String(collapsed));
  } catch {}
}

// ── Route → breadcrumb map ────────────────────────────────────────────────────
// B4 fix: derive breadcrumbs from pathname so they always match the page

type TranslationKey = keyof typeof translations.en;

const ROUTE_LABELS: { pattern: RegExp; labelKey: TranslationKey }[] = [
  { pattern: /^\/app\/teacher(\/.*)?$/,    labelKey: 'navTakeAttendance' },
  { pattern: /^\/app\/today$/,             labelKey: 'navToday'         },
  { pattern: /^\/app\/review$/,            labelKey: 'navReviewQueue'   },
  { pattern: /^\/app\/sessions(\/.*)?$/,   labelKey: 'navSessions'      },
  { pattern: /^\/app\/classes(\/.*)?$/,    labelKey: 'navClasses'       },
  { pattern: /^\/app\/enrollment$/,        labelKey: 'navEnrollment'    },
  { pattern: /^\/app\/students(\/.*)?$/,   labelKey: 'navStudents'      },
  { pattern: /^\/app\/timetable$/,         labelKey: 'navTimetable'     },
  { pattern: /^\/app\/cameras$/,           labelKey: 'navCameras'       },
  { pattern: /^\/app\/analytics(\/.*)?$/,  labelKey: 'navAnalytics'     },
  { pattern: /^\/app\/reports$/,           labelKey: 'navReports'       },
  { pattern: /^\/app\/risk$/,              labelKey: 'navRiskRadar'     },
  { pattern: /^\/app\/leave$/,             labelKey: 'navLeave'         },
  { pattern: /^\/app\/disputes$/,          labelKey: 'navDisputes'      },
  { pattern: /^\/app\/notifications$/,     labelKey: 'navNotifications' },
  { pattern: /^\/app\/settings(\/.*)?$/,   labelKey: 'navSettings'      },
  { pattern: /^\/app\/help$/,              labelKey: 'navHelp'          },
  { pattern: /^\/app\/hod(\/.*)?$/,        labelKey: 'roleHod'          },
  { pattern: /^\/app\/admin\/invites(\/.*)?$/, labelKey: 'navInvites'   },
  { pattern: /^\/app\/admin\/join-requests(\/.*)?$/, labelKey: 'navJoinRequests' },
  { pattern: /^\/app\/admin\/auth-events(\/.*)?$/, labelKey: 'navAuthEvents' },
  { pattern: /^\/app\/admin\/users(\/.*)?$/, labelKey: 'navUsers'       },
  { pattern: /^\/app\/admin(\/.*)?$/,     labelKey: 'navGroupAdministration' },
  { pattern: /^\/app\/student(\/.*)?$/,    labelKey: 'navMyAttendance'  },
  { pattern: /^\/app$/,                    labelKey: 'navDashboard'     },
];

function routeLabelKey(pathname: string): TranslationKey {
  for (const { pattern, labelKey } of ROUTE_LABELS) {
    if (pattern.test(pathname)) return labelKey;
  }
  return 'shellWorkspace';
}

function derivecrumbs(pathname: string, t: (k: TranslationKey) => string): Crumb[] {
  if (pathname === '/app') return [{ label: t('shellWorkspace') }];
  return [{ label: t('shellWorkspace'), href: '/app' }, { label: t(routeLabelKey(pathname)) }];
}

const ROLE_LABEL_KEYS: Record<string, TranslationKey> = {
  PLATFORM_OWNER: 'rolePlatformOwner',
  INSTITUTION_ADMIN: 'roleInstitutionAdmin',
  HOD: 'roleHod',
  TEACHER: 'roleTeacher',
  STUDENT: 'roleStudent',
  PARENT: 'roleParent',
};

function roleLabelKey(role: string): TranslationKey | null {
  return ROLE_LABEL_KEYS[role] ?? null;
}

export function AppShell({
  children,
  title,
  crumbs,
  actions,
}: AppShellProps) {
  const pathname = usePathname();
  const router = useRouter();
  const {
    user,
    setUser,
    language,
    toggleLanguage,
    notifications,
    unreadCount,
    markNotificationRead,
    markAllNotificationsRead,
    setCommandPaletteOpen,
    isDev,
  } = useApp();
  const { t } = useI18n();
  const formatRoleLabel = (role: string) => {
    const key = roleLabelKey(role);
    return key ? t(key) : role;
  };

  // Verify cookie session on protected /app/* subpages (triggers single-flight refresh or redirects to /login?next=...)
  useEffect(() => {
    if (!pathname || pathname === '/app') return;
    let active = true;
    api.getMe()
      .then((me) => {
        if (!active || !me) return;
        setUser({
          fullName: me.fullName || me.username,
          role: me.role,
          username: me.username,
        });
      })
      .catch(() => {
        // ApiClient redirects to /login?next=... when refresh fails
      });
    return () => { active = false; };
  }, [pathname, setUser]);

  // B1 fix: userPreference (persisted in localStorage, validated on read)
  const [userPrefCollapsed, setUserPrefCollapsed] = useState(false);
  // B1 fix: autoCollapsed (derived from viewport, never persisted)
  const [isMobile, setIsMobile] = useState(false);
  // Mobile off-canvas drawer
  const [mobileDrawerOpen, setMobileDrawerOpen] = useState(false);

  const [profileOpen, setProfileOpen] = useState(false);
  const [notificationsOpen, setNotificationsOpen] = useState(false);
  const [notifFilter, setNotifFilter] = useState<'all' | 'unread'>('all');
  const [shortcutsModalOpen, setShortcutsModalOpen] = useState(false);

  const profileRef = useRef<HTMLDivElement | null>(null);
  const notifRef = useRef<HTMLDivElement | null>(null);

  // Hydrate sidebar preference from localStorage (client-only)
  useEffect(() => {
    setUserPrefCollapsed(readSidebarPref());
  }, []);

  // B1 fix: Track viewport width for auto-collapse
  useEffect(() => {
    function checkMobile() {
      setIsMobile(window.innerWidth < MOBILE_BREAKPOINT);
    }
    checkMobile();
    window.addEventListener('resize', checkMobile);
    return () => window.removeEventListener('resize', checkMobile);
  }, []);

  // B1 fix: collapsed = userPref AND not mobile (mobile uses drawer instead)
  const collapsed = !isMobile && userPrefCollapsed;

  function toggleCollapsed() {
    const next = !userPrefCollapsed;
    setUserPrefCollapsed(next);
    writeSidebarPref(next);
  }

  // B1 fix: "[" key shortcut to toggle sidebar
  useEffect(() => {
    function handleKeyDown(e: KeyboardEvent) {
      const tag = (e.target as HTMLElement).tagName;
      if (['INPUT', 'TEXTAREA', 'SELECT'].includes(tag)) return;
      if (e.key === '[') {
        e.preventDefault();
        if (isMobile) {
          setMobileDrawerOpen((o) => !o);
        } else {
          toggleCollapsed();
        }
      }
      if (e.key === '?' && !e.shiftKey) {
        e.preventDefault();
        setShortcutsModalOpen((prev) => !prev);
      }
    }
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [isMobile, userPrefCollapsed]);

  // Click outside listener for dropdown menus
  useEffect(() => {
    function handleClickOutside(e: MouseEvent) {
      if (profileRef.current && !profileRef.current.contains(e.target as Node)) {
        setProfileOpen(false);
      }
      if (notifRef.current && !notifRef.current.contains(e.target as Node)) {
        setNotificationsOpen(false);
      }
    }
    document.addEventListener('mousedown', handleClickOutside);
    return () => document.removeEventListener('mousedown', handleClickOutside);
  }, []);

  async function handleSignOut() {
    await api.logout();
    try {
      localStorage.removeItem('classsight_username');
    } catch {}
    router.push('/login');
  }

  async function handleSignOutAll() {
    setProfileOpen(false);
    try {
      await api.logoutAllDevices();
    } catch { /* best-effort revocation; local session is cleared regardless */ }
    try {
      localStorage.removeItem('classsight_username');
    } catch {}
    router.push('/login');
  }

  // Sidebar navigation
  const navGroups: NavGroup[] = [
    {
      name: t('navGroupWorkspace'),
      items: [
        { href: '/app', label: t('navDashboard'), icon: <DashboardIcon size={18} /> },
        { href: '/app/today', label: t('navToday'), icon: <TodayIcon size={18} /> },
        { href: '/app/teacher', label: t('navTakeAttendance'), icon: <CameraIcon size={18} /> },
        {
          href: '/app/review',
          label: t('navReviewQueue'),
          icon: <ReviewIcon size={18} />,
          badge: '1',
          badgeTone: 'amber',
        },
        { href: '/app/sessions', label: t('navSessions'), icon: <SessionsIcon size={18} /> },
      ],
    },
    {
      name: t('navGroupClasses'),
      items: [
        { href: '/app/classes', label: t('navClasses'), icon: <ClassesIcon size={18} /> },
        { href: '/app/enrollment', label: t('navEnrollment'), icon: <EnrollIcon size={18} /> },
        { href: '/app/students', label: t('navStudents'), icon: <StudentsIcon size={18} /> },
        { href: '/app/timetable', label: t('navTimetable'), icon: <TimetableIcon size={18} /> },
        { href: '/app/cameras', label: t('navCameras'), icon: <CamerasIcon size={18} /> },
      ],
    },
    {
      name: t('navGroupInsights'),
      items: [
        { href: '/app/analytics', label: t('navAnalytics'), icon: <AnalyticsIcon size={18} /> },
        { href: '/app/reports', label: t('navReports'), icon: <ReportsIcon size={18} /> },
        {
          href: '/app/risk',
          label: t('navRiskRadar'),
          icon: <RiskIcon size={18} />,
          badge: 'Pro',
          badgeTone: 'purple',
          planGate: 'Pro',
        },
      ],
    },
    {
      name: t('navGroupRequests'),
      items: [
        {
          href: '/app/leave',
          label: t('navLeave'),
          icon: <LeaveIcon size={18} />,
          badge: 'Adv',
          badgeTone: 'purple',
          planGate: 'Advanced',
        },
        { href: '/app/disputes', label: t('navDisputes'), icon: <DisputesIcon size={18} /> },
      ],
    },
    ...(['STUDENT', 'PARENT'].includes(user.role) ? [{
      name: t('navGroupPortal'),
      items: [{ href: '/portal', label: t('navMyPortal'), icon: <StudentsIcon size={18} /> }],
    }] : []),
    // B1d: tenant administration — only for roles the backend allows on /admin/**
    ...(['INSTITUTION_ADMIN', 'HOD'].includes(user.role) ? [{
      name: t('navGroupAdministration'),
      items: [
        { href: '/app/admin', label: t('navAdminHome'), icon: <SettingsIcon size={18} /> },
        { href: '/app/college', label: t('navCollegeOps'), icon: <StudentsIcon size={18} /> },
        { href: '/app/admin/invites', label: t('navInvites'), icon: <UserIcon size={18} /> },
        { href: '/app/admin/join-requests', label: t('navJoinRequests'), icon: <ReviewIcon size={18} /> },
        { href: '/app/admin/auth-events', label: t('navAuthEvents'), icon: <BellIcon size={18} /> },
        ...(user.role === 'INSTITUTION_ADMIN' ? [
          { href: '/app/admin/audit-log', label: t('navAuditLog'), icon: <ReviewIcon size={18} /> },
          { href: '/app/admin/plan', label: t('navPlanBilling'), icon: <SettingsIcon size={18} /> },
          { href: '/app/admin/integrations', label: t('navIntegrations'), icon: <StudentsIcon size={18} /> },
        ] : []),
        { href: '/app/admin/users', label: t('navUsers'), icon: <StudentsIcon size={18} /> },
      ],
    }] : []),
    {
      name: t('navGroupAccount'),
      items: [
        {
          href: '/app/notifications',
          label: t('navNotifications'),
          icon: <BellIcon size={18} />,
          badge: unreadCount > 0 ? String(unreadCount) : undefined,
          badgeTone: 'blue',
        },
        { href: '/app/settings', label: t('navSettings'), icon: <SettingsIcon size={18} /> },
        { href: '/app/settings/two-factor', label: t('navTwoFactorSecurity'), icon: <SettingsIcon size={18} /> },
        { href: '/app/help', label: t('navHelp'), icon: <HelpIcon size={18} /> },
      ],
    },
  ];

  // B4 fix: breadcrumbs derived from pathname unless explicitly supplied
  const resolvedCrumbs: Crumb[] = crumbs ?? derivecrumbs(pathname, t);

  const filteredNotifications = notifications.filter((n) =>
    notifFilter === 'unread' ? !n.read : true
  );

  // ── Sidebar inner content ───────────────────────────────────────────────────
  const sidebarNav = (
    <nav className="cs-sidebar-nav" aria-label={t('shellInteriorSections')}>
      {navGroups.map((group) => (
        <div key={group.name} className="cs-sidebar-group">
          {!collapsed && <div className="cs-sidebar-group-title">{group.name}</div>}
          {group.items.map((item) => {
            const isActive =
              pathname === item.href ||
              (item.href !== '/app' && pathname.startsWith(item.href));

            return (
              <Link
                key={item.href}
                href={item.href}
                className={`cs-sidebar-link ${isActive ? 'is-active' : ''}`}
                // B1 fix: tooltip on collapsed items
                title={collapsed ? item.label : undefined}
                // B1 fix: aria-label for collapsed icon-only links
                aria-label={collapsed ? item.label : undefined}
                onClick={() => setMobileDrawerOpen(false)}
                aria-current={isActive ? 'page' : undefined}
              >
                <span className="cs-sidebar-icon" aria-hidden="true">
                  {item.icon}
                </span>
                {!collapsed && (
                  <>
                    <span className="cs-sidebar-label">{item.label}</span>
                    {item.planGate && (
                      <span className="cs-lock-indicator" title={t('shellAvailableOnPlan', { plan: item.planGate })}>
                        <LockIcon size={12} />
                      </span>
                    )}
                    {item.badge && (
                      <span
                        className={`cs-sidebar-badge ${
                          item.badgeTone ? `tone-${item.badgeTone}` : ''
                        }`}
                      >
                        {item.badge}
                      </span>
                    )}
                  </>
                )}
              </Link>
            );
          })}
        </div>
      ))}
    </nav>
  );

  // ── Main sidebar element ────────────────────────────────────────────────────
  const sidebar = (
    <aside
      className={`cs-app-sidebar ${collapsed ? 'is-collapsed' : ''} ${mobileDrawerOpen ? 'is-mobile-open' : ''}`}
      aria-label={t('shellFacultyNavigation')}
    >
      {/* B3 fix: use Logo component instead of old "C" tile */}
      <div className="cs-sidebar-header">
        <Link
          href="/app"
          className="cs-brand-link"
          onClick={() => setMobileDrawerOpen(false)}
          aria-label={t('navDashboard')}
        >
          {collapsed ? (
            /* B1 fix: clicking mark in collapsed rail expands sidebar */
            <span
              onClick={(e) => { e.preventDefault(); toggleCollapsed(); }}
              style={{ cursor: 'pointer', display: 'flex' }}
              role="button"
              aria-label={t('shellExpandSidebar')}
              tabIndex={0}
              onKeyDown={(e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); toggleCollapsed(); } }}
            >
              <Logo variant="mark" tone="auto" size={28} decorative />
            </span>
          ) : (
            <Logo variant="lockup" tone="auto" size={28} decorative />
          )}
        </Link>
        {/* B1 fix: toggle button always visible in sidebar header */}
        <button
          type="button"
          className="cs-sidebar-collapse-btn"
          onClick={toggleCollapsed}
          aria-label={collapsed ? t('shellExpandSidebar') : t('shellCollapseSidebar')}
          aria-expanded={!collapsed}
          title={`${collapsed ? t('shellExpandSidebar') : t('shellCollapseSidebar')} (])`}
        >
          {collapsed ? <ChevronRightIcon size={16} /> : <ChevronLeftIcon size={16} />}
        </button>
      </div>

      <div className="cs-sidebar-role-indicator">
        {!collapsed && (
          <div className="cs-role-badge-row">
            <span className="cs-sidebar-role-tag">{t('shellFacultyWorkspace')}</span>
            {isDev && <span className="cs-dev-pill" title="NODE_ENV is development">DEV</span>}
          </div>
        )}
      </div>

      {/* B5 fix: only the nav list scrolls */}
      {sidebarNav}

      {/* Sidebar Footer — pinned */}
      <div className="cs-sidebar-footer">
        {!collapsed && (
          <div className="cs-sidebar-user-card">
            <Avatar name={user.fullName} size="sm" />
            <div className="cs-sidebar-user-info">
              <span className="cs-sidebar-user-name">{user.fullName}</span>
              <span className="cs-sidebar-user-role">{formatRoleLabel(user.role)}</span>
            </div>
          </div>
        )}
        <div className="cs-sidebar-footer-actions">
          <button
            type="button"
            className="cs-quick-palette-trigger"
            onClick={() => setCommandPaletteOpen(true)}
            title={t('shellSearchShortcuts')}
            aria-label={t('shellOpenCommandPalette')}
          >
            <KbdIcon size={16} />
            {!collapsed && <span>Ctrl+K</span>}
          </button>
          <div className="cs-theme-holder">
            <ThemeToggle />
          </div>
        </div>
      </div>
    </aside>
  );

  return (
    <div className={`cs-app-layout ${collapsed ? 'is-collapsed' : ''}`}>
      {/* Global Command Palette */}
      <CommandPalette />

      {/* Mobile Drawer Overlay */}
      {mobileDrawerOpen && (
        <div
          className="cs-mobile-backdrop"
          onClick={() => setMobileDrawerOpen(false)}
          aria-hidden="true"
        />
      )}

      {/* ── Sidebar ────────────────────────────────────────────────────────── */}
      {sidebar}

      {/* ── Main Content Area ──────────────────────────────────────────────── */}
      <div className="cs-app-main-panel">
        {/* Topbar */}
        <header className="cs-app-topbar">
          <div className="cs-topbar-left">
            {/* B1 fix: mobile menu button AND collapse toggle always reachable in topbar */}
            <button
              type="button"
              className="cs-topbar-mobile-btn"
              onClick={() => isMobile ? setMobileDrawerOpen(true) : toggleCollapsed()}
              aria-label={isMobile ? t('shellOpenNavMenu') : (collapsed ? t('shellExpandSidebar') : t('shellCollapseSidebar'))}
            >
              {isMobile ? (
                <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                  <line x1="3" y1="12" x2="21" y2="12" />
                  <line x1="3" y1="6" x2="21" y2="6" />
                  <line x1="3" y1="18" x2="21" y2="18" />
                </svg>
              ) : (
                collapsed ? <ChevronRightIcon size={18} /> : <ChevronLeftIcon size={18} />
              )}
            </button>

            {/* B4 fix: breadcrumbs derived from pathname */}
            <Breadcrumbs crumbs={resolvedCrumbs} />
          </div>

          <div className="cs-topbar-center">
            {/* Global Search / Command Palette Bar */}
            <button
              type="button"
              className="cs-topbar-search-btn"
              onClick={() => setCommandPaletteOpen(true)}
              aria-label={t('shellOpenCommandPalette')}
            >
              <SearchIcon size={16} />
              <span className="cs-search-placeholder">{t('shellSearchPlaceholder')}</span>
              <kbd className="cs-search-kbd">Ctrl+K</kbd>
            </button>
          </div>

          <div className="cs-topbar-right">
            {/* Quick "Take attendance" button */}
            <Link
              href="/app/teacher"
              className="cs-topbar-quick-take-btn button-primary cs-button"
              title={t('shellTakeAttendance')}
            >
              <CameraIcon size={16} />
              <span className="cs-quick-take-text">{t('shellTakeAttendance')}</span>
            </Link>

            {/* B6 fix: Language switch — neutral "Partial" badge, no red styling */}
            <button
              type="button"
              className="cs-lang-toggle-btn"
              onClick={toggleLanguage}
              title={language === 'en'
                ? t('translationPartialTitle')
                : 'Switch to English'}
              aria-label={language === 'en'
                ? `Language: English. ${t('translationPartialTitle')}`
                : 'Language: हिन्दी. Switch to English.'}
            >
              <span className="cs-lang-code">{language === 'en' ? 'EN' : 'हिन्दी'}</span>
              {!isFullyTranslated() && (
                <span
                  className="cs-lang-partial-tag"
                  title={t('translationPartialTitle')}
                >
                  {t('translationPartialBadge')}
                </span>
              )}
            </button>

            {/* Theme Toggle */}
            <div className="cs-topbar-theme-wrap">
              <ThemeToggle />
            </div>

            {/* Notification Bell */}
            <div className="cs-notif-dropdown-wrap" ref={notifRef}>
              <button
                type="button"
                className="cs-topbar-icon-btn"
                onClick={() => setNotificationsOpen((o) => !o)}
                aria-label={t('shellNotifications')}
                aria-expanded={notificationsOpen}
              >
                <BellIcon size={18} />
                {unreadCount > 0 && (
                  <span className="cs-notif-badge tabular-nums">{unreadCount}</span>
                )}
              </button>

              {notificationsOpen && (
                <div className="cs-notif-dropdown" role="region" aria-label={t('shellNotifications')}>
                  <div className="cs-notif-dropdown-head">
                    <div className="cs-notif-head-title">
                      <span>{t('shellNotifications')}</span>
                      {unreadCount > 0 && (
                        <span className="cs-notif-unread-pill">{t('shellUnreadCount', { count: unreadCount })}</span>
                      )}
                    </div>
                    {unreadCount > 0 && (
                      <button
                        type="button"
                        className="cs-notif-mark-all"
                        onClick={markAllNotificationsRead}
                      >
                        {t('shellMarkAllRead')}
                      </button>
                    )}
                  </div>

                  <div className="cs-notif-filter-tabs">
                    <button
                      type="button"
                      className={`cs-notif-filter-tab ${notifFilter === 'all' ? 'is-active' : ''}`}
                      onClick={() => setNotifFilter('all')}
                    >
                      {t('commonAll')} ({notifications.length})
                    </button>
                    <button
                      type="button"
                      className={`cs-notif-filter-tab ${notifFilter === 'unread' ? 'is-active' : ''}`}
                      onClick={() => setNotifFilter('unread')}
                    >
                      {t('commonUnread')} ({unreadCount})
                    </button>
                  </div>

                  <div className="cs-notif-list">
                    {filteredNotifications.length === 0 ? (
                      <div className="cs-notif-empty">{t('shellNoNotifications')}</div>
                    ) : (
                      filteredNotifications.map((n) => (
                        <div
                          key={n.id}
                          className={`cs-notif-item ${!n.read ? 'is-unread' : ''}`}
                          onClick={() => {
                            markNotificationRead(n.id);
                            if (n.link) {
                              setNotificationsOpen(false);
                              router.push(n.link);
                            }
                          }}
                        >
                          <div className="cs-notif-item-body">
                            <div className="cs-notif-item-title">
                              {!n.read && <span className="cs-notif-dot" aria-hidden="true" />}
                              <span>{n.title}</span>
                            </div>
                            <div className="cs-notif-item-desc">{n.description}</div>
                            {/* B7 fix: timestamps in cs-mono */}
                            <span className="cs-notif-item-time cs-mono">{n.timestamp}</span>
                          </div>
                        </div>
                      ))
                    )}
                  </div>

                  <div className="cs-notif-dropdown-foot">
                    <Link
                      href="/app/notifications"
                      onClick={() => setNotificationsOpen(false)}
                      className="cs-notif-view-all"
                    >
                      {t('shellViewAllNotifications')}
                    </Link>
                  </div>
                </div>
              )}
            </div>

            {/* Profile Menu Dropdown */}
            <div className="cs-profile-dropdown-wrap" ref={profileRef}>
              <button
                type="button"
                className="cs-topbar-user-btn"
                onClick={() => setProfileOpen((o) => !o)}
                aria-label={t('shellMyProfile')}
                aria-expanded={profileOpen}
              >
                <Avatar name={user.fullName} size="sm" />
                <span className="cs-user-pill-name">{user.fullName.split(' ')[0]}</span>
              </button>

              {profileOpen && (
                <div className="cs-profile-dropdown" role="menu" aria-label={t('shellMyProfile')}>
                  <div className="cs-profile-header">
                    <Avatar name={user.fullName} size="md" />
                    <div className="cs-profile-details">
                      <span className="cs-profile-name">{user.fullName}</span>
                      <span className="cs-profile-role-badge">{formatRoleLabel(user.role)}</span>
                      <span className="cs-profile-email">{user.username}</span>
                    </div>
                  </div>

                  <div className="cs-profile-menu-links">
                    <Link href="/app/settings?tab=profile" role="menuitem" className="cs-profile-menu-item" onClick={() => setProfileOpen(false)}>
                      <UserIcon size={16} />
                      <span>{t('shellMyProfile')}</span>
                    </Link>
                    <Link href="/app/settings" role="menuitem" className="cs-profile-menu-item" onClick={() => setProfileOpen(false)}>
                      <SettingsIcon size={16} />
                      <span>{t('navSettings')}</span>
                    </Link>
                    <Link href="/app/settings?tab=appearance" role="menuitem" className="cs-profile-menu-item" onClick={() => setProfileOpen(false)}>
                      <span className="cs-menu-icon-wrap" aria-hidden="true">
                        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                          <circle cx="12" cy="12" r="5" />
                          <path d="M12 1v2M12 21v2M4.2 4.2l1.4 1.4M18.4 18.4l1.4 1.4M1 12h2M21 12h2M4.2 19.8l1.4-1.4M18.4 5.6l1.4-1.4" />
                        </svg>
                      </span>
                      <span>{t('shellAppearance')}</span>
                    </Link>
                    {/* B1 fix: Reset layout option */}
                    <button
                      type="button"
                      role="menuitem"
                      className="cs-profile-menu-item"
                      onClick={() => {
                        try { localStorage.removeItem(SIDEBAR_KEY); } catch {}
                        setUserPrefCollapsed(false);
                        setProfileOpen(false);
                      }}
                    >
                      <span className="cs-menu-icon-wrap" aria-hidden="true">
                        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
                          <path d="M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8" />
                          <path d="M3 3v5h5" />
                        </svg>
                      </span>
                      <span>{t('shellResetLayout')}</span>
                    </button>
                    <button
                      type="button"
                      role="menuitem"
                      className="cs-profile-menu-item"
                      onClick={() => {
                        setProfileOpen(false);
                        setShortcutsModalOpen(true);
                      }}
                    >
                      <KbdIcon size={16} />
                      <span>{t('shellKeyboardShortcuts')}</span>
                      <kbd className="cs-menu-kbd">?</kbd>
                    </button>
                    <Link href="/app/help" role="menuitem" className="cs-profile-menu-item" onClick={() => setProfileOpen(false)}>
                      <HelpIcon size={16} />
                      <span>{t('shellHelpSupport')}</span>
                    </Link>
                  </div>

                  <div className="cs-profile-menu-foot">
                    <button
                      type="button"
                      role="menuitem"
                      className="cs-profile-menu-item"
                      onClick={handleSignOutAll}
                    >
                      <LockIcon size={16} />
                      <span>{t('shellLogoutAllDevices')}</span>
                    </button>
                    <button
                      type="button"
                      role="menuitem"
                      className="cs-profile-signout-btn"
                      onClick={handleSignOut}
                    >
                      <SignOutIcon size={16} />
                      <span>{t('shellSignOut')}</span>
                    </button>
                  </div>
                </div>
              )}
            </div>
          </div>
        </header>

        {/* Development Mode Hint */}
        {isDev && (
          <div className="cs-dev-hint-banner" role="status">
            <span>{t('shellDevModeBanner')}</span>
          </div>
        )}

        {/* Main Content Area */}
        <main id="main-content" className="cs-app-content">
          <div className="cs-app-content-container">
            {title && (
              <div className="cs-page-header">
                <div>
                  <h1 className="cs-page-title">{title}</h1>
                </div>
                {actions && <div className="cs-page-actions">{actions}</div>}
              </div>
            )}
            {children}
          </div>
        </main>

        {/* Mobile Bottom Navigation Bar */}
        <nav className="cs-mobile-bottom-bar" aria-label={t('shellMobileBottomNav')}>
          <Link href="/app" className={`cs-bottom-nav-item ${pathname === '/app' ? 'is-active' : ''}`}>
            <DashboardIcon size={20} />
            <span className="cs-bottom-label">{t('navDashboard')}</span>
          </Link>
          <Link href="/app/today" className={`cs-bottom-nav-item ${pathname === '/app/today' ? 'is-active' : ''}`}>
            <TodayIcon size={20} />
            <span className="cs-bottom-label">{t('navToday')}</span>
          </Link>
          <Link href="/app/teacher" className={`cs-bottom-nav-item cs-bottom-nav-take ${pathname === '/app/teacher' ? 'is-active' : ''}`}>
            <CameraIcon size={22} />
            <span className="cs-bottom-label">{t('shellCapture')}</span>
          </Link>
          <Link href="/app/review" className={`cs-bottom-nav-item ${pathname === '/app/review' ? 'is-active' : ''}`}>
            <ReviewIcon size={20} />
            <span className="cs-bottom-label">{t('shellReview')}</span>
          </Link>
          <button
            type="button"
            className="cs-bottom-nav-item"
            onClick={() => setMobileDrawerOpen(true)}
            aria-label={t('shellMoreNavigation')}
          >
            <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2">
              <circle cx="12" cy="12" r="1" />
              <circle cx="19" cy="12" r="1" />
              <circle cx="5" cy="12" r="1" />
            </svg>
            <span className="cs-bottom-label">{t('shellMore')}</span>
          </button>
        </nav>
      </div>

      {/* Keyboard Shortcuts Modal */}
      {shortcutsModalOpen && (
        <div
          className="cs-palette-backdrop"
          role="dialog"
          aria-modal="true"
          aria-labelledby="cs-shortcuts-title"
          onClick={() => setShortcutsModalOpen(false)}
        >
          <div className="cs-shortcuts-modal" onClick={(e) => e.stopPropagation()}>
            <div className="cs-shortcuts-head">
              <h2 id="cs-shortcuts-title">{t('shortcutsTitle')}</h2>
              <button
                type="button"
                className="cs-palette-close-btn"
                onClick={() => setShortcutsModalOpen(false)}
                aria-label={t('commonClose')}
              >
                &times;
              </button>
            </div>
            <div className="cs-shortcuts-body">
              <div className="cs-shortcut-row">
                <span>{t('shortcutsOpenPalette')}</span>
                <span><kbd>Ctrl</kbd> + <kbd>K</kbd></span>
              </div>
              <div className="cs-shortcut-row">
                <span>{t('shellToggleSidebar')}</span>
                <span><kbd>[</kbd></span>
              </div>
              <div className="cs-shortcut-row">
                <span>{t('shortcutsShowShortcuts')}</span>
                <span><kbd>?</kbd></span>
              </div>
              <div className="cs-shortcut-row">
                <span>{t('shortcutsNavigateTabs')}</span>
                <span><kbd>←</kbd> <kbd>→</kbd></span>
              </div>
              <div className="cs-shortcut-row">
                <span>{t('shortcutsCloseModals')}</span>
                <span><kbd>Esc</kbd></span>
              </div>
              <div className="cs-shortcut-row">
                <span>{t('shortcutsToggleTheme')}</span>
                <span><kbd>Ctrl</kbd> + <kbd>Shift</kbd> + <kbd>D</kbd></span>
              </div>
            </div>
            <div className="cs-shortcuts-foot">
              <button
                type="button"
                className="button-secondary cs-button"
                onClick={() => setShortcutsModalOpen(false)}
              >
                {t('commonGotIt')}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
