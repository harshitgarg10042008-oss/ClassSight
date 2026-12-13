'use client';

import { useEffect, useState } from 'react';
import { useRouter } from 'next/navigation';
import { api } from '@/lib/api';
import { PageLayout } from '@/components/PageLayout';
import { OwnerBillingPanel } from '@/components/owner/OwnerBillingPanel';
import { OwnerProfitPanel } from '@/components/owner/OwnerProfitPanel';

/** Platform-owner console. Real data only; gated to PLATFORM_OWNER. */
export default function OwnerConsolePage() {
  const router = useRouter();
  const [allowed, setAllowed] = useState(false);
  const [checked, setChecked] = useState(false);

  useEffect(() => {
    let active = true;
    api.getMe()
      .then((me) => {
        if (!active) return;
        if (me && me.role === 'PLATFORM_OWNER') setAllowed(true);
        else router.replace('/login?next=/owner');
      })
      .catch(() => { if (active) router.replace('/login?next=/owner'); })
      .finally(() => { if (active) setChecked(true); });
    return () => { active = false; };
  }, [router]);

  if (!checked || !allowed) {
    return <main className="auth-shell"><p className="page-subtitle">Checking owner session…</p></main>;
  }

  return (
    <PageLayout title="Owner console" crumbs={[{ label: 'Owner console' }]}>
      <OwnerProfitPanel />
      <OwnerBillingPanel />
    </PageLayout>
  );
}
