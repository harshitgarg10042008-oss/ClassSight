'use client';

import React from 'react';
import { OwnerProfitPanel } from '@/components/owner/OwnerProfitPanel';

/** Profit view reuses the existing owner-only profit panel. */
export default function OwnerProfitPage() {
  return (
    <div className="oc-page">
      <header className="oc-page-head">
        <div>
          <span className="oc-eyebrow">Platform Console</span>
          <h1>Profit</h1>
          <p className="oc-sub">Real paid payments only. Running costs and gateway fees are owner-entered.</p>
        </div>
      </header>
      <OwnerProfitPanel />
    </div>
  );
}
