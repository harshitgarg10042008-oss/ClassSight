'use client';

import dynamic from 'next/dynamic';
import { useEffect, useState } from 'react';

/**
 * FIX4 Phase 5 — gate + loader for the decorative 3D scene.
 *
 * - The three.js chunk is loaded via next/dynamic AFTER the page is
 *   interactive (requestIdleCallback), so it never blocks login/sign-up.
 * - Falls back to a static SVG "still" (no empty space, no error) when:
 *   NEXT_PUBLIC_ENABLE_3D=false, reduced-motion, save-data/battery saver,
 *   low memory or few CPU cores, no WebGL, or the scene throws.
 * - Only used on public pages (home, login, sign-up) — never in the
 *   teacher workspace or owner console.
 */

const ENABLE_3D = process.env.NEXT_PUBLIC_ENABLE_3D !== 'false';

function webglAvailable(): boolean {
  try {
    const c = document.createElement('canvas');
    return !!(c.getContext('webgl2') || c.getContext('webgl'));
  } catch {
    return false;
  }
}

function eligible(): boolean {
  if (!ENABLE_3D || typeof window === 'undefined') return false;
  if (window.matchMedia?.('(prefers-reduced-motion: reduce)').matches) return false;
  const nav = navigator as Navigator & {
    connection?: { saveData?: boolean };
    deviceMemory?: number;
  };
  if (nav.connection?.saveData) return false;
  if (typeof nav.deviceMemory === 'number' && nav.deviceMemory < 4) return false;
  if (typeof nav.hardwareConcurrency === 'number' && nav.hardwareConcurrency <= 2) return false;
  return webglAvailable();
}

const AttendanceScene = dynamic(() => import('./AttendanceScene'), {
  ssr: false,
  loading: () => <SceneFallback />,
});

/** Static still: glass sheet with P/A/L marks — the no-WebGL fallback. */
export function SceneFallback() {
  return (
    <svg
      className="cs-scene3d-fallback"
      viewBox="0 0 320 400"
      role="img"
      aria-label="Sample attendance sheet"
      preserveAspectRatio="xMidYMid meet"
    >
      <defs>
        <linearGradient id="cs3d-sheet" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0%" stopColor="var(--surface, #1B1E23)" />
          <stop offset="100%" stopColor="var(--surface-2, #23262C)" />
        </linearGradient>
      </defs>
      <rect x="60" y="30" width="200" height="340" rx="18" fill="url(#cs3d-sheet)" stroke="var(--primary, #34D399)" strokeOpacity="0.8" strokeWidth="2" />
      <text x="84" y="76" fill="var(--primary, #34D399)" fontSize="17" fontWeight="600" fontFamily="system-ui, sans-serif">Attendance</text>
      <text x="84" y="102" fill="var(--text, #F2F5F8)" fillOpacity="0.7" fontSize="11" fontFamily="system-ui, sans-serif">Class A · Period 1</text>
      {['P', 'A', 'L'].map((ch, i) => (
        <text key={ch} x={236 + i * 24} y="118" fill="var(--primary, #34D399)" fontSize="13" fontWeight="600" fontFamily="system-ui, sans-serif">{ch}</text>
      ))}
      {['Student A', 'Student B', 'Student C', 'Student D', 'Student E'].map((name, row) => {
        const y = 148 + row * 40;
        const mark = row === 2 ? 'A' : row === 4 ? 'L' : 'P';
        const col = mark === 'P' ? 0 : mark === 'A' ? 1 : 2;
        return (
          <g key={name}>
            <text x="84" y={y} fill="var(--text, #F2F5F8)" fillOpacity="0.85" fontSize="12" fontFamily="system-ui, sans-serif">{name}</text>
            <rect x={232 + col * 24} y={y - 12} width="18" height="18" rx="5" fill="var(--primary, #34D399)" fillOpacity={mark === 'P' ? 0.9 : 0.25} stroke="var(--primary, #34D399)" strokeOpacity="0.7" />
            <text x={235 + col * 24} y={y + 2} fill={mark === 'P' ? 'var(--bg, #121417)' : 'var(--primary, #34D399)'} fontSize="11" fontWeight="700" fontFamily="system-ui, sans-serif">{mark}</text>
          </g>
        );
      })}
      {Array.from({ length: 14 }).map((_, i) => (
        <circle key={i} cx={30 + ((i * 53) % 260)} cy={20 + ((i * 97) % 360)} r={1.6 + (i % 3)} fill="var(--primary, #34D399)" fillOpacity={0.25 + (i % 4) * 0.12} />
      ))}
      <rect x="60" y="196" width="200" height="3" fill="var(--primary, #34D399)" fillOpacity="0.7" />
    </svg>
  );
}

export default function Scene3D({ className }: { className?: string }) {
  const [mode, setMode] = useState<'pending' | '3d' | 'fallback'>('pending');

  useEffect(() => {
    if (!eligible()) {
      setMode('fallback');
      return;
    }
    let cancelled = false;
    let timer = 0;
    // Load the heavy three.js chunk after the page is quiet: wait for load plus a
    // short settle delay so first-paint interactions and animations keep >= 24 fps.
    const schedule = () => {
      timer = window.setTimeout(() => {
        if (!cancelled) setMode('3d');
      }, 1500);
    };
    if (document.readyState === 'complete') schedule();
    else window.addEventListener('load', schedule, { once: true });
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
      window.removeEventListener('load', schedule);
    };
  }, []);

  if (mode !== '3d') {
    return (
      <div className={className}>
        <SceneFallback />
      </div>
    );
  }
  return (
    <div className={className}>
      <AttendanceScene onError={() => setMode('fallback')} />
    </div>
  );
}
