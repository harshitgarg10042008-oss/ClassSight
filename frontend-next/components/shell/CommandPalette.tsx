'use client';

import React, { useEffect, useRef, useState } from 'react';
import { useRouter } from 'next/navigation';
import { useApp } from '../AppContext';
import { useI18n, type TranslationKey } from '@/lib/i18n';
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
  CloseIcon,
} from '../ui/Icons';

interface PaletteItem {
  id: string;
  categoryKey: TranslationKey;
  titleKey: TranslationKey;
  subtitleKey?: TranslationKey;
  icon: React.ReactNode;
  onSelect: () => void;
}

export function CommandPalette() {
  const router = useRouter();
  const { t } = useI18n();
  const { commandPaletteOpen, setCommandPaletteOpen, toggleLanguage } = useApp();
  const [query, setQuery] = useState('');
  const [selectedIndex, setSelectedIndex] = useState(0);
  const inputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    if (commandPaletteOpen) {
      setQuery('');
      setSelectedIndex(0);
      setTimeout(() => inputRef.current?.focus(), 50);

      function onGlobalKeyDown(e: KeyboardEvent) {
        if (e.key === 'Escape') {
          e.preventDefault();
          setCommandPaletteOpen(false);
        }
      }
      window.addEventListener('keydown', onGlobalKeyDown);
      return () => window.removeEventListener('keydown', onGlobalKeyDown);
    }
  }, [commandPaletteOpen, setCommandPaletteOpen]);

  const nav = (id: string, titleKey: TranslationKey, subKey: TranslationKey, href: string, icon: React.ReactNode): PaletteItem => ({
    id, categoryKey: 'cpCatNavigation', titleKey, subtitleKey: subKey, icon, onSelect: () => router.push(href),
  });

  const items: PaletteItem[] = [
    nav('nav-dashboard', 'navDashboard', 'cpNavDashboardSub', '/app', <DashboardIcon size={18} />),
    nav('nav-today', 'navToday', 'cpNavTodaySub', '/app/today', <TodayIcon size={18} />),
    nav('nav-capture', 'navTakeAttendance', 'cpNavCaptureSub', '/app/teacher', <CameraIcon size={18} />),
    nav('nav-review', 'navReviewQueue', 'cpNavReviewSub', '/app/review', <ReviewIcon size={18} />),
    nav('nav-sessions', 'navSessions', 'cpNavSessionsSub', '/app/sessions', <SessionsIcon size={18} />),
    nav('nav-classes', 'navClasses', 'cpNavClassesSub', '/app/classes', <ClassesIcon size={18} />),
    nav('nav-enrollment', 'navEnrollment', 'cpNavEnrollmentSub', '/app/enrollment', <EnrollIcon size={18} />),
    nav('nav-students', 'navStudents', 'cpNavStudentsSub', '/app/students', <StudentsIcon size={18} />),
    nav('nav-timetable', 'navTimetable', 'cpNavTimetableSub', '/app/timetable', <TimetableIcon size={18} />),
    nav('nav-cameras', 'navCameras', 'cpNavCamerasSub', '/app/cameras', <CamerasIcon size={18} />),
    nav('nav-analytics', 'navAnalytics', 'cpNavAnalyticsSub', '/app/analytics', <AnalyticsIcon size={18} />),
    nav('nav-reports', 'navReports', 'cpNavReportsSub', '/app/reports', <ReportsIcon size={18} />),
    nav('nav-risk', 'navRiskRadar', 'cpNavRiskSub', '/app/risk', <RiskIcon size={18} />),
    nav('nav-leave', 'navLeave', 'cpNavLeaveSub', '/app/leave', <LeaveIcon size={18} />),
    nav('nav-disputes', 'navDisputes', 'cpNavDisputesSub', '/app/disputes', <DisputesIcon size={18} />),
    nav('nav-notifications', 'navNotifications', 'cpNavNotificationsSub', '/app/notifications', <BellIcon size={18} />),
    nav('nav-settings', 'navSettings', 'cpNavSettingsSub', '/app/settings', <SettingsIcon size={18} />),
    nav('nav-help', 'navHelp', 'cpNavHelpSub', '/app/help', <HelpIcon size={18} />),
    {
      id: 'act-capture-now',
      categoryKey: 'cpCatActions',
      titleKey: 'cpActCaptureTitle',
      subtitleKey: 'cpActCaptureSub',
      icon: <CameraIcon size={18} />,
      onSelect: () => router.push('/app/teacher'),
    },
    {
      id: 'act-enrol-now',
      categoryKey: 'cpCatActions',
      titleKey: 'cpActEnrolTitle',
      subtitleKey: 'cpActEnrolSub',
      icon: <EnrollIcon size={18} />,
      onSelect: () => router.push('/app/enrollment'),
    },
    {
      id: 'act-toggle-lang',
      categoryKey: 'cpCatActions',
      titleKey: 'cpActLangTitle',
      subtitleKey: 'cpActLangSub',
      icon: <SearchIcon size={18} />,
      onSelect: () => toggleLanguage(),
    },
    {
      id: 'act-export-analytics',
      categoryKey: 'cpCatActions',
      titleKey: 'cpActExportTitle',
      subtitleKey: 'cpActExportSub',
      icon: <AnalyticsIcon size={18} />,
      onSelect: () => router.push('/app/analytics'),
    },
  ];

  const filtered = items.filter((item) => {
    const q = query.toLowerCase().trim();
    if (!q) return true;
    const hay = [t(item.titleKey), t(item.subtitleKey ?? item.titleKey), t(item.categoryKey)].join(' ').toLowerCase();
    return hay.includes(q);
  });

  function handleSelect(index: number) {
    const item = filtered[index];
    if (item) {
      setCommandPaletteOpen(false);
      item.onSelect();
    }
  }

  function handleKeyDown(e: React.KeyboardEvent) {
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setSelectedIndex((prev) => (prev + 1) % (filtered.length || 1));
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setSelectedIndex((prev) => (prev - 1 + filtered.length) % (filtered.length || 1));
    } else if (e.key === 'Enter') {
      e.preventDefault();
      handleSelect(selectedIndex);
    } else if (e.key === 'Escape') {
      e.preventDefault();
      setCommandPaletteOpen(false);
    }
  }

  if (!commandPaletteOpen) return null;

  return (
    <div
      className="cs-palette-backdrop"
      role="dialog"
      aria-modal="true"
      aria-labelledby="cs-palette-title"
      onClick={() => setCommandPaletteOpen(false)}
    >
      <div
        className="cs-palette-modal"
        onClick={(e) => e.stopPropagation()}
        onKeyDown={handleKeyDown}
      >
        <div className="cs-palette-header">
          <span className="cs-palette-search-icon" aria-hidden="true">
            <SearchIcon size={18} />
          </span>
          <input
            ref={inputRef}
            id="cs-palette-title"
            type="text"
            className="cs-palette-input"
            placeholder={t('cpPlaceholder')}
            value={query}
            onChange={(e) => {
              setQuery(e.target.value);
              setSelectedIndex(0);
            }}
          />
          <button
            type="button"
            className="cs-palette-close-btn"
            onClick={() => setCommandPaletteOpen(false)}
            aria-label={t('cpCloseAria')}
          >
            <CloseIcon size={16} />
          </button>
        </div>

        <div className="cs-palette-results" role="listbox">
          {filtered.length === 0 ? (
            <div className="cs-palette-empty">
              {t('cpEmpty')} &ldquo;{query}&rdquo;
            </div>
          ) : (
            filtered.map((item, idx) => {
              const isSelected = idx === selectedIndex;
              return (
                <div
                  key={item.id}
                  role="option"
                  aria-selected={isSelected}
                  className={`cs-palette-item ${isSelected ? 'is-selected' : ''}`}
                  onMouseEnter={() => setSelectedIndex(idx)}
                  onClick={() => handleSelect(idx)}
                >
                  <div className="cs-palette-item-icon">{item.icon}</div>
                  <div className="cs-palette-item-info">
                    <div className="cs-palette-item-title">
                      {t(item.titleKey)}
                      <span className="cs-palette-item-cat">{t(item.categoryKey)}</span>
                    </div>
                    {item.subtitleKey && (
                      <div className="cs-palette-item-sub">{t(item.subtitleKey)}</div>
                    )}
                  </div>
                  {isSelected && (
                    <span className="cs-palette-item-enter" aria-hidden="true">
                      ↵
                    </span>
                  )}
                </div>
              );
            })
          )}
        </div>

        <div className="cs-palette-footer">
          <div className="cs-palette-shortcut-hints">
            <span><kbd>↑</kbd><kbd>↓</kbd> {t('cpVerbNavigate')}</span>
            <span><kbd>↵</kbd> {t('cpVerbSelect')}</span>
            <span><kbd>Esc</kbd> {t('cpVerbClose')}</span>
          </div>
          <div className="cs-palette-tag">{t('cpFooterTag')}</div>
        </div>
      </div>
    </div>
  );
}

