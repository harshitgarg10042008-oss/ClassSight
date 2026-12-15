'use client';

import React from 'react';
import Link from 'next/link';
import { ThemeToggle } from '../ui/ThemeToggle';
import { LanguageSwitch } from '../ui/ToolsAndBadges';
import { Logo } from '../brand/Logo';
import { useI18n } from '@/lib/i18n';
import Scene3D from '../three/Scene3D';

/**
 * Shared split auth layout: form on the left, context panel on the right.
 * The context panel is hidden below tablet width (see components.css
 * @media max-width:1024px) and the form goes full width.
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

  // Fake sample sheet — no real faces, names or photos.
  const sampleRows: { name: string; marks: ('P' | 'A' | 'L')[] }[] = [
    { name: 'Student A', marks: ['P', 'P', 'P'] },
    { name: 'Student B', marks: ['P', 'A', 'P'] },
    { name: 'Student C', marks: ['P', 'L', 'P'] },
  ];
  const markLabel = { P: t('authSheetMarkP'), A: t('authSheetMarkA'), L: t('authSheetMarkL') };

  return (
    <div className="cs-auth-shell">
      {/* Form Panel (Left) */}
      <main id="main-content" className="cs-auth-form-panel">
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

      {/* Context Panel (Right) — hidden below tablet width */}
      <aside className="cs-auth-brand-panel">
        <div className="cs-auth-scene3d" aria-hidden="true">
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

          <ul className="cs-auth-benefits">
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
                {sampleRows.map((row) => (
                  <tr key={row.name}>
                    <td>{row.name}</td>
                    {row.marks.map((m, i) => (
                      <td key={i} className={m === 'P' ? 'cs-sheet-p' : m === 'A' ? 'cs-sheet-a' : 'cs-sheet-l'}>
                        {markLabel[m]}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </figure>

          <p className="cs-auth-pilot-line">{t('authPilotLine')}</p>
        </div>

        <div className="cs-auth-brand-footer">
          <span>{t('authShellPrivacy1')}</span>
          <span>{t('authShellPrivacy2')}</span>
        </div>
      </aside>
    </div>
  );
}
