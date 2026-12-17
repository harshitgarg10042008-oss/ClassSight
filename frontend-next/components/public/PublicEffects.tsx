'use client';

import { useEffect, useState } from 'react';

/**
 * Lightweight, zero-dependency public-page interactivity:
 * - Top scroll-progress bar
 * - CSS-variable cursor spotlight glow on .cs-landing-main
 * - Subtle 3D tilt + glare on cards and .cs-hero-mockup
 * - Magnetic hover on .button-glow-primary
 * - Scroll-reveal via IntersectionObserver
 * Respects prefers-reduced-motion: reduce.
 */
export function PublicEffects() {
  const [progress, setProgress] = useState(0);

  useEffect(() => {
    const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;

    const onScroll = () => {
      const doc = document.documentElement;
      const max = doc.scrollHeight - window.innerHeight;
      setProgress(max > 0 ? Math.min(100, Math.max(0, (window.scrollY / max) * 100)) : 0);
    };
    onScroll();
    window.addEventListener('scroll', onScroll, { passive: true });

    if (reduced) {
      document.querySelectorAll('[data-reveal]').forEach((el) => el.classList.add('is-revealed'));
      document.querySelectorAll<HTMLElement>('[data-countup]').forEach((el) => {
        const target = el.dataset.countup;
        if (target != null) el.textContent = target;
      });
      return () => window.removeEventListener('scroll', onScroll);
    }

    // Scroll reveal + number count-up
    const io = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) {
            entry.target.classList.add('is-revealed');
            entry.target.querySelectorAll<HTMLElement>('[data-countup]').forEach((el) => {
              if (el.dataset.counted) return;
              el.dataset.counted = '1';
              const raw = el.dataset.countup || '';
              const num = parseFloat(raw.replace(/[^0-9.]/g, ''));
              const suffix = raw.replace(/[0-9.]/g, '');
              if (!Number.isFinite(num)) return;
              const decimals = raw.includes('.') ? (raw.split('.')[1]?.replace(/[^0-9]/g, '').length || 0) : 0;
              const start = performance.now();
              const dur = 600;
              const tick = (now: number) => {
                const p = Math.min(1, (now - start) / dur);
                const val = num * (1 - Math.pow(1 - p, 3));
                el.textContent = `${val.toFixed(decimals)}${suffix}`;
                if (p < 1) requestAnimationFrame(tick);
                else el.textContent = raw;
              };
              requestAnimationFrame(tick);
            });
            io.unobserve(entry.target);
          }
        }
      },
      { threshold: 0.08 }
    );
    document.querySelectorAll('[data-reveal], .cs-landing-section').forEach((el) => io.observe(el));

    // Spotlight + Liquid tilt (one public hero card only) + Magnetic primary CTA (desktop pointer only)
    const isFinePointer = window.matchMedia?.('(pointer: fine)').matches ?? true;

    const onPointerMove = (e: PointerEvent) => {
      if (e.pointerType === 'touch') return;
      const main = document.querySelector('.cs-landing-main') as HTMLElement | null;
      if (main) {
        const mr = main.getBoundingClientRect();
        main.style.setProperty('--spot-x', `${Math.round(e.clientX - mr.left)}px`);
        main.style.setProperty('--spot-y', `${Math.round(e.clientY - mr.top)}px`);
      }

      // Effect 10: Liquid tilt on the single public hero card (.cs-hero-mockup) only
      const heroCard = (e.target as HTMLElement | null)?.closest('.cs-hero-mockup') as HTMLElement | null;
      if (heroCard) {
        const r = heroCard.getBoundingClientRect();
        const nx = (e.clientX - r.left) / Math.max(1, r.width) - 0.5;
        const ny = (e.clientY - r.top) / Math.max(1, r.height) - 0.5;
        heroCard.style.setProperty('--tilt-rx', `${(-ny * 4.5).toFixed(2)}deg`);
        heroCard.style.setProperty('--tilt-ry', `${(nx * 5.5).toFixed(2)}deg`);
        heroCard.style.setProperty('--glare-x', `${Math.round((nx + 0.5) * 100)}%`);
        heroCard.style.setProperty('--glare-y', `${Math.round((ny + 0.5) * 100)}%`);
      }

      // Effect 3: Magnetic button on public home primary CTA, desktop fine pointer only
      if (isFinePointer) {
        const mag = (e.target as HTMLElement | null)?.closest('.button-glow-primary') as HTMLElement | null;
        if (mag) {
          const r = mag.getBoundingClientRect();
          const dx = ((e.clientX - (r.left + r.width / 2)) / Math.max(1, r.width)) * 8;
          const dy = ((e.clientY - (r.top + r.height / 2)) / Math.max(1, r.height)) * 5;
          mag.style.setProperty('--mag-x', `${dx.toFixed(1)}px`);
          mag.style.setProperty('--mag-y', `${dy.toFixed(1)}px`);
        }
      }
    };

    const onPointerOut = (e: PointerEvent) => {
      const heroCard = (e.target as HTMLElement | null)?.closest('.cs-hero-mockup') as HTMLElement | null;
      if (heroCard && !heroCard.contains(e.relatedTarget as Node | null)) {
        heroCard.style.removeProperty('--tilt-rx');
        heroCard.style.removeProperty('--tilt-ry');
      }
      const mag = (e.target as HTMLElement | null)?.closest('.button-glow-primary') as HTMLElement | null;
      if (mag && !mag.contains(e.relatedTarget as Node | null)) {
        mag.style.removeProperty('--mag-x');
        mag.style.removeProperty('--mag-y');
      }
    };

    window.addEventListener('pointermove', onPointerMove, { passive: true });
    window.addEventListener('pointerout', onPointerOut, { passive: true });

    return () => {
      io.disconnect();
      window.removeEventListener('scroll', onScroll);
      window.removeEventListener('pointermove', onPointerMove);
      window.removeEventListener('pointerout', onPointerOut);
    };
  }, []);

  return (
    <div className="cs-scroll-progress-track" aria-hidden="true">
      <div className="cs-scroll-progress-bar" style={{ width: `${progress}%` }} />
    </div>
  );
}
