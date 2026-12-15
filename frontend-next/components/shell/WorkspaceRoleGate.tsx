'use client';

import React, { useEffect } from 'react';
import { useRouter } from 'next/navigation';
import { api } from '@/lib/api';

/**
 * Workspace gate: the platform owner never belongs in the teacher workspace.
 * Any PLATFORM_OWNER session that lands under /app/* is sent to /owner.
 * Other roles pass through untouched — their API calls stay tenant-scoped.
 */
export function WorkspaceRoleGate({ children }: { children: React.ReactNode }) {
  const router = useRouter();

  useEffect(() => {
    let active = true;
    api.getMe()
      .then((me) => {
        if (active && me && me.role === 'PLATFORM_OWNER') {
          router.replace('/owner');
        }
      })
      .catch(() => { /* anonymous users are handled by each page's own auth flow */ });
    return () => { active = false; };
  }, [router]);

  return <>{children}</>;
}
