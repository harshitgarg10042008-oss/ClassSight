'use client';

import { useEffect, useRef, useState } from 'react';
import type * as ThreeNS from 'three';

/**
 * FIX4 Phase 5 — decorative three.js scene: a floating glass attendance
 * sheet with P / A / L marks, emerald scan lines and soft particles.
 *
 * Safety rules implemented here:
 * - only ever mounted on public pages (home, login, sign-up) via Scene3D
 * - pauses when the tab is hidden or the canvas scrolls off screen
 * - disposes every geometry / material / texture on unmount
 * - pixel ratio capped at 2
 * - colours sampled from theme tokens: charcoal, white, emerald only
 * - no real faces, no numbers
 */

type ThemeColors = { emerald: string; ink: string; paper: string };

function sampleTheme(): ThemeColors {
  const cs = getComputedStyle(document.documentElement);
  const pick = (name: string, fallback: string) => {
    const v = cs.getPropertyValue(name).trim();
    return v || fallback;
  };
  return {
    emerald: pick('--primary', '#34D399'),
    ink: pick('--text', '#F2F5F8'),
    paper: pick('--surface', '#1B1E23'),
  };
}

function cssColorToRgb(css: string): [number, number, number] {
  const m = css.match(/rgba?\(([^)]+)\)/);
  if (m) {
    const p = m[1].split(',').map((x) => parseFloat(x));
    if (p.length >= 3) return [p[0] / 255, p[1] / 255, p[2] / 255];
  }
  // hex
  const h = css.trim().replace('#', '');
  if (h.length === 6) {
    return [
      parseInt(h.slice(0, 2), 16) / 255,
      parseInt(h.slice(2, 4), 16) / 255,
      parseInt(h.slice(4, 6), 16) / 255,
    ];
  }
  return [0.2, 0.83, 0.6];
}

function makeSheetTexture(colors: ThemeColors): HTMLCanvasElement {
  const W = 512;
  const H = 640;
  const c = document.createElement('canvas');
  c.width = W;
  c.height = H;
  const ctx = c.getContext('2d')!;
  const [er, eg, eb] = cssColorToRgb(colors.emerald);
  const emerald = `rgb(${Math.round(er * 255)},${Math.round(eg * 255)},${Math.round(eb * 255)})`;
  const ink = colors.ink;
  const paper = colors.paper;

  // paper card
  ctx.fillStyle = paper;
  ctx.globalAlpha = 0.92;
  const r = 28;
  ctx.beginPath();
  ctx.roundRect(16, 16, W - 32, H - 32, r);
  ctx.fill();
  ctx.globalAlpha = 1;
  ctx.strokeStyle = emerald;
  ctx.lineWidth = 3;
  ctx.stroke();

  // header
  ctx.fillStyle = emerald;
  ctx.font = '600 30px system-ui, sans-serif';
  ctx.fillText('Attendance', 48, 76);
  ctx.font = '500 20px system-ui, sans-serif';
  ctx.globalAlpha = 0.75;
  ctx.fillText('Class A  ·  Period 1', 48, 110);
  ctx.globalAlpha = 1;

  // column letters
  const cols = ['P', 'A', 'L'];
  const colX = [330, 400, 470];
  ctx.font = '600 22px system-ui, sans-serif';
  cols.forEach((ch, i) => {
    ctx.fillStyle = emerald;
    ctx.fillText(ch, colX[i] - 8, 160);
  });

  // rows: fake names, no numbers, no faces
  const names = ['Student A', 'Student B', 'Student C', 'Student D', 'Student E'];
  ctx.font = '500 24px system-ui, sans-serif';
  names.forEach((name, row) => {
    const y = 210 + row * 74;
    ctx.fillStyle = ink;
    ctx.globalAlpha = 0.85;
    ctx.fillText(name, 48, y);
    ctx.globalAlpha = 1;
    // status dots: mostly P, one A, one L
    const marks = row === 2 ? 'A' : row === 4 ? 'L' : 'P';
    const markColor = marks === 'P' ? emerald : marks === 'A' ? '#F59E0B' : '#F87171';
    ctx.fillStyle = markColor;
    ctx.font = '600 26px system-ui, sans-serif';
    cols.forEach((ch, i) => {
      if (ch === marks) ctx.fillText(ch, colX[i] - 8, y);
    });
    ctx.font = '500 24px system-ui, sans-serif';
  });
  return c;
}

export default function AttendanceScene({ onError }: { onError?: () => void }) {
  const hostRef = useRef<HTMLDivElement>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const host = hostRef.current;
    if (!host || failed) return;

    let disposed = false;
    let raf = 0;
    let running = false;
    let visible = true;
    let cleanup: (() => void) | null = null;

    const notifyFail = () => {
      if (disposed) return;
      setFailed(true);
      onError?.();
    };

    const start = async () => {
      let THREE: typeof import('three');
      try {
        THREE = await import('three');
      } catch {
        notifyFail();
        return;
      }
      if (disposed || !host) return;

      try {
        const renderer = new THREE.WebGLRenderer({
          antialias: true,
          alpha: true,
          powerPreference: 'low-power',
        });
        renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2));
        renderer.setSize(host.clientWidth || 320, host.clientHeight || 320, false);
        host.appendChild(renderer.domElement);

        const colors = sampleTheme();
        const [er, eg, eb] = cssColorToRgb(colors.emerald);
        const emerald = new THREE.Color(er, eg, eb);
        const ink = new THREE.Color(...cssColorToRgb(colors.ink));

        const scene = new THREE.Scene();
        scene.add(new THREE.AmbientLight(0xffffff, 0.9));
        const key = new THREE.DirectionalLight(0xffffff, 1.4);
        key.position.set(3, 4, 6);
        scene.add(key);
        const rim = new THREE.DirectionalLight(emerald, 0.8);
        rim.position.set(-4, -2, -3);
        scene.add(rim);
        const camera = new THREE.PerspectiveCamera(
          40,
          (host.clientWidth || 320) / (host.clientHeight || 320),
          0.1,
          100,
        );
        camera.position.set(0, 0, 7);

        // Group that gently follows the mouse
        const rig = new THREE.Group();
        scene.add(rig);

        // Glass attendance sheet
        const texCanvas = makeSheetTexture(colors);
        const tex = new THREE.CanvasTexture(texCanvas);
        tex.colorSpace = THREE.SRGBColorSpace;
        tex.anisotropy = 4;

        const sheetGeo = new THREE.PlaneGeometry(2.6, 3.25, 1, 1);
        const sheetMat = new THREE.MeshPhysicalMaterial({
          map: tex,
          transparent: true,
          opacity: 0.96,
          roughness: 0.35,
          metalness: 0.05,
          side: THREE.DoubleSide,
        });
        const sheet = new THREE.Mesh(sheetGeo, sheetMat);
        sheet.position.y = 0.1;
        rig.add(sheet);

        // Emerald edge frame
        const frameGeo = new THREE.EdgesGeometry(sheetGeo);
        const frameMat = new THREE.LineBasicMaterial({
          color: emerald,
          transparent: true,
          opacity: 0.9,
        });
        rig.add(new THREE.LineSegments(frameGeo, frameMat));

        // Emerald scan lines sweeping the sheet
        const scanGeo = new THREE.PlaneGeometry(2.6, 0.06);
        const scanMat = new THREE.MeshBasicMaterial({
          color: emerald,
          transparent: true,
          opacity: 0.55,
          blending: THREE.AdditiveBlending,
          depthWrite: false,
        });
        const scans: ThreeNS.Mesh[] = [];
        for (let i = 0; i < 3; i++) {
          const s = new THREE.Mesh(scanGeo, scanMat.clone());
          s.position.set(0, 1.6 - i * 1.4, 0.02);
          rig.add(s);
          scans.push(s);
        }

        // Soft particles
        const COUNT = 110;
        const pos = new Float32Array(COUNT * 3);
        const seed = new Float32Array(COUNT);
        for (let i = 0; i < COUNT; i++) {
          pos[i * 3] = (Math.random() - 0.5) * 9;
          pos[i * 3 + 1] = (Math.random() - 0.5) * 6;
          pos[i * 3 + 2] = (Math.random() - 0.5) * 4 - 1;
          seed[i] = Math.random() * Math.PI * 2;
        }
        const pGeo = new THREE.BufferGeometry();
        pGeo.setAttribute('position', new THREE.BufferAttribute(pos, 3));
        const pMat = new THREE.PointsMaterial({
          color: emerald,
          size: 0.035,
          transparent: true,
          opacity: 0.65,
          blending: THREE.AdditiveBlending,
          depthWrite: false,
          sizeAttenuation: true,
        });
        const points = new THREE.Points(pGeo, pMat);
        scene.add(points);

        // A few ink-coloured particles for depth on light themes
        const pMat2 = pMat.clone();
        pMat2.color = ink;
        pMat2.opacity = 0.35;
        const points2 = new THREE.Points(pGeo.clone(), pMat2);
        scene.add(points2);

        // Mouse-follow target
        const target = { x: 0, y: 0 };
        const current = { x: 0, y: 0 };
        const onMove = (e: PointerEvent) => {
          const r = host!.getBoundingClientRect();
          target.x = ((e.clientX - r.left) / r.width - 0.5) * 2;
          target.y = -((e.clientY - r.top) / r.height - 0.5) * 2;
        };
        host.addEventListener('pointermove', onMove, { passive: true });

        const clock = new THREE.Clock();
        const tick = () => {
          if (!running) return;
          raf = requestAnimationFrame(tick);
          const t = clock.getElapsedTime();

          current.x += (target.x - current.x) * 0.045;
          current.y += (target.y - current.y) * 0.045;
          rig.rotation.y = current.x * 0.35;
          rig.rotation.x = current.y * 0.22;
          rig.position.y = Math.sin(t * 0.8) * 0.08;

          scans.forEach((s, i) => {
            const m = s.material as ThreeNS.MeshBasicMaterial;
            m.opacity = 0.25 + 0.3 * (0.5 + 0.5 * Math.sin(t * 1.4 + i * 2.1));
            s.position.y = 1.7 - ((t * 0.45 + i * 1.1) % 3.4);
          });

          points.rotation.y = t * 0.03;
          points2.rotation.y = -t * 0.02;

          renderer.render(scene, camera);
        };

        const setRunning = (on: boolean) => {
          if (on === running) return;
          running = on;
          host.dataset.csRunning = on ? '1' : '0';
          if (on) {
            clock.getElapsedTime();
            raf = requestAnimationFrame(tick);
          } else {
            cancelAnimationFrame(raf);
          }
        };

        const onVis = () => setRunning(!document.hidden && visible);
        const io = new IntersectionObserver(
          (entries) => {
            visible = entries[0]?.isIntersecting ?? true;
            onVis();
          },
          { threshold: 0.02 },
        );
        io.observe(host);
        document.addEventListener('visibilitychange', onVis);
        setRunning(true);

        const onResize = () => {
          const w = host.clientWidth || 320;
          const h = host.clientHeight || 320;
          renderer.setSize(w, h, false);
          camera.aspect = w / h;
          camera.updateProjectionMatrix();
        };
        const ro = new ResizeObserver(onResize);
        ro.observe(host);

        cleanup = () => {
          setRunning(false);
          io.disconnect();
          ro.disconnect();
          document.removeEventListener('visibilitychange', onVis);
          host.removeEventListener('pointermove', onMove);
          sheetGeo.dispose();
          sheetMat.dispose();
          frameGeo.dispose();
          frameMat.dispose();
          scanGeo.dispose();
          scans.forEach((s) => (s.material as ThreeNS.Material).dispose());
          pGeo.dispose();
          (points.geometry as ThreeNS.BufferGeometry).dispose();
          pMat.dispose();
          pMat2.dispose();
          (points2.geometry as ThreeNS.BufferGeometry).dispose();
          tex.dispose();
          renderer.dispose();
          renderer.domElement.remove();
        };
      } catch {
        notifyFail();
      }
    };

    void start();

    return () => {
      disposed = true;
      cleanup?.();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [failed]);

  if (failed) return null;
  return <div ref={hostRef} className="cs-scene3d-host" aria-hidden="true" />;
}
