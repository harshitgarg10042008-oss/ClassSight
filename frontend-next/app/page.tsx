'use client';

import React, { useEffect, useState } from 'react';
import Link from 'next/link';
import { PublicShell } from '@/components/shell/PublicShell';
import {
  TierChip,
  Tabs,
  Accordion,
  Avatar,
  ProgressRing,
  TextDecode,
} from '@/components/ui';
import {
  CameraIcon,
  CheckIcon,
  CloseIcon,
  KbdIcon,
  LockIcon,
  SearchIcon,
  AnalyticsIcon,
  RiskIcon,
  ReportsIcon,
  ReviewIcon,
  StudentsIcon,
  WarningIcon,
} from '@/components/ui/Icons';
import { api, type PublicPlanCatalog } from '@/lib/api';
import Scene3D from '@/components/three/Scene3D';

type DemoState = {
  auto: number;
  review: number;
  unknown: number;
  absent: number;
  rohanStatus: 'REVIEW' | 'AUTO';
  unknownStatus: 'UNKNOWN' | 'ABSENT';
  committed: boolean;
};

const INITIAL_DEMO: DemoState = {
  auto: 42,
  review: 3,
  unknown: 1,
  absent: 2,
  rohanStatus: 'REVIEW',
  unknownStatus: 'UNKNOWN',
  committed: false,
};

export default function HomePage() {
  const [audienceTab, setAudienceTab] = useState('teachers');
  const [planCatalog, setPlanCatalog] = useState<PublicPlanCatalog | null>(null);
  const [demo, setDemo] = useState<DemoState>(INITIAL_DEMO);
  const [history, setHistory] = useState<DemoState[]>([]);
  const [scanning, setScanning] = useState(false);
  const [tourStep, setTourStep] = useState<'scan' | 'review' | 'commit'>('scan');

  function updateDemo(updater: (d: DemoState) => DemoState) {
    setDemo((prev) => {
      const next = updater(prev);
      if (next !== prev) setHistory((h) => [...h.slice(-19), prev]);
      return next;
    });
  }

  function undoDemo() {
    setHistory((h) => {
      if (h.length === 0) return h;
      const prev = h[h.length - 1];
      setDemo(prev);
      return h.slice(0, -1);
    });
  }

  function resetDemo() {
    setDemo(INITIAL_DEMO);
    setHistory([]);
    setTourStep('scan');
    setScanning(false);
  }

  function triggerScan() {
    setTourStep('scan');
    setScanning(true);
    window.setTimeout(() => {
      setScanning(false);
      setTourStep('review');
    }, 900);
  }

  function acceptRohan() {
    setTourStep('review');
    updateDemo((d) => (
      d.rohanStatus === 'AUTO'
        ? d
        : { ...d, auto: d.auto + 1, review: Math.max(0, d.review - 1), rohanStatus: 'AUTO', committed: false }
    ));
  }

  function markUnknownAbsent() {
    setTourStep('review');
    updateDemo((d) => (
      d.unknownStatus === 'ABSENT'
        ? d
        : { ...d, unknown: Math.max(0, d.unknown - 1), absent: d.absent + 1, unknownStatus: 'ABSENT', committed: false }
    ));
  }

  function acceptNext() {
    setTourStep('review');
    updateDemo((d) => {
      if (d.review > 0) {
        return { ...d, review: d.review - 1, auto: d.auto + 1, rohanStatus: 'AUTO', committed: false };
      }
      return { ...d, auto: d.auto + 1, committed: false };
    });
  }

  function markNextAbsent() {
    setTourStep('review');
    updateDemo((d) => {
      if (d.unknown > 0) {
        return { ...d, unknown: d.unknown - 1, absent: d.absent + 1, unknownStatus: 'ABSENT', committed: false };
      }
      return { ...d, absent: d.absent + 1, committed: false };
    });
  }

  function commitDemo() {
    setTourStep('commit');
    updateDemo((d) => ({ ...d, review: 0, unknown: 0, rohanStatus: 'AUTO', unknownStatus: 'ABSENT', committed: true }));
  }

  useEffect(() => {
    function onDemoKey(event: KeyboardEvent) {
      const target = event.target as HTMLElement | null;
      if (target && (target.tagName === 'INPUT' || target.tagName === 'TEXTAREA' || target.tagName === 'SELECT')) return;
      const k = event.key.toLowerCase();
      if (k === 's') triggerScan();
      if (k === 'a') acceptNext();
      if (k === 'x') markNextAbsent();
      if (k === 'z') undoDemo();
      if (event.key === 'Enter' && !target?.closest('a, button')) commitDemo();
    }
    window.addEventListener('keydown', onDemoKey);
    return () => window.removeEventListener('keydown', onDemoKey);
  }, []);

  useEffect(() => {
    api.getPublicPlans().then(setPlanCatalog).catch(() => setPlanCatalog(null));
  }, []);

  return (
    <PublicShell>
      <main id="main-content" className="cs-landing-main">
        {/* Spiderweb Cyber Grid Background */}
        <div className="cs-cyber-grid" aria-hidden="true" />

        {/* Ambient Glowing Bubbles / Gradient Orbs */}
        <div className="cs-bubble cs-bubble-1" aria-hidden="true" />
        <div className="cs-bubble cs-bubble-2" aria-hidden="true" />
        <div className="cs-bubble cs-bubble-3" aria-hidden="true" />

        {/* ── HERO SECTION ────────────────────────────────────────── */}
        <section className="cs-hero-section">
          <div className="cs-hero-container">
            <div className="cs-hero-copy">
              <span className="cs-eyebrow-glow">Faculty-First Classroom AI</span>
              <h1 className="cs-hero-title">
                <TextDecode text="Attendance that keeps" /> <span className="cs-gradient-text">faculty in control</span>.
              </h1>
              <p className="cs-hero-subtitle">
                Classroom attendance from one photograph, with an{' '}
                <mark className="cs-text-highlight">accountable human-in-the-loop review step</mark>{' '}
                before records reach the ERP. Never a black-box decision.
              </p>
              <div className="cs-hero-ctas">
                <Link href="/signup" className="button-glow-primary button-lg">
                  Start free pilot →
                </Link>
                <Link href="/how-it-works" className="cs-button button-outline button-lg">
                  See how it works
                </Link>
                <Link href="/app" className="cs-button button-ghost button-lg">
                  Open the app →
                </Link>
              </div>
              <div className="cs-hero-trust-row">
                <span className="cs-trust-pill"><CheckIcon size={14} /> Teacher confirms every match</span>
                <span className="cs-trust-pill"><ReviewIcon size={14} /> Faculty review before commit</span>
                <span className="cs-trust-pill"><ReportsIcon size={14} /> ERP-ready CSV export</span>
              </div>
            </div>

            {/* Background 3D stage + CSS 3D layered Interactive Review Mockup */}
            <div className="cs-hero-visual-stage">
              <div className="cs-hero-scene3d" aria-hidden="true">
                <Scene3D />
              </div>

              <div className="cs-hero-mockup" role="region" aria-label="Interactive Review Screen Demo">
                <div className="cs-mockup-glare" aria-hidden="true" />
                <div className="cs-mockup-browser-chrome">
                  <div className="cs-browser-dots">
                    <span className="dot red" />
                    <span className="dot yellow" />
                    <span className="dot green" />
                  </div>
                  <div className="cs-browser-address-bar">
                    <LockIcon size={12} />
                    <span>classsight.internal/app/review/session-104</span>
                  </div>
                  <span className="cs-browser-badge">
                    <span className="cs-live-pulse-dot" /> EXAMPLE ONLY · TRY IT
                  </span>
                </div>

                {/* Simulated Classroom Vision Camera Feed */}
                <div className="cs-mockup-camera-feed" aria-hidden="true">
                  {scanning && <div className="cs-scan-sweep" />}
                  <div className="cs-camera-grid-overlay" />
                  <div className="cs-classroom-scene">
                    <div className="cs-scene-row">
                      <div className="cs-scene-desk" />
                      <div className="cs-scene-desk" />
                      <div className="cs-scene-desk" />
                      <div className="cs-scene-desk" />
                    </div>
                    <div className="cs-scene-row">
                      <div className="cs-scene-desk" />
                      <div className="cs-scene-desk" />
                      <div className="cs-scene-desk" />
                      <div className="cs-scene-desk" />
                    </div>
                  </div>

                  {/* Target Bounding Boxes */}
                  <div className="cs-face-box box-1">
                    <span className="cs-face-box-tag">Aarav P.</span>
                    <span style={{ fontSize: '12px', opacity: 0.9 }}>AUTO 96.2%</span>
                  </div>

                  <div className="cs-face-box box-2">
                    <span className="cs-face-box-tag">Priya S.</span>
                    <span style={{ fontSize: '12px', opacity: 0.9 }}>AUTO 94.5%</span>
                  </div>

                  <div className="cs-face-box box-3">
                    <span className="cs-face-box-tag">Rohan G.</span>
                    <span style={{ fontSize: '12px', opacity: 0.95 }}>REVIEW 81.0%</span>
                  </div>

                  <div className="cs-camera-hud">
                    <span>CAM-02 FRONT AUDITORIUM · 30 FPS · 1080p</span>
                    <span>48 / 50 SEATS OCCUPIED (96%)</span>
                  </div>
                </div>

                {/* Faculty Review Interactive Demo Controls */}
                <div className="cs-mockup-body">
                  <div className="cs-tour-pills" role="group" aria-label="Guided 3-step tour (Example only)">
                    <button type="button" className={`cs-tour-pill ${tourStep === 'scan' ? 'is-active' : ''}`} onClick={triggerScan}>
                      1. Scan
                    </button>
                    <button type="button" className={`cs-tour-pill ${tourStep === 'review' ? 'is-active' : ''}`} onClick={() => setTourStep('review')}>
                      2. Review
                    </button>
                    <button type="button" className={`cs-tour-pill ${tourStep === 'commit' ? 'is-active' : ''}`} onClick={commitDemo}>
                      3. Commit
                    </button>
                  </div>
                  <div className="cs-mockup-stream-header">
                    <div>
                      <strong>Room 302 · CS-101 Data Structures</strong>
                      <span className="cs-stat-hint" style={{ display: 'block' }}>
                        {demo.committed ? 'Example session committed (preview)' : 'Example only — click a card or press S / A / X / Z / Enter'}
                      </span>
                    </div>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
                      <ProgressRing
                        value={Math.min(100, Math.round(((demo.auto + demo.absent) / Math.max(1, demo.auto + demo.review + demo.unknown + demo.absent)) * 100))}
                        size={44}
                        strokeWidth={5}
                      />
                      <div className="cs-tier-chip-summary">
                        <TierChip status="AUTO" count={demo.auto} size="sm" />
                        <TierChip status="REVIEW" count={demo.review} size="sm" />
                        <TierChip status="UNKNOWN" count={demo.unknown} size="sm" />
                        <TierChip status="ABSENT" count={demo.absent} size="sm" />
                      </div>
                    </div>
                  </div>

                  <div className="cs-mockup-cards-grid">
                    <button
                      type="button"
                      className="cs-mockup-student-card is-auto"
                      onClick={acceptNext}
                    >
                      <Avatar name="Aarav Patel" size="md" />
                      <div className="cs-card-info">
                        <strong>Aarav Patel</strong>
                        <span className="cs-stat-hint">Roll: 2026-CS-01 · Click to confirm next</span>
                      </div>
                      <TierChip status="AUTO" label="96%" size="sm" />
                    </button>

                    <button
                      type="button"
                      className={`cs-mockup-student-card ${demo.rohanStatus === 'AUTO' ? 'is-auto' : 'is-review'}`}
                      onClick={acceptRohan}
                    >
                      <Avatar name="Rohan Gupta" size="md" />
                      <div className="cs-card-info">
                        <strong>Rohan Gupta</strong>
                        <span className="cs-stat-hint">
                          {demo.rohanStatus === 'AUTO' ? 'Confirmed Present (example)' : 'Roll: 2026-CS-03 · Click to accept'}
                        </span>
                      </div>
                      <TierChip status={demo.rohanStatus} label={demo.rohanStatus === 'AUTO' ? 'AUTO' : '81%'} size="sm" />
                    </button>

                    <button
                      type="button"
                      className={`cs-mockup-student-card ${demo.unknownStatus === 'ABSENT' ? 'is-absent' : 'is-unknown'}`}
                      onClick={markUnknownAbsent}
                    >
                      <Avatar name="Unknown Student" size="md" />
                      <div className="cs-card-info">
                        <strong>Unmatched Face</strong>
                        <span className="cs-stat-hint">
                          {demo.unknownStatus === 'ABSENT' ? 'Marked Absent (example)' : 'Row 4, Seat 2 · Click to mark absent'}
                        </span>
                      </div>
                      <TierChip status={demo.unknownStatus} label={demo.unknownStatus === 'ABSENT' ? 'ABSENT' : '54%'} size="sm" />
                    </button>
                  </div>

                  <div className="cs-mockup-footer">
                    <span className="cs-keyboard-hint">
                      <kbd>S</kbd> scan · <kbd>A</kbd> accept · <kbd>X</kbd> absent · <kbd>Z</kbd> undo · <kbd>↵</kbd> commit
                    </span>
                    <div style={{ display: 'flex', gap: 6, alignItems: 'center', flexWrap: 'wrap' }}>
                      <button
                        type="button"
                        className="cs-button button-outline button-sm"
                        onClick={triggerScan}
                      >
                        Scan
                      </button>
                      <button
                        type="button"
                        className="cs-button button-ghost button-sm"
                        onClick={undoDemo}
                        disabled={history.length === 0}
                      >
                        Undo
                      </button>
                      <button
                        type="button"
                        className="cs-button button-ghost button-sm"
                        onClick={resetDemo}
                      >
                        Reset
                      </button>
                      <Link href="/app" className="cs-button button-primary button-sm">
                        Open Review Screen →
                      </Link>
                    </div>
                  </div>
                </div>
              </div>
            </div>
          </div>
        </section>

        {/* ── FOUR STEPS WORKFLOW ─────────────────────────────────── */}
        <section className="cs-landing-section" data-reveal>
          <div className="cs-section-header">
            <span className="cs-eyebrow-glow">A Clear, Auditable Process</span>
            <h2 className="cs-section-title">Four steps, one accountable record.</h2>
            <p className="cs-section-subtitle">
              Attendance shouldn't eat into lecture time or rely on untrustworthy black-box algorithms.
            </p>
          </div>

          <div className="cs-steps-grid">
            <article className="cs-step-card">
              <span className="cs-step-num">01</span>
              <h3>Enrol Roster</h3>
              <p>
                One-time group photo enrolment with guardian consent tracking for minors.
                Biometric templates are stored as face embeddings.
              </p>
              <div className="cs-feature-widget" style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                <StudentsIcon size={16} />
                <span style={{ color: 'var(--muted)' }}>Single group photo setup</span>
              </div>
            </article>

            <article className="cs-step-card">
              <span className="cs-step-num">02</span>
              <h3>Capture Photo</h3>
              <p>
                Point classroom IP camera, laptop camera, or mobile phone to capture a wide-angle
                image of seated students in a single shot.
              </p>
              <div className="cs-feature-widget" style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                <CameraIcon size={16} />
                <span style={{ color: 'var(--muted)' }}>Wide-angle burst capture</span>
              </div>
            </article>

            <article className="cs-step-card">
              <span className="cs-step-num">03</span>
              <h3>Faculty Review</h3>
              <p>
                High-confidence matches are flagged AUTO. Uncertain matches are flagged REVIEW.
                Faculty reviews and confirms each one before anything is committed.
              </p>
              <div className="cs-feature-widget" style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                <KbdIcon size={16} />
                <span style={{ color: 'var(--muted)' }}>Keyboard speed hotkeys</span>
              </div>
            </article>

            <article className="cs-step-card">
              <span className="cs-step-num">04</span>
              <h3>Finalize to ERP</h3>
              <p>
                Session locks with a timestamped audit log. Records immediately sync with institutional
                ERP/LMS systems with zero manual re-entry.
              </p>
              <div className="cs-feature-widget" style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                <LockIcon size={16} />
                <span style={{ color: 'var(--muted)' }}>Immutable audit trail</span>
              </div>
            </article>
          </div>
        </section>

        {/* ── PROBLEM VS SOLUTION ─────────────────────────────────── */}
        <section className="cs-landing-section cs-bg-subtle" data-reveal>
          <div className="cs-section-header">
            <span className="cs-eyebrow-glow">Why We Built ClassSight</span>
            <h2 className="cs-section-title">The attendance dilemma in modern education.</h2>
          </div>

          <div className="cs-comparison-grid">
            <div className="cs-comparison-card is-old">
              <div className="cs-card-badge">The Status Quo</div>
              <h3>Roll Calls & Black-Box Scanners</h3>
              <ul className="cs-comparison-list">
                <li><CloseIcon size={15} className="cs-inline-icon is-bad" /> <span><strong>Minutes lost</strong> every single lecture calling out names or passing sign-in sheets.</span></li>
                <li><CloseIcon size={15} className="cs-inline-icon is-bad" /> <span><strong>Buddy punching and proxy attendance</strong> falsifying institutional records.</span></li>
                <li><CloseIcon size={15} className="cs-inline-icon is-bad" /> <span><strong>Opaque AI scanners</strong> making unchecked errors that alienate students and provoke disputes.</span></li>
                <li><CloseIcon size={15} className="cs-inline-icon is-bad" /> <span><strong>No audit trail</strong> when a student contests their attendance percentage at exam time.</span></li>
              </ul>
            </div>

            <div className="cs-comparison-card is-new">
              <div className="cs-card-badge cs-badge-brand">The ClassSight Way</div>
              <h3>Faculty-in-the-Loop Vision</h3>
              <ul className="cs-comparison-list">
                <li><CheckIcon size={15} className="cs-inline-icon is-ok" /> <span><strong>One photo</strong> captures all present students simultaneously.</span></li>
                <li><CheckIcon size={15} className="cs-inline-icon is-ok" /> <span><strong>Face recognition assists</strong>, but the teacher remains the final authority before ERP lock.</span></li>
                <li><CheckIcon size={15} className="cs-inline-icon is-ok" /> <span><strong>Speed review mode</strong> lets faculty confirm uncertain matches with 3 keyboard taps.</span></li>
                <li><CheckIcon size={15} className="cs-inline-icon is-ok" /> <span><strong>Complete dispute history & privacy receipt (D20)</strong> protecting students and institution.</span></li>
              </ul>
            </div>
          </div>
        </section>

        {/* ── SIGNATURE FEATURES GRID ─────────────────────────────── */}
        <section className="cs-landing-section cs-bg-subtle" data-reveal>
          <div className="cs-section-header">
            <span className="cs-eyebrow-glow">Signature Capabilities</span>
            <h2 className="cs-section-title">Built for the real complexities of classroom life.</h2>
            <p className="cs-section-subtitle">
              From lighting issues and late arrivals to disputed records and strict consent regulations.
            </p>
          </div>

          <div className="cs-features-grid">
            <div className="cs-feature-card">
              <div className="cs-feature-icon"><SearchIcon size={20} /></div>
              <h3>Explain-This-Match (D01)</h3>
              <p>Inspect feature confidence against threshold gauges, face angle, and quality scores to know exactly why a student was flagged for review.</p>
              <div className="cs-feature-widget">
                <span className="cs-sample-tag">Example</span>
                <div style={{ display: 'flex', justifyContent: 'space-between', color: 'var(--muted)', marginTop: '6px' }}>
                  <span>Match Confidence</span>
                  <strong style={{ color: 'var(--primary, #047857)' }} data-countup="85.4%">85.4%</strong>
                </div>
                <div className="cs-meter-track">
                  <div className="cs-meter-fill" style={{ width: '85.4%', background: 'var(--primary, #047857)' }} />
                </div>
                <span style={{ fontSize: '12px', color: 'var(--muted)', display: 'block', marginTop: '4px' }}>
                  Confidence vs. acceptance threshold
                </span>
              </div>
              <span className="cs-plan-badge cs-plan-badge-essential" style={{ width: 'fit-content' }}>Essential</span>
            </div>

            <div className="cs-feature-card">
              <div className="cs-feature-icon"><CameraIcon size={20} /></div>
              <h3>Capture Coach (D02)</h3>
              <p>Pre-capture environmental checklist detects backlighting, low resolution, camera tilt, and cropped faces before you shoot.</p>
              <div className="cs-feature-widget">
                <div style={{ display: 'flex', flexDirection: 'column', gap: '3px', color: 'var(--primary, #047857)' }}>
                  <span>✓ Room Illuminance: 420 Lux (Optimal)</span>
                  <span>✓ Camera Horizon: 0.0° Level</span>
                  <span>✓ Focus Sharpness: 4K Crisp</span>
                </div>
              </div>
              <span className="cs-plan-badge cs-plan-badge-essential" style={{ width: 'fit-content' }}>Essential</span>
            </div>

            <div className="cs-feature-card">
              <div className="cs-feature-icon"><KbdIcon size={20} /></div>
              <h3>Keyboard Speed Review (D04)</h3>
              <p>Rapid review hotkeys: press A to confirm, X for absent, U for unknown, arrow keys to navigate, Z to undo.</p>
              <div className="cs-feature-widget" style={{ display: 'flex', gap: '6px', flexWrap: 'wrap' }}>
                <span className="cs-keycap">A Confirm</span>
                <span className="cs-keycap">X Absent</span>
                <span className="cs-keycap">↵ Commit</span>
              </div>
              <span className="cs-plan-badge cs-plan-badge-essential" style={{ width: 'fit-content' }}>Essential</span>
            </div>

            <div className="cs-feature-card">
              <div className="cs-feature-icon"><AnalyticsIcon size={20} /></div>
              <h3>Seat-Map with Absentee Heat (D05)</h3>
              <p>Visual classroom layout shows empty desks and absentee heat patterns across lecture hall rows.</p>
              <div className="cs-feature-widget">
                <span style={{ color: 'var(--muted)', display: 'block', marginBottom: '6px' }}>Auditorium Desk Map</span>
                <div style={{ display: 'grid', gridTemplateColumns: 'repeat(6, 1fr)', gap: '4px' }}>
                  <span style={{ height: '8px', borderRadius: '2px', background: 'var(--primary, #047857)' }} />
                  <span style={{ height: '8px', borderRadius: '2px', background: 'var(--primary, #047857)' }} />
                  <span style={{ height: '8px', borderRadius: '2px', background: 'var(--tier-absent)' }} />
                  <span style={{ height: '8px', borderRadius: '2px', background: 'var(--primary, #047857)' }} />
                  <span style={{ height: '8px', borderRadius: '2px', background: 'var(--primary, #047857)' }} />
                  <span style={{ height: '8px', borderRadius: '2px', background: 'var(--primary, #047857)' }} />
                </div>
              </div>
              <span className="cs-plan-badge cs-plan-badge-pro" style={{ width: 'fit-content' }}>Pro</span>
            </div>

            <div className="cs-feature-card">
              <div className="cs-feature-icon"><ReportsIcon size={20} /></div>
              <h3>Eligibility Calculator (D09)</h3>
              <p>Answers the student question:</p>
              <blockquote className="cs-quote" style={{ margin: '0 0 8px', color: 'var(--muted)', fontSize: '14px' }}>
                “How many classes can I still miss before falling below the attendance cutoff?”
              </blockquote>
              <div className="cs-feature-widget">
                <span className="cs-sample-tag">Example</span>
                <div style={{ display: 'flex', justifyContent: 'space-between', marginTop: '6px' }}>
                  <span style={{ color: 'var(--muted)' }}>Current Status:</span>
                  <strong style={{ color: 'var(--primary, #047857)' }}>Buffer classes remaining</strong>
                </div>
                <span style={{ fontSize: '12px', color: 'var(--muted)', display: 'block', marginTop: '4px' }}>
                  Live percentage vs. your institution's cutoff
                </span>
              </div>
              <span className="cs-plan-badge cs-plan-badge-advanced" style={{ width: 'fit-content' }}>Advanced</span>
            </div>

            <div className="cs-feature-card">
              <div className="cs-feature-icon"><WarningIcon size={20} /></div>
              <h3>Risk Radar (D10)</h3>
              <p>Early-warning alerts highlight students whose attendance is trending downward before they become debarred defaulters.</p>
              <div className="cs-feature-widget">
                <span style={{ color: 'var(--tier-review)', display: 'flex', alignItems: 'center', gap: 6 }}>
                  <WarningIcon size={14} /> Students approaching cutoff
                </span>
                <span style={{ fontSize: '12px', color: 'var(--muted)', display: 'block', marginTop: '2px' }}>
                  Configurable guardian notifications
                </span>
              </div>
              <span className="cs-plan-badge cs-plan-badge-pro" style={{ width: 'fit-content' }}>Pro</span>
            </div>

            <div className="cs-feature-card">
              <div className="cs-feature-icon"><LockIcon size={20} /></div>
              <h3>Consent Ledger (D19)</h3>
              <p>Comprehensive tracker for student and guardian consent status, withdrawal requests, and minor flags.</p>
              <div className="cs-feature-widget">
                <span style={{ color: 'var(--primary, #047857)', display: 'flex', alignItems: 'center', gap: 6 }}>
                  <LockIcon size={14} /> Guardian consent status tracked
                </span>
                <span style={{ fontSize: '12px', color: 'var(--muted)', display: 'block', marginTop: '2px' }}>
                  Withdrawal and minor flags recorded
                </span>
              </div>
              <span className="cs-plan-badge cs-plan-badge-essential" style={{ width: 'fit-content' }}>Essential</span>
            </div>

            <div className="cs-feature-card">
              <div className="cs-feature-icon"><RiskIcon size={20} /></div>
              <h3>Privacy Receipt & Erasure (D20)</h3>
              <p>Transparent summary showing each student what biometric data is held, since when, and one-click erasure workflows.</p>
              <div className="cs-feature-widget">
                <span style={{ color: 'var(--muted)', display: 'block' }}>Template Vector:</span>
                <span className="cs-mono" style={{ fontSize: '12px', color: 'var(--accent)' }}>
                  [0.128, -0.452, 0.901...]
                </span>
                <span style={{ fontSize: '12px', color: 'var(--tier-absent)', display: 'block', marginTop: '2px' }}>
                  1-Click Right to Erasure Supported
                </span>
              </div>
              <span className="cs-plan-badge cs-plan-badge-essential" style={{ width: 'fit-content' }}>Essential</span>
            </div>
          </div>
        </section>

        {/* ── AUDIENCE VALUE TABS ─────────────────────────────────── */}
        <section className="cs-landing-section" data-reveal>
          <div className="cs-section-header">
            <span className="cs-eyebrow-glow">Tailored For Every Role</span>
            <h2 className="cs-section-title">One source of truth across campus.</h2>
          </div>

          <div style={{ display: 'flex', justifyContent: 'center', marginBottom: '36px' }}>
            <Tabs
              activeId={audienceTab}
              onChange={setAudienceTab}
              variant="pills"
              tabs={[
                { id: 'teachers', label: 'For Teachers' },
                { id: 'institutions', label: 'For Institutions' },
                { id: 'students', label: 'For Students & Parents' },
                { id: 'admins', label: 'For IT & Admins' },
              ]}
            />
          </div>

          <div className="cs-audience-panel">
            {audienceTab === 'teachers' && (
              <div className="cs-audience-content">
                <div>
                  <h3>Never lose lecture time to roll calls again.</h3>
                  <p>
                    Take back the start of every lecture. Simply snap a photo from your desk or classroom camera.
                    ClassSight matches the roster and presents only uncertain faces for your quick confirmation.
                  </p>
                  <ul>
                    <li>✓ No paper sheets or manual roll calls</li>
                    <li>✓ Early defaulter alerts from the risk radar</li>
                    <li>✓ Keyboard speed review mode</li>
                  </ul>
                  <Link href="/app" className="cs-button button-primary cs-audience-cta">Explore Faculty Workspace →</Link>
                </div>
                <div className="cs-audience-visual">
                  <div className="cs-sample-card">
                    <span className="cs-sample-tag">Example only</span>
                    <strong className="cs-sample-title">Review queue</strong>
                    <ul className="cs-sample-rows">
                      <li><span>Student A</span><span className="cs-sheet-p">P</span></li>
                      <li><span>Student B</span><span className="cs-sheet-a">A</span></li>
                      <li><span>Student C</span><span className="cs-sheet-l">L</span></li>
                      <li><span>Student D</span><span className="cs-sheet-q">?</span></li>
                    </ul>
                    <span className="cs-sample-hint">Teacher confirms each uncertain match</span>
                  </div>
                </div>
              </div>
            )}

            {audienceTab === 'institutions' && (
              <div className="cs-audience-content">
                <div>
                  <h3>Accreditation-grade records without student friction.</h3>
                  <p>
                    Provide accreditation committees with tamper-evident, timestamped records
                    showing clear faculty sign-off on every session.
                  </p>
                  <ul>
                    <li>✓ Fewer proxy-attendance disputes</li>
                    <li>✓ CSV export and REST API for ERP/LMS sync</li>
                    <li>✓ Departmental HOD oversight workflows</li>
                  </ul>
                  <Link href="/signup" className="cs-button button-primary cs-audience-cta">Start free pilot →</Link>
                </div>
                <div className="cs-audience-visual">
                  <div className="cs-sample-card">
                    <span className="cs-sample-tag">Example only</span>
                    <strong className="cs-sample-title">Session record</strong>
                    <ul className="cs-sample-rows">
                      <li><span>Course</span><span>CS-101</span></li>
                      <li><span>Status</span><span className="cs-sheet-p">Finalized</span></li>
                      <li><span>Sign-off</span><span>Faculty confirmed</span></li>
                      <li><span>Audit log</span><span>Timestamped</span></li>
                    </ul>
                  </div>
                </div>
              </div>
            )}

            {audienceTab === 'students' && (
              <div className="cs-audience-content">
                <div>
                  <h3>Transparent percentages and zero surprise defaulter lists.</h3>
                  <p>
                    Students and parents access the portal to view subject percentages,
                    calculate attendance buffer classes, and contest wrongful absences with evidence.
                  </p>
                  <ul>
                    <li>✓ Eligibility calculator: know how many classes you can still miss</li>
                    <li>✓ Documented dispute resolution with faculty notes</li>
                    <li>✓ Privacy receipt: transparent biometric template management</li>
                  </ul>
                  <Link href="/portal" className="cs-button button-primary cs-audience-cta">View Student Portal →</Link>
                </div>
                <div className="cs-audience-visual">
                  <div className="cs-sample-card">
                    <span className="cs-sample-tag">Example only</span>
                    <strong className="cs-sample-title">My attendance</strong>
                    <ul className="cs-sample-rows">
                      <li><span>CS-101</span><span className="cs-sheet-p">On track</span></li>
                      <li><span>MA-201</span><span className="cs-sheet-a">Watch</span></li>
                      <li><span>PH-110</span><span className="cs-sheet-p">On track</span></li>
                    </ul>
                    <span className="cs-sample-hint">Buffer classes shown per subject</span>
                  </div>
                </div>
              </div>
            )}

            {audienceTab === 'admins' && (
              <div className="cs-audience-content">
                <div>
                  <h3>Zero-hardware lock-in with enterprise security controls.</h3>
                  <p>
                    Works with your existing RTSP/ONVIF cameras, USB webcams, or faculty smartphones.
                    Deployable on private cloud or on-premise infrastructure.
                  </p>
                  <ul>
                    <li>✓ Multi-campus role-based access control (RBAC)</li>
                    <li>✓ Automated camera health ping and lighting scoring</li>
                    <li>✓ Granular retention policies and audit logs</li>
                  </ul>
                  <Link href="/app" className="cs-button button-primary cs-audience-cta">Open admin workspace →</Link>
                </div>
                <div className="cs-audience-visual">
                  <div className="cs-sample-card">
                    <span className="cs-sample-tag">Example only</span>
                    <strong className="cs-sample-title">Camera health</strong>
                    <ul className="cs-sample-rows">
                      <li><span>CAM-01 · Room 101</span><span className="cs-sheet-p">Online</span></li>
                      <li><span>CAM-02 · Auditorium</span><span className="cs-sheet-p">Online</span></li>
                      <li><span>CAM-03 · Lab 4</span><span className="cs-sheet-a">Checking</span></li>
                    </ul>
                  </div>
                </div>
              </div>
            )}
          </div>
        </section>

        {/* ── PRIVACY AND TRUST SECTION ───────────────────────────── */}
        <section className="cs-landing-section cs-bg-subtle" data-reveal>
          <div className="cs-section-header">
            <span className="cs-eyebrow-glow">Privacy & Engineering Integrity</span>
            <h2 className="cs-section-title">Built with honest boundaries, not marketing claims.</h2>
            <p className="cs-section-subtitle">
              We state clearly what our system does and what is still under development.
            </p>
          </div>

          <div className="cs-trust-grid">
            <div className="cs-trust-card">
              <h4>Consent-Driven Architecture</h4>
              <p>Designed to support consent workflows; legal text needs lawyer review. Guardians must provide explicit consent for minor students.</p>
            </div>
            <div className="cs-trust-card">
              <h4>Security Transparency</h4>
              <p>Face embeddings are encrypted at rest (AES-256-GCM, key held outside the database). Captured photos are stored in object storage without application-level encryption. We store Manhattan distance feature vectors, not raw high-resolution facial scans.</p>
            </div>
            <div className="cs-trust-card">
              <h4>Realistic Accuracy Expectations</h4>
              <p>Simulated on LFW, NOT classroom accuracy. Real classroom accuracy depends on illumination, camera resolution, and occlusion.</p>
            </div>
            <div className="cs-trust-card">
              <h4>Strict Faculty Accountability</h4>
              <p>Single-capture attendance cannot be committed without the faculty review call; multi-shot finalise can finalise a clean accumulator by explicit faculty action.</p>
            </div>
          </div>
        </section>

        {/* ── PLANS PREVIEW ───────────────────────────────────────── */}
        <section className="cs-landing-section" data-reveal>
          <div className="cs-section-header">
            <span className="cs-eyebrow-glow">Transparent Packaging</span>
            <h2 className="cs-section-title">Plans that scale with your institution.</h2>
            <p className="cs-section-subtitle">Transparent per-student pricing that scales with your institution. See the full calculator on the pricing page.</p>
          </div>

          <div className="cs-pricing-cards-grid">
            {Object.entries(planCatalog?.plans || {}).map(([planKey, p]) => (
              <div key={planKey} className={`cs-plan-card ${planKey === 'pro' ? 'is-featured' : ''}`}>
                {planKey === 'pro' && <span className="cs-featured-badge">Most Popular</span>}
                <h3 className="cs-plan-name">{p.name}</h3>
                <p className="cs-plan-desc">{p.description}</p>
                <div className="cs-plan-price">
                  <span className="price-val">{p.prices.monthly === null ? 'Contact us' : `${planCatalog?.currency} ${p.prices.monthly}/month`}</span>
                </div>
                <ul className="cs-plan-features">
                  {p.features.slice(0, 5).map((feature) => <li key={feature}>✓ {planCatalog?.featureCatalog[feature] || feature}</li>)}
                </ul>
                <Link
                  href="/pricing"
                  className={`cs-button ${planKey === 'pro' ? 'button-primary' : 'button-outline'} button-wide`}
                >
                  See plans & pricing
                </Link>
              </div>
            ))}
          </div>
          {!planCatalog && <p role="status" style={{ textAlign: 'center' }}>Plans are temporarily unavailable.</p>}
        </section>

        {/* ── FAQ ACCORDION ───────────────────────────────────────── */}
        <section className="cs-landing-section cs-bg-subtle" data-reveal>
          <div className="cs-section-header">
            <span className="cs-eyebrow-glow">Frequently Asked Questions</span>
            <h2 className="cs-section-title">Everything you need to know.</h2>
          </div>

          <div style={{ maxWidth: '800px', margin: '0 auto' }}>
            <Accordion
              items={[
                {
                  id: 'faq-1',
                  title: 'How does the faculty review step prevent false attendance?',
                  content: 'Single-capture attendance cannot be committed without the faculty review call; multi-shot finalise can finalise a clean accumulator by explicit faculty action. The teacher sees thumbnails of ambiguous detections and makes the final determination.',
                },
                {
                  id: 'faq-2',
                  title: 'Do we need to buy expensive proprietary cameras?',
                  content: 'No. ClassSight works with standard IP cameras (RTSP/ONVIF), USB webcams, or even faculty smartphones via our upcoming phone-as-camera pairing workflow (D07).',
                },
                {
                  id: 'faq-3',
                  title: 'How are minor student records and guardian consents handled?',
                  content: 'Designed to support consent workflows; legal text needs lawyer review. For minor students, guardian consent is recorded with timestamped verification before facial templates are activated.',
                },
                {
                  id: 'faq-4',
                  title: 'Are biometric templates encrypted at rest?',
                  content: 'Face embeddings are encrypted at rest (AES-256-GCM, key held outside the database). Captured photos are stored in object storage without application-level encryption. They are stored as normalized numerical embedding vectors in isolated PostgreSQL tables rather than identifiable photographs.',
                },
                {
                  id: 'faq-5',
                  title: 'Can ClassSight integrate with our existing ERP or LMS?',
                  content: 'Yes. Attendance records can be exported as standardized CSV files or synchronized via REST APIs to institutional ERP and LMS systems.',
                },
              ]}
            />
          </div>
        </section>

        {/* ── FINAL CTA ───────────────────────────────────────────── */}
        <section className="cs-landing-cta-section" data-reveal>
          <div className="cs-cta-box">
            <h2>Ready to modernize classroom attendance with human oversight?</h2>
            <p>
              Experience more lecture time, fewer attendance disputes, and audit-ready records.
            </p>
            <div className="cs-cta-actions">
              <Link href="/signup" className="button-glow-primary button-lg">
                Start free pilot →
              </Link>
              <Link href="/app" className="cs-button button-outline button-lg" style={{ color: 'var(--text)', borderColor: 'var(--line)' }}>
                Open the app
              </Link>
            </div>
          </div>
        </section>
      </main>
    </PublicShell>
  );
}
