'use client';

import React, { useCallback, useEffect, useId, useRef, useState } from 'react';

export function prefersReducedMotion(): boolean {
  if (typeof window === 'undefined') return false;
  return Boolean(window.matchMedia?.('(prefers-reduced-motion: reduce)').matches);
}

// ─── Effect 2: Hold to confirm ───────────────────────────────────────────────
export interface HoldToConfirmButtonProps
  extends Omit<React.ButtonHTMLAttributes<HTMLButtonElement>, 'onClick'> {
  onConfirm: () => void | Promise<void>;
  holdMs?: number;
  holdHint?: string;
  variant?: 'danger' | 'primary' | 'secondary';
}

export function HoldToConfirmButton({
  onConfirm,
  holdMs = 750,
  holdHint = 'Hold to confirm',
  variant = 'danger',
  children,
  className = '',
  disabled,
  type = 'button',
  ...props
}: HoldToConfirmButtonProps) {
  const [holding, setHolding] = useState(false);
  const [progress, setProgress] = useState(0);
  const [tapWarning, setTapWarning] = useState(false);
  const timerRef = useRef<number | null>(null);
  const rafRef = useRef<number | null>(null);
  const startRef = useRef<number>(0);
  const firedRef = useRef(false);

  const cancelHold = useCallback(() => {
    if (timerRef.current) {
      window.clearTimeout(timerRef.current);
      timerRef.current = null;
    }
    if (rafRef.current) {
      cancelAnimationFrame(rafRef.current);
      rafRef.current = null;
    }
    if (!firedRef.current && holding) {
      setTapWarning(true);
      window.setTimeout(() => setTapWarning(false), 1600);
    }
    setHolding(false);
    setProgress(0);
  }, [holding]);

  const startHold = useCallback(() => {
    if (disabled || holding) return;
    firedRef.current = false;
    setTapWarning(false);
    setHolding(true);
    startRef.current = performance.now();

    const duration = prefersReducedMotion() ? Math.min(holdMs, 350) : holdMs;
    const step = (now: number) => {
      const elapsed = now - startRef.current;
      const pct = Math.min(100, (elapsed / duration) * 100);
      setProgress(pct);
      if (pct < 100) {
        rafRef.current = requestAnimationFrame(step);
      }
    };
    rafRef.current = requestAnimationFrame(step);

    timerRef.current = window.setTimeout(() => {
      firedRef.current = true;
      setHolding(false);
      setProgress(0);
      if (rafRef.current) cancelAnimationFrame(rafRef.current);
      void onConfirm();
    }, duration);
  }, [disabled, holding, holdMs, onConfirm]);

  useEffect(() => () => {
    if (timerRef.current) window.clearTimeout(timerRef.current);
    if (rafRef.current) cancelAnimationFrame(rafRef.current);
  }, []);

  const baseClass =
    variant === 'danger'
      ? 'cs-hold-btn is-danger'
      : variant === 'primary'
      ? 'cs-hold-btn is-primary'
      : 'cs-hold-btn';

  return (
    <button
      {...props}
      type={type}
      disabled={disabled}
      className={`${baseClass} ${holding ? 'is-holding' : ''} ${className}`}
      title={holdHint}
      aria-label={typeof children === 'string' ? children : props['aria-label']}
      onPointerDown={(e) => {
        if (e.button !== 0 && e.pointerType === 'mouse') return;
        startHold();
      }}
      onPointerUp={cancelHold}
      onPointerLeave={cancelHold}
      onPointerCancel={cancelHold}
      onKeyDown={(e) => {
        if ((e.key === ' ' || e.key === 'Enter') && !e.repeat) {
          e.preventDefault();
          startHold();
        }
      }}
      onKeyUp={(e) => {
        if (e.key === ' ' || e.key === 'Enter') {
          e.preventDefault();
          cancelHold();
        }
      }}
      onClick={(e) => {
        // Prevent accidental instant submit; only allow if triggered by hold timer
        if (!firedRef.current) {
          e.preventDefault();
          setTapWarning(true);
          window.setTimeout(() => setTapWarning(false), 1600);
        }
        firedRef.current = false;
      }}
    >
      <span
        className="cs-hold-progress"
        style={{ transform: `scaleX(${(progress / 100).toFixed(3)})` }}
        aria-hidden="true"
      />
      <span className="cs-hold-label">
        {tapWarning ? holdHint : children}
      </span>
    </button>
  );
}

// ─── Effect 6: Button to progress ────────────────────────────────────────────
export interface ProgressButtonProps extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  busy?: boolean;
  progress?: number | null; // 0..100 when real progress is known, null/undefined = indeterminate
  busyLabel?: string;
}

export function ProgressButton({
  busy = false,
  progress = null,
  busyLabel,
  children,
  className = '',
  disabled,
  type = 'button',
  ...props
}: ProgressButtonProps) {
  const hasDeterminate = typeof progress === 'number' && Number.isFinite(progress);
  const clamped = hasDeterminate ? Math.min(100, Math.max(0, Math.round(progress))) : 0;

  return (
    <button
      {...props}
      type={type}
      disabled={disabled || busy}
      aria-busy={busy || undefined}
      className={`cs-progress-btn ${busy ? 'is-busy' : ''} ${busy && !hasDeterminate ? 'is-indeterminate' : ''} ${className}`}
    >
      {busy && (
        <span
          className="cs-progress-btn-fill"
          style={hasDeterminate ? { width: `${clamped}%` } : undefined}
          aria-hidden="true"
        />
      )}
      <span className="cs-progress-btn-content">
        {busy ? (
          <>
            <span className="cs-progress-dot" aria-hidden="true" />
            <span>
              {busyLabel || children}
              {hasDeterminate ? ` (${clamped}%)` : ''}
            </span>
          </>
        ) : (
          children
        )}
      </span>
    </button>
  );
}

// ─── Effect 12: Number odometer (dashboard totals, once on load, real values) ──
export function NumberOdometer({
  value,
  formatter,
  className = '',
}: {
  value: number;
  formatter?: (n: number) => string;
  className?: string;
}) {
  const [display, setDisplay] = useState<number>(value);
  const hasAnimatedRef = useRef(false);

  useEffect(() => {
    if (!Number.isFinite(value)) return;
    if (hasAnimatedRef.current || prefersReducedMotion()) {
      setDisplay(value);
      return;
    }
    hasAnimatedRef.current = true;
    const startVal = 0;
    const start = performance.now();
    const dur = 550;
    let raf = 0;
    const tick = (now: number) => {
      const p = Math.min(1, (now - start) / dur);
      const eased = 1 - Math.pow(1 - p, 3);
      setDisplay(Math.round(startVal + (value - startVal) * eased));
      if (p < 1) raf = requestAnimationFrame(tick);
      else setDisplay(value);
    };
    raf = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(raf);
  }, [value]);

  const text = formatter ? formatter(display) : String(display);
  const realText = formatter ? formatter(value) : String(value);

  return (
    <span className={`cs-odometer tabular-nums ${className}`} data-odometer-value={realText}>
      <span className="sr-only">{realText}</span>
      <span aria-hidden="true">{text}</span>
    </span>
  );
}

// ─── Effect 13: Text decode (public home heading only, once) ──────────────────
const DECODE_CHARS = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789';

export function TextDecode({ text, className = '' }: { text: string; className?: string }) {
  const [shown, setShown] = useState(text);
  const ranRef = useRef(false);

  useEffect(() => {
    if (ranRef.current || prefersReducedMotion()) {
      setShown(text);
      return;
    }
    ranRef.current = true;
    let frame = 0;
    const totalFrames = 14;
    let raf = 0;
    let lastTick = 0;

    const tick = (now: number) => {
      if (now - lastTick >= 28) {
        lastTick = now;
        frame++;
        const revealCount = Math.floor((frame / totalFrames) * text.length);
        const out = text
          .split('')
          .map((ch, idx) => {
            if (ch === ' ' || ch === '.' || idx < revealCount) return ch;
            return DECODE_CHARS[(idx * 7 + frame * 3) % DECODE_CHARS.length];
          })
          .join('');
        setShown(out);
      }
      if (frame < totalFrames) {
        raf = requestAnimationFrame(tick);
      } else {
        setShown(text);
      }
    };
    raf = requestAnimationFrame(tick);
    return () => {
      cancelAnimationFrame(raf);
      setShown(text);
    };
  }, [text]);

  return (
    <span className={`cs-text-decode ${className}`} aria-label={text}>
      <span className="sr-only">{text}</span>
      <span aria-hidden="true">{shown}</span>
    </span>
  );
}

// ─── Effect 18: Checkmark draw (attendance saved & success states) ───────────
export function CheckmarkDraw({
  size = 18,
  className = '',
}: {
  size?: number;
  className?: string;
}) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="2.5"
      strokeLinecap="round"
      strokeLinejoin="round"
      className={`cs-checkmark-draw ${className}`}
      aria-hidden="true"
    >
      <circle className="cs-check-circle" cx="12" cy="12" r="9.5" strokeOpacity="0.28" />
      <polyline className="cs-check-path" points="7.5 12.5 10.7 15.7 16.8 8.8" />
    </svg>
  );
}

// ─── Effect 5: Skeleton handoff (loading to content) ─────────────────────────
export function SkeletonHandoff({
  loading,
  skeleton,
  children,
  className = '',
}: {
  loading: boolean;
  skeleton: React.ReactNode;
  children: React.ReactNode;
  className?: string;
}) {
  return (
    <div className={`cs-skeleton-handoff ${loading ? 'is-loading' : 'is-ready'} ${className}`}>
      {loading ? skeleton : <div className="cs-handoff-content">{children}</div>}
    </div>
  );
}

// ─── Effect 8: Search expand ──────────────────────────────────────────────────
export function ExpandableSearch({
  value,
  onChange,
  placeholder = 'Search…',
  ariaLabel = 'Search',
  className = '',
  id,
}: {
  value: string;
  onChange: (value: string) => void;
  placeholder?: string;
  ariaLabel?: string;
  className?: string;
  id?: string;
}) {
  const autoId = useId();
  const [focused, setFocused] = useState(false);
  const expanded = focused || value.trim().length > 0;

  return (
    <div className={`cs-search-expand ${expanded ? 'is-expanded' : ''} ${className}`}>
      <svg viewBox="0 0 20 20" width="16" height="16" fill="currentColor" aria-hidden="true" className="cs-search-expand-icon">
        <path
          fillRule="evenodd"
          d="M8 4a4 4 0 100 8 4 4 0 000-8zM2 8a6 6 0 1110.89 3.476l4.817 4.817a1 1 0 01-1.414 1.414l-4.816-4.816A6 6 0 012 8z"
          clipRule="evenodd"
        />
      </svg>
      <input
        id={id || autoId}
        type="search"
        value={value}
        onChange={(e) => onChange(e.target.value)}
        onFocus={() => setFocused(true)}
        onBlur={() => setFocused(false)}
        placeholder={placeholder}
        aria-label={ariaLabel}
        className="cs-search-expand-input"
      />
      {value && (
        <button
          type="button"
          className="cs-search-expand-clear"
          onClick={() => onChange('')}
          aria-label="Clear search"
        >
          ×
        </button>
      )}
    </div>
  );
}

// ─── Effect 4: Tap pile glide (stacked photos/cards; tap moves top to back) ──
export interface TapPileItem {
  id: string;
  label: string;
  content: React.ReactNode;
}

export function TapPile({
  items,
  hint = 'Tap or press Enter to cycle card',
  className = '',
}: {
  items: TapPileItem[];
  hint?: string;
  className?: string;
}) {
  const [topIdx, setTopIdx] = useState(0);
  const [gliding, setGliding] = useState(false);

  const cycle = useCallback(() => {
    if (items.length <= 1) return;
    setGliding(true);
    window.setTimeout(() => {
      setTopIdx((i) => (i + 1) % items.length);
      setGliding(false);
    }, prefersReducedMotion() ? 0 : 180);
  }, [items.length]);

  if (items.length === 0) return null;

  const ordered = items.map((_, i) => items[(topIdx + i) % items.length]);

  return (
    <div className={`cs-tap-pile-wrap ${className}`}>
      <div
        className={`cs-tap-pile ${gliding ? 'is-gliding' : ''}`}
        role="button"
        tabIndex={0}
        aria-label={`${ordered[0].label}. ${hint} (${topIdx + 1} of ${items.length})`}
        onClick={cycle}
        onKeyDown={(e) => {
          if (e.key === 'Enter' || e.key === ' ') {
            e.preventDefault();
            cycle();
          }
        }}
      >
        {ordered.slice(0, 3).map((item, depth) => (
          <div
            key={item.id}
            className={`cs-tap-pile-card depth-${depth}`}
            aria-hidden={depth > 0}
          >
            <div className="cs-tap-pile-meta">
              <span>{item.label}</span>
              <span className="cs-mono">{((topIdx + depth) % items.length) + 1}/{items.length}</span>
            </div>
            {item.content}
          </div>
        ))}
      </div>
      {items.length > 1 && <span className="cs-tap-pile-hint">{hint}</span>}
    </div>
  );
}

// ─── Effect 17: Swipe actions (mobile review list; keep visible buttons) ─────
export function SwipeActionCard({
  onSwipeRight,
  onSwipeLeft,
  rightLabel = 'Present',
  leftLabel = 'Absent',
  className = '',
  children,
}: {
  onSwipeRight?: () => void;
  onSwipeLeft?: () => void;
  rightLabel?: string;
  leftLabel?: string;
  className?: string;
  children: React.ReactNode;
}) {
  const startXRef = useRef<number | null>(null);
  const startYRef = useRef<number | null>(null);
  const [offsetX, setOffsetX] = useState(0);
  const [swiping, setSwiping] = useState(false);

  const handleTouchStart = (e: React.TouchEvent) => {
    if (e.touches.length !== 1) return;
    startXRef.current = e.touches[0].clientX;
    startYRef.current = e.touches[0].clientY;
    setSwiping(true);
  };

  const handleTouchMove = (e: React.TouchEvent) => {
    if (startXRef.current == null || startYRef.current == null) return;
    const dx = e.touches[0].clientX - startXRef.current;
    const dy = e.touches[0].clientY - startYRef.current;
    if (Math.abs(dy) > Math.abs(dx) && Math.abs(offsetX) < 10) {
      // Vertical scroll gesture; abort horizontal swipe
      startXRef.current = null;
      setSwiping(false);
      setOffsetX(0);
      return;
    }
    setOffsetX(Math.max(-96, Math.min(96, dx)));
  };

  const handleTouchEnd = () => {
    if (offsetX >= 56 && onSwipeRight) onSwipeRight();
    else if (offsetX <= -56 && onSwipeLeft) onSwipeLeft();
    startXRef.current = null;
    startYRef.current = null;
    setSwiping(false);
    setOffsetX(0);
  };

  return (
    <div
      className={`cs-swipe-card ${swiping ? 'is-swiping' : ''} ${className}`}
      onTouchStart={handleTouchStart}
      onTouchMove={handleTouchMove}
      onTouchEnd={handleTouchEnd}
      onTouchCancel={handleTouchEnd}
    >
      <div className="cs-swipe-underlay" aria-hidden="true">
        <span className="cs-swipe-cue is-right">{rightLabel}</span>
        <span className="cs-swipe-cue is-left">{leftLabel}</span>
      </div>
      <div
        className="cs-swipe-foreground"
        style={{
          transform: offsetX !== 0 ? `translate3d(${offsetX}px, 0, 0)` : undefined,
        }}
      >
        {children}
      </div>
    </div>
  );
}
