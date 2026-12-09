'use client';

import React, { useEffect, useState } from 'react';
import Link from 'next/link';
import { AuthShell } from '@/components/shell/AuthShell';
import { Button } from '@/components/ui/Button';
import { api } from '@/lib/api';

export default function LogoutPage() {
  const [cleared, setCleared] = useState(false);

  useEffect(() => {
    api.logout().finally(() => setCleared(true));
  }, []);

  return (
    <AuthShell
      badge="Session Ended"
      title="You have signed out"
      subtitle="Your active classroom attendance session has been safely closed."
      footerLink={{
        text: 'Need to resume attendance?',
        href: '/login',
        actionText: 'Sign In Again',
      }}
    >
      <div style={{ textAlign: 'center', padding: '24px 0' }}>
        <div style={{ fontSize: '40px', marginBottom: '16px' }}>👋</div>
        <p style={{ fontSize: '14px', color: 'var(--text-muted)', marginBottom: '24px', lineHeight: '1.6' }}>
          Biometric credentials and faculty authentication tokens have been purged from this browser session.
        </p>

        <div style={{ display: 'grid', gap: '10px' }}>
          <Link href="/login" className="cs-button button-primary button-wide">
            Sign In Again
          </Link>
          <Link href="/" className="cs-button button-outline button-wide">
            Return to Homepage
          </Link>
        </div>
      </div>
    </AuthShell>
  );
}
