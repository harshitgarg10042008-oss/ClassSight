'use client';

import React, { useEffect, useState } from 'react';
import Link from 'next/link';
import { useRouter } from 'next/navigation';
import { api } from '@/lib/api';
import { OwnerShell } from '@/components/owner/OwnerShell';
import { Logo } from '@/components/brand/Logo';

type Gate = 'loading' | 'owner' | 'denied' | 'anon';

/**
 * Owner console gate: only PLATFORM_OWNER reaches /owner/*. Everyone else gets
 * a friendly "not allowed" panel — never a bare 403 and never the teacher
 * workspace.
 */
export default function OwnerLayout({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const [gate, setGate] = useState<Gate>('loading');

  useEffect(() => {
    let active = true;
    api.getMe()
      .then((me) => {
        if (!active) return;
        if (me && me.role === 'PLATFORM_OWNER') setGate('owner');
        else setGate('denied');
      })
      .catch(() => { if (active) setGate('anon'); });
    return () => { active = false; };
  }, []);

  if (gate === 'loading') {
    return (
      <main className="system-page" aria-busy="true">
        <p role="status">Checking owner session…</p>
      </main>
    );
  }

  if (gate === 'anon') {
    router.replace('/login?next=/owner');
    return null;
  }

  if (gate === 'denied') {
    return (
      <main className="system-page">
        <div style={{ marginBottom: 16 }}>
          <Logo variant="mark" tone="auto" size={48} />
        </div>
        <span className="eyebrow">Not allowed</span>
        <h1>This area is for the ClassSight platform owner.</h1>
        <p className="page-subtitle">
          Your account does not have platform-owner access. If you believe this is a
          mistake, contact the platform team.
        </p>
        <div style={{ display: 'flex', gap: 12, justifyContent: 'center', flexWrap: 'wrap' }}>
          <Link className="button button-primary" href="/app">Go to workspace</Link>
          <Link className="button button-secondary" href="/">Home</Link>
        </div>
      </main>
    );
  }

  return <OwnerShell>{children}</OwnerShell>;
}
