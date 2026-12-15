'use client';

import React, { useState } from 'react';
import Link from 'next/link';
import { ThemeToggle } from '../ui/ThemeToggle';
import { LanguageSwitch } from '../ui/ToolsAndBadges';
import { Logo } from '../brand/Logo';
import { useI18n } from '@/lib/i18n';
import Scene3D from '../three/Scene3D';

type Mark = 'P' | 'A' | 'L';
const NEXT_MARK: Record<Mark, Mark> = { P: 'A', A: 'L', L: 'P' };

/**
 * Shared split auth layout: sticky context panel on the left (inline-start),
 * form on the right (inline-end) on desktop (>=1024px).
 * Below 1024px, context panel is hidden and the form takes full width.
 * On desktop (/signup), context panel stays sticky at 100dvh while only the form column scrolls.
 */
export function AuthShell({
  children,
  badge,
  title,
  subtitle,
  footerLink,
}: {
  children: React.ReactNode;
  badge?: string;
  title: string;
  subtitle?: string;
  footerLink?: { text: string; href: string; actionText: string };
}) {
  const { t } = useI18n();
  const resolvedBadge = badge ?? t('authEyebrow');
  const [typingFocus, setTypingFocus] = useState(false);

  const [sampleRows, setSampleRows] = useState<{ name: string; marks: Mark[] }[]>([
    { name: 'Student A', marks: ['P', 'P', 'P'] },
    { name: 'Student B', marks: ['P', 'A', 'P'] },
    { name: 'Student C', marks: ['P', 'L', 'P'] },
  ]);
  const markLabel: Record<Mark, string> = {
    P: t('authSheetMarkP'),
    A: t('authSheetMarkA'),
    L: t('authSheetMarkL'),
  };
  const totals = sampleRows.reduce(
    (acc, r) => {
      for (const m of r.marks) acc[m]++;
      return acc;
    },
    { P: 0, A: 0, L: 0 },
  );

  function cycleCell(rowIdx: number, colIdx: number) {
    setSampleRows((rows) =>
      rows.map((r, rI) =>
        rI !== rowIdx
          ? r
          : { ...r, marks: r.marks.map((m, cI) => (cI === colIdx ? NEXT_MARK[m] : m)) }
      )
    );
  }

  return (
    <div className="cs-auth-shell">
      {/* Context Panel (Left / inline-start) — sticky 100dvh on desktop, hidden below 1024px */}
      <aside className="cs-auth-brand-panel">
        <div className={`cs-auth-scene3d ${typingFocus ? 'is-typing-focus' : ''}`} aria-hidden="true">
          <Scene3D />
        </div>
        <div className="cs-auth-brand-content">
          <span className="cs-auth-tag">{t('authShellTag')}</span>
          <h2 className="cs-auth-headline">
            {t('authShellHeadline')}
          </h2>
          <p className="cs-auth-subtext">
            {t('authShellSubtext')}
          </p>

          <ul className="cs-auth-benefits cs-auth-benefits-animated">
            <li>{t('authBenefit1')}</li>
            <li>{t('authBenefit2')}</li>
            <li>{t('authBenefit3')}</li>
          </ul>

          <figure className="cs-auth-sheet">
            <figcaption className="cs-auth-sheet-caption">{t('authSheetCaption')}</figcaption>
            <table className="cs-auth-sheet-table">
              <thead>
                <tr>
                  <th scope="col">{t('authSheetStudent')}</th>
                  <th scope="col">1</th>
                  <th scope="col">2</th>
                  <th scope="col">3</th>
                </tr>
              </thead>
              <tbody>
                {sampleRows.map((row, rIdx) => (
                  <tr key={row.name}>
                    <td>{row.name}</td>
                    {row.marks.map((m, cIdx) => (
                      <td key={cIdx} className={m === 'P' ? 'cs-sheet-p' : m === 'A' ? 'cs-sheet-a' : 'cs-sheet-l'}>
                        <button
                          type="button"
                          className="cs-sheet-cell-btn"
                          onClick={() => cycleCell(rIdx, cIdx)}
                          aria-label={`${row.name} period ${cIdx + 1}: ${markLabel[m]}`}
                        >
                          {markLabel[m]}
                        </button>
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
            <div className="cs-sheet-totals" aria-live="polite">
              <span>{t('authSheetTotals', { p: totals.P, a: totals.A, l: totals.L })}</span>
            </div>
          </figure>

          <p className="cs-auth-pilot-line">{t('authPilotLine')}</p>
        </div>

        <div className="cs-auth-brand-footer">
          <span>{t('authShellPrivacy1')}</span>
          <span>{t('authShellPrivacy2')}</span>
        </div>
      </aside>

      {/* Form Panel (Right / inline-end) */}
      <main
        id="main-content"
        className="cs-auth-form-panel"
        onFocusCapture={(e) => {
          const tag = (e.target as HTMLElement)?.tagName;
          if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT') setTypingFocus(true);
        }}
        onBlurCapture={() => setTypingFocus(false)}
      >
        <div className="cs-auth-topbar">
          <Link href="/" className="cs-brand-link" aria-label={t('authHomeAria')}>
            <Logo variant="lockup" tone="auto" size={28} decorative />
          </Link>
          <div className="cs-auth-theme-tools">
            <LanguageSwitch />
            <ThemeToggle />
          </div>
        </div>
        <div className="cs-auth-card-container">
          <div className="cs-auth-card-header">
            <span className="cs-eyebrow">{resolvedBadge}</span>
            <h1 className="cs-auth-card-title">{title}</h1>
            {subtitle && <p className="cs-auth-card-subtitle">{subtitle}</p>}
          </div>

          <div className="cs-auth-card-body">
            {children}
          </div>

          {footerLink && (
            <div className="cs-auth-card-footer">
              <span>{footerLink.text} </span>
              <Link href={footerLink.href} className="cs-auth-footer-link">
                {footerLink.actionText}
              </Link>
            </div>
          )}
          <div className="cs-auth-legal">
            <Link href="/privacy" className="cs-auth-footer-link">{t('pubFooterPrivacy')}</Link>
            <span aria-hidden="true">·</span>
            <Link href="/terms" className="cs-auth-footer-link">{t('pubFooterTerms')}</Link>
          </div>
        </div>
        <p className="cs-auth-mobile-tagline">{t('authFormTagline')}</p>
      </main>
    </div>
  );
}
