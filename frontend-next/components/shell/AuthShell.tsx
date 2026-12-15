'use client';

import React from 'react';
import Link from 'next/link';
import { site } from '@/config/site';
import { ThemeToggle } from '../ui/ThemeToggle';
import { LanguageSwitch } from '../ui/ToolsAndBadges';
import { Logo } from '../brand/Logo';
import { useI18n } from '@/lib/i18n';

export function AuthShell({
  children,
  badge,
  title,
  subtitle,
  footerLink,
  centered = false,
}: {
  children: React.ReactNode;
  badge?: string;
  title: string;
  subtitle?: string;
  footerLink?: { text: string; href: string; actionText: string };
  centered?: boolean;
}) {
  const { t } = useI18n();
  const resolvedBadge = badge ?? t('authEyebrow');
  return (
    <div className={centered ? 'cs-auth-shell cs-auth-shell--centered' : 'cs-auth-shell'}>
      {/* Brand Panel (Left) */}
      <aside className="cs-auth-brand-panel">
        <div className="cs-auth-brand-header">
          <Link href="/" className="cs-brand-link" aria-label={t('authHomeAria')}>
            <Logo variant="lockup" tone="onDark" size={32} decorative />
          </Link>
          <div className="cs-auth-theme-tools">
            <LanguageSwitch />
            <ThemeToggle />
          </div>
        </div>

        <div className="cs-auth-brand-content">
          <span className="cs-auth-tag">{t('authShellTag')}</span>
          <h2 className="cs-auth-headline">
            {t('authShellHeadline')}
          </h2>
          <p className="cs-auth-subtext">
            {t('authShellSubtext')}
          </p>

          <div className="cs-auth-quote-card">
            <div className="cs-quote-chips">
              <span className="cs-tier-chip cs-tier-tier-auto cs-tier-sm"><span className="cs-tier-icon">✓</span> AUTO</span>
              <span className="cs-tier-chip cs-tier-tier-review cs-tier-sm"><span className="cs-tier-icon">?</span> REVIEW</span>
              <span className="cs-tier-chip cs-tier-tier-unknown cs-tier-sm"><span className="cs-tier-icon">•</span> UNKNOWN</span>
            </div>
            <p className="cs-quote-text">
              {t('authShellQuote')}
            </p>
          </div>
        </div>

        <div className="cs-auth-brand-footer">
          <span>{t('authShellPrivacy1')}</span>
          <span>{t('authShellPrivacy2')}</span>
        </div>
      </aside>

      {/* Form Panel (Right) */}
      <main id="main-content" className="cs-auth-form-panel">
        {centered && (
          <div className="cs-auth-centered-bar">
            <Link href="/" className="cs-brand-link" aria-label={t('authHomeAria')}>
              <Logo variant="lockup" tone="auto" size={28} decorative />
            </Link>
            <div className="cs-auth-theme-tools">
              <LanguageSwitch />
              <ThemeToggle />
            </div>
          </div>
        )}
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
        </div>
      </main>
    </div>
  );
}

