'use client';

import React, { useEffect, useState } from 'react';
import Link from 'next/link';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { SignOutIcon } from '@/components/ui/Icons';
import { api } from '@/lib/api';
import { useI18n } from '@/lib/i18n';

export default function LogoutPage() {
  const { t } = useI18n();
  const [cleared, setCleared] = useState(false);

  useEffect(() => {
    api.logout().finally(() => setCleared(true));
  }, []);

  return (
    <AuthShell
      badge={t('loBadge')}
      title={t('loTitle')}
      subtitle={t('loSubtitle')}
      footerLink={{
        text: t('loNeedResume'),
        href: '/login',
        actionText: t('loSignInAgain'),
      }}
    >
      <div style={{ textAlign: 'center', padding: '24px 0' }}>
        <div style={{ color: 'var(--lagoon-600)', marginBottom: '16px', display: 'inline-flex' }}>
          <SignOutIcon size={36} />
        </div>
        <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '24px', lineHeight: '1.6' }}>
          {t('loPurged')}
        </p>

        <div style={{ display: 'grid', gap: '10px' }}>
          <Link href="/login" className="cs-button button-primary button-wide">
            {t('loSignInAgain')}
          </Link>
          <Link href="/" className="cs-button button-outline button-wide">
            {t('loHome')}
          </Link>
        </div>
      </div>
    </AuthShell>
  );
}
