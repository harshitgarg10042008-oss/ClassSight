'use client';

import React, { useState } from 'react';
import Link from 'next/link';
import { site } from '@/config/site';
import { ThemeToggle } from '../ui/ThemeToggle';
import { LanguageSwitch } from '../ui/ToolsAndBadges';
import { Logo } from '../brand/Logo';
import { useI18n } from '@/lib/i18n';
import { PublicEffects } from '../public/PublicEffects';
import { CloseIcon } from '../ui/Icons';

export function PublicShell({ children }: { children: React.ReactNode }) {
  const { t } = useI18n();
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [solutionsOpen, setSolutionsOpen] = useState(false);

  return (
    <div className="cs-public-shell">
      <PublicEffects />
      {/* Sticky Header */}
      <header className="cs-public-header">
        <div className="cs-public-nav-container">
          <Link href="/" className="cs-brand-link" aria-label="ClassSight Home">
            <Logo variant="lockup" tone="auto" size={30} decorative />
          </Link>

          <nav className="cs-desktop-nav" aria-label="Main Navigation">
            <Link href="/features" className="cs-nav-link">{t('pubNavFeatures')}</Link>
            <div
              className="cs-nav-dropdown-wrapper"
              onMouseEnter={() => setSolutionsOpen(true)}
              onMouseLeave={() => setSolutionsOpen(false)}
            >
              <button
                type="button"
                className="cs-nav-link cs-dropdown-trigger"
                onClick={() => setSolutionsOpen((prev) => !prev)}
                aria-expanded={solutionsOpen}
              >
                <span>{t('pubNavSolutions')}</span>
                <span className="cs-chevron" aria-hidden="true">▾</span>
              </button>
              {solutionsOpen && (
                <div className="cs-mega-menu">
                  <div className="cs-mega-grid">
                    <Link href="/solutions/colleges" className="cs-mega-item" onClick={() => setSolutionsOpen(false)}>
                      <strong>{t('pubSolColleges')}</strong>
                      <span>{t('pubSolCollegesDesc')}</span>
                    </Link>
                    <Link href="/solutions/schools" className="cs-mega-item" onClick={() => setSolutionsOpen(false)}>
                      <strong>{t('pubSolSchools')}</strong>
                      <span>{t('pubSolSchoolsDesc')}</span>
                    </Link>
                    <Link href="/solutions/coaching" className="cs-mega-item" onClick={() => setSolutionsOpen(false)}>
                      <strong>{t('pubSolCoaching')}</strong>
                      <span>{t('pubSolCoachingDesc')}</span>
                    </Link>
                  </div>
                </div>
              )}
            </div>
            <Link href="/how-it-works" className="cs-nav-link">{t('pubNavHowItWorks')}</Link>
            <Link href="/pricing" className="cs-nav-link">{t('pubNavPricing')}</Link>
            <Link href="/security" className="cs-nav-link">{t('pubNavTrust')}</Link>
          </nav>

          <div className="cs-header-actions">
            <LanguageSwitch />
            <ThemeToggle />
            <Link href="/login" className="cs-button button-outline button-sm">
              {t('pubNavSignIn')}
            </Link>
            <Link href="/signup" className="cs-button button-ghost button-sm">
              {t('pubNavSignUp')}
            </Link>
            <Link href="/signup" className="cs-button button-primary button-sm">
              {t('pubNavStartPilot')}
            </Link>
            <button
              type="button"
              className="cs-mobile-menu-btn"
              onClick={() => setMobileMenuOpen((o) => !o)}
              aria-label={mobileMenuOpen ? t('pubMenuClose') : t('pubMenuOpen')}
              aria-expanded={mobileMenuOpen}
            >
              {mobileMenuOpen ? <CloseIcon size={18} /> : (
                <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true"><path d="M4 6h16M4 12h16M4 18h16" /></svg>
              )}
            </button>
          </div>
        </div>

        {/* Mobile Drawer */}
        {mobileMenuOpen && (
          <div className="cs-mobile-drawer">
            <nav className="cs-mobile-nav" aria-label="Mobile Navigation">
              <Link href="/features" onClick={() => setMobileMenuOpen(false)}>{t('pubNavFeatures')}</Link>
              <div className="cs-mobile-group">
                <span className="cs-mobile-group-title">{t('pubNavSolutions')}</span>
                <Link href="/solutions/colleges" onClick={() => setMobileMenuOpen(false)}>{t('pubSolCollegesShort')}</Link>
                <Link href="/solutions/schools" onClick={() => setMobileMenuOpen(false)}>{t('pubSolSchoolsShort')}</Link>
                <Link href="/solutions/coaching" onClick={() => setMobileMenuOpen(false)}>{t('pubSolCoachingShort')}</Link>
              </div>
              <Link href="/how-it-works" onClick={() => setMobileMenuOpen(false)}>{t('pubNavHowItWorks')}</Link>
              <Link href="/pricing" onClick={() => setMobileMenuOpen(false)}>{t('pubNavPricing')}</Link>
              <Link href="/security" onClick={() => setMobileMenuOpen(false)}>{t('pubNavTrust')}</Link>
              <Link href="/contact" onClick={() => setMobileMenuOpen(false)}>{t('pubNavContactSales')}</Link>
              <div className="cs-mobile-ctas">
                <Link href="/login" className="cs-button button-outline button-wide" onClick={() => setMobileMenuOpen(false)}>
                  {t('pubNavSignIn')}
                </Link>
                <Link href="/signup" className="cs-button button-primary button-wide" onClick={() => setMobileMenuOpen(false)}>
                  {t('pubNavStartPilot')}
                </Link>
              </div>
            </nav>
          </div>
        )}
      </header>

      {/* Page Content */}
      <div className="cs-public-body">
        {children}
      </div>

      {/* Rich Footer */}
      <footer className="cs-public-footer">
        <div className="cs-footer-grid">
          <div className="cs-footer-brand-col">
            <Link href="/" className="cs-brand-link" aria-label="ClassSight Home">
              <Logo variant="lockup" tone="auto" size={30} decorative />
            </Link>
            <p className="cs-footer-tagline">{t('siteTagline')}</p>
            <p className="cs-footer-disclaimer">
              {t('pubFooterDisclaimer')}
            </p>
            <span className="cs-footer-contact">{t('pubFooterContactLine')}: {site.contactEmail}</span>
          </div>

          <div className="cs-footer-col">
            <h4>{t('pubFooterProduct')}</h4>
            <ul>
              <li><Link href="/features">{t('pubFooterAllFeatures')}</Link></li>
              <li><Link href="/how-it-works">{t('pubNavHowItWorks')}</Link></li>
              <li><Link href="/pricing">{t('pubFooterPlansPricing')}</Link></li>
              <li><Link href="/integrations">{t('pubFooterIntegrations')}</Link></li>
              <li><Link href="/changelog">{t('pubFooterChangelog')}</Link></li>
            </ul>
          </div>

          <div className="cs-footer-col">
            <h4>{t('pubFooterSolutions')}</h4>
            <ul>
              <li><Link href="/solutions/colleges">{t('pubFooterColleges')}</Link></li>
              <li><Link href="/solutions/schools">{t('pubFooterSchools')}</Link></li>
              <li><Link href="/solutions/coaching">{t('pubFooterCoaching')}</Link></li>
              <li><Link href="/portal">{t('pubFooterPortal')}</Link></li>
              <li><Link href="/onboarding">{t('pubFooterOnboarding')}</Link></li>
            </ul>
          </div>

          <div className="cs-footer-col">
            <h4>{t('pubFooterTrust')}</h4>
            <ul>
              <li><Link href="/security">{t('pubFooterSecurity')}</Link></li>
              <li><Link href="/trust">{t('pubFooterTrustCenter')}</Link></li>
              <li><Link href="/privacy">{t('pubFooterPrivacy')}</Link></li>
              <li><Link href="/student-data-notice">{t('pubFooterStudentData')}</Link></li>
              <li><Link href="/dpa">{t('pubFooterDpa')}</Link></li>
              <li><Link href="/accessibility">{t('pubFooterAccessibility')}</Link></li>
            </ul>
          </div>

          <div className="cs-footer-col">
            <h4>{t('pubFooterCompany')}</h4>
            <ul>
              <li><Link href="/about">{t('pubFooterAbout')}</Link></li>
              <li><Link href="/contact">{t('pubFooterContact')}</Link></li>
              <li><Link href="/signup">{t('pubNavStartPilot')}</Link></li>
              <li><Link href="/faq">{t('pubFooterFaq')}</Link></li>
              <li><Link href="/status">{t('pubFooterStatus')}</Link></li>
              <li><Link href="/sitemap">{t('pubFooterSitemap')}</Link></li>
            </ul>
          </div>
        </div>

        <div className="cs-footer-bottom">
          <p>© {new Date().getFullYear()} ClassSight. {t('pubFooterCopyright')}</p>
          <div className="cs-footer-bottom-links">
            <Link href="/terms">{t('pubFooterTerms')}</Link>
            <Link href="/cookies">{t('pubFooterCookies')}</Link>
            <Link href="/acceptable-use">{t('pubFooterAcceptableUse')}</Link>
            <Link href="/refund">{t('pubFooterRefund')}</Link>
          </div>
        </div>
      </footer>
    </div>
  );
}
