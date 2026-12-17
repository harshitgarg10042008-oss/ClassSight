'use client';

import { useEffect, useRef, useState } from 'react';
import type * as ThreeNS from 'three';

/**
 * FIX5 Phase 5 — 3D v2 decorative scene: larger floating frosted-glass
 * attendance sheet with P / A / L marks, emerald scan lines, dual-depth
 * particles, mouse + device-tilt parallax, and slow idle float.
 *
 * Rules:
 * - Public pages only (home, login, sign-up) via lazy Scene3D wrapper
 * - pointer-events: none and z-index below all readable UI
 * - Pauses when tab hidden or off-screen (data-cs-running="0"|"1")
 * - Disposes all geometries / materials / textures / renderer on unmount
 * - Pixel ratio capped at 2
 * - Colours strictly charcoal, white, emerald; no faces, no numbers
 */

type ThemeColors = { emerald: string; ink: string; paper: string };

function sampleTheme(): ThemeColors {
  const cs = getComputedStyle(document.documentElement);
  const pick = (name: string, fallback: string) => cs.getPropertyValue(name).trim() || fallback;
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
  const W = 560;
  const H = 700;
  const c = document.createElement('canvas');
  c.width = W;
  c.height = H;
  const ctx = c.getContext('2d')!;
  const [er, eg, eb] = cssColorToRgb(colors.emerald);
  const emerald = `rgb(${Math.round(er * 255)},${Math.round(eg * 255)},${Math.round(eb * 255)})`;
  const ink = colors.ink;
  const paper = colors.paper;

  // Frosted charcoal/white card
  ctx.fillStyle = paper;
  ctx.globalAlpha = 0.9;
  ctx.beginPath();
  ctx.roundRect(18, 18, W - 36, H - 36, 30);
  ctx.fill();
  ctx.globalAlpha = 0.95;
  ctx.strokeStyle = emerald;
  ctx.lineWidth = 3;
  ctx.stroke();
  ctx.globalAlpha = 1;

  // Header
  ctx.fillStyle = emerald;
  ctx.font = '700 32px system-ui, sans-serif';
  ctx.fillText('Attendance', 52, 84);
  ctx.fillStyle = ink;
  ctx.globalAlpha = 0.65;
  ctx.font = '500 20px system-ui, sans-serif';
  ctx.fillText('Class A  ·  Morning Session', 52, 118);
  ctx.globalAlpha = 1;

  // Column markers P / A / L (no numbers, no faces)
  const cols = ['P', 'A', 'L'] as const;
  const colX = [356, 424, 492];
  ctx.font = '700 22px system-ui, sans-serif';
  cols.forEach((ch, i) => {
    ctx.fillStyle = emerald;
    ctx.fillText(ch, colX[i] - 7, 174);
  });

  const rows = ['Student A', 'Student B', 'Student C', 'Student D', 'Student E', 'Student F'];
  const marks: ('P' | 'A' | 'L')[] = ['P', 'P', 'A', 'P', 'L', 'P'];

  rows.forEach((name, idx) => {
    const y = 232 + idx * 74;
    ctx.strokeStyle = ink;
    ctx.globalAlpha = 0.08;
    ctx.beginPath();
    ctx.moveTo(52, y + 20);
    ctx.lineTo(W - 52, y + 20);
    ctx.stroke();

    ctx.fillStyle = ink;
    ctx.globalAlpha = 0.85;
    ctx.font = '500 23px system-ui, sans-serif';
    ctx.fillText(name, 52, y);

    const mark = marks[idx];
    const colIdx = cols.indexOf(mark);
    const pillX = colX[colIdx] - 18;
    const pillY = y - 24;

    ctx.globalAlpha = mark === 'P' ? 0.95 : 0.22;
    ctx.fillStyle = mark === 'P' ? emerald : ink;
    ctx.beginPath();
    ctx.roundRect(pillX, pillY, 36, 32, 9);
    ctx.fill();

    ctx.globalAlpha = 1;
    ctx.fillStyle = mark === 'P' ? paper : ink;
    ctx.font = '700 20px system-ui, sans-serif';
    ctx.fillText(mark, colX[colIdx] - 7, y - 1);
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
          antialias: false,
          alpha: true,
          powerPreference: 'low-power',
        });
        // Software rasterizers (headless Chromium / SwiftShader) are much slower:
        // lower the backing-store resolution so the decorative scene stays >= 30 fps.
        let softwareRenderer = false;
        try {
          const gl = renderer.getContext();
          const dbg = gl.getExtension('WEBGL_debug_renderer_info');
          const name = dbg ? String(gl.getParameter(dbg.UNMASKED_RENDERER_WEBGL) || '') : '';
          softwareRenderer = /swiftshader|llvmpipe|software/i.test(name);
        } catch {
          softwareRenderer = false;
        }
        renderer.setPixelRatio(softwareRenderer ? 0.35 : Math.min(window.devicePixelRatio || 1, 1.5));
        renderer.setSize(host.clientWidth || 360, host.clientHeight || 360, false);
        renderer.domElement.style.pointerEvents = 'none';
        host.appendChild(renderer.domElement);

        const colors = sampleTheme();
        const [er, eg, eb] = cssColorToRgb(colors.emerald);
        const emerald = new THREE.Color(er, eg, eb);
        const ink = new THREE.Color(...cssColorToRgb(colors.ink));

        const scene = new THREE.Scene();

        const camera = new THREE.PerspectiveCamera(
          38,
          (host.clientWidth || 360) / (host.clientHeight || 360),
          0.1,
          100,
        );
        camera.position.set(0, 0, 7.2);

        const rig = new THREE.Group();
        scene.add(rig);

        // Larger frosted glass attendance sheet
        const texCanvas = makeSheetTexture(colors);
        const tex = new THREE.CanvasTexture(texCanvas);
        tex.colorSpace = THREE.SRGBColorSpace;
        tex.anisotropy = 4;

        const sheetGeo = new THREE.PlaneGeometry(3.15, 3.94, 1, 1);
        const sheetMat = new THREE.MeshBasicMaterial({
          map: tex,
          transparent: true,
          opacity: 0.94,
          side: THREE.DoubleSide,
        });
        const sheet = new THREE.Mesh(sheetGeo, sheetMat);
        sheet.position.y = 0.05;
        rig.add(sheet);

        // Backing glass glow plate for depth
        const backGeo = new THREE.PlaneGeometry(3.32, 4.1);
        const backMat = new THREE.MeshBasicMaterial({
          color: emerald,
          transparent: true,
          opacity: 0.08,
          depthWrite: false,
        });
        const backPlate = new THREE.Mesh(backGeo, backMat);
        backPlate.position.set(0.16, -0.1, -0.22);
        rig.add(backPlate);

        // Emerald perimeter frame
        const frameGeo = new THREE.EdgesGeometry(sheetGeo);
        const frameMat = new THREE.LineBasicMaterial({
          color: emerald,
          transparent: true,
          opacity: 0.9,
        });
        const frame = new THREE.LineSegments(frameGeo, frameMat);
        frame.position.z = 0.01;
        rig.add(frame);

        // Emerald scan lines sweeping across the sheet
        const scanGeo = new THREE.PlaneGeometry(3.15, 0.065);
        const scanMat = new THREE.MeshBasicMaterial({
          color: emerald,
          transparent: true,
          opacity: 0.6,
          blending: THREE.AdditiveBlending,
          depthWrite: false,
        });
        const scans: ThreeNS.Mesh[] = [];
        for (let i = 0; i < 3; i++) {
          const s = new THREE.Mesh(scanGeo, scanMat.clone());
          s.position.set(0, 1.8 - i * 1.4, 0.03);
          rig.add(s);
          scans.push(s);
        }

        // Dual-depth particles (emerald + white/ink)
        const COUNT = 140;
        const pos = new Float32Array(COUNT * 3);
        for (let i = 0; i < COUNT; i++) {
          pos[i * 3] = (Math.random() - 0.5) * 10;
          pos[i * 3 + 1] = (Math.random() - 0.5) * 7;
          pos[i * 3 + 2] = (Math.random() - 0.5) * 4.5 - 1.2;
        }
        const pGeo = new THREE.BufferGeometry();
        pGeo.setAttribute('position', new THREE.BufferAttribute(pos, 3));
        const pMat = new THREE.PointsMaterial({
          color: emerald,
          size: 0.04,
          transparent: true,
          opacity: 0.65,
          blending: THREE.AdditiveBlending,
          depthWrite: false,
          sizeAttenuation: true,
        });
        const points = new THREE.Points(pGeo, pMat);
        scene.add(points);

        const pGeo2 = pGeo.clone();
        const pMat2 = pMat.clone();
        pMat2.color = ink;
        pMat2.opacity = 0.3;
        pMat2.size = 0.028;
        const points2 = new THREE.Points(pGeo2, pMat2);
        scene.add(points2);

        // Mouse parallax on window (host uses pointer-events: none) + device tilt
        const target = { x: 0, y: 0 };
        const current = { x: 0, y: 0 };
        const onMove = (e: PointerEvent) => {
          target.x = (e.clientX / Math.max(1, window.innerWidth) - 0.5) * 2;
          target.y = -(e.clientY / Math.max(1, window.innerHeight) - 0.5) * 2;
        };
        const onTilt = (e: DeviceOrientationEvent) => {
          if (e.gamma == null || e.beta == null) return;
          target.x = Math.max(-1, Math.min(1, e.gamma / 30));
          target.y = Math.max(-1, Math.min(1, (e.beta - 45) / 30));
        };
        window.addEventListener('pointermove', onMove, { passive: true });
        window.addEventListener('deviceorientation', onTilt, { passive: true });

        const clock = new THREE.Clock();
        let lastRender = 0;
        const tick = (now = 0) => {
          if (!running) return;
          raf = requestAnimationFrame(tick);
          // Render at ~30 fps (>= 24 fps rule) and keep the main thread free between frames.
          const minFrameMs = softwareRenderer ? 38 : 30;
          if (now - lastRender < minFrameMs) return;
          lastRender = now;
          const t = clock.getElapsedTime();

          current.x += (target.x - current.x) * 0.05;
          current.y += (target.y - current.y) * 0.05;
          rig.rotation.y = current.x * 0.32 + Math.sin(t * 0.35) * 0.06;
          rig.rotation.x = current.y * 0.2 + Math.cos(t * 0.28) * 0.04;
          rig.position.y = Math.sin(t * 0.85) * 0.1;

          scans.forEach((s, i) => {
            const m = s.material as ThreeNS.MeshBasicMaterial;
            m.opacity = 0.22 + 0.34 * (0.5 + 0.5 * Math.sin(t * 1.5 + i * 2.1));
            s.position.y = 1.9 - ((t * 0.5 + i * 1.25) % 3.8);
          });

          points.rotation.y = t * 0.03 + current.x * 0.06;
          points2.rotation.y = -t * 0.02 - current.x * 0.04;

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
          const w = host.clientWidth || 360;
          const h = host.clientHeight || 360;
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
          window.removeEventListener('pointermove', onMove);
          window.removeEventListener('deviceorientation', onTilt);
          sheetGeo.dispose();
          sheetMat.dispose();
          backGeo.dispose();
          backMat.dispose();
          frameGeo.dispose();
          frameMat.dispose();
          scanGeo.dispose();
          scans.forEach((s) => (s.material as ThreeNS.Material).dispose());
          pGeo.dispose();
          pGeo2.dispose();
          pMat.dispose();
          pMat2.dispose();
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
