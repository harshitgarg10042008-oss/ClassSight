#!/usr/bin/env python3
"""ClassSight load test: N classes each start a multi-shot session, upload F
frames and finalise, within a time budget. Usage:

  python load.py --classes 30 --frames 3 --concurrency 10 --budget 600

Reads manifest.csv (section,assignment_id,room_id,camera_id) produced from
seed.sql. Requires `requests`. Reports wall time, per-class latency stats and
exit code 0 if within budget.
"""
import argparse, base64, csv, io, sys, time
from concurrent.futures import ThreadPoolExecutor
import urllib.request, urllib.parse, json

BASE = "http://localhost:8080"
# 64x64 flat-color JPEG (valid, decodable, contains no faces)
JPEG_B64 = (
    "/9j/4AAQSkZJRgABAQEASABIAAD/2wBDAAgGBgcGBQgHBwcJCQgKDBQNDAsLDBkSEw8UHRof"
    "Hh0aHBwgJC4nICIsIxwcKDcpLDAxNDQ0Hyc5PTgyPC4zNDL/wAALCAABAAEBAREA/8QAFAAB"
    "AAAAAAAAAAAAAAAAAAAACf/EABQQAQAAAAAAAAAAAAAAAAAAAAD/2gAIAQEAAD8AK//Z"
)
JPEG = base64.b64decode(JPEG_B64)


def req(method, path, token=None, data=None, files=None, json_body=None):
    url = BASE + path
    headers = {"X-Requested-With": "XMLHttpRequest"}
    body = None
    if token:
        headers["Authorization"] = "Bearer " + token
    if files:
        boundary = "----rtcboundary"
        buf = io.BytesIO()
        for name, (fname, blob, ctype) in files.items():
            buf.write(f"--{boundary}\r\nContent-Disposition: form-data; name=\"{name}\"; filename=\"{fname}\"\r\nContent-Type: {ctype}\r\n\r\n".encode())
            buf.write(blob); buf.write(b"\r\n")
        buf.write(f"--{boundary}--\r\n".encode())
        body = buf.getvalue()
        headers["Content-Type"] = f"multipart/form-data; boundary={boundary}"
    elif json_body is not None:
        body = json.dumps(json_body).encode()
        headers["Content-Type"] = "application/json"
    elif data is not None:
        body = urllib.parse.urlencode(data).encode()
        headers["Content-Type"] = "application/x-www-form-urlencoded"
    r = urllib.request.Request(url, data=body, headers=headers, method=method)
    try:
        with urllib.request.urlopen(r, timeout=120) as resp:
            return resp.status, json.loads(resp.read() or b"{}")
    except urllib.error.HTTPError as e:
        try:
            return e.code, json.loads(e.read() or b"{}")
        except Exception:
            return e.code, {}


def login():
    status, body = req("POST", "/auth/login",
                       json_body={"usernameOrEmail": "rtc_teacher", "password": "LoadTest#123"})
    if status != 200 or "token" not in body:
        print("LOGIN FAILED", status, body); sys.exit(2)
    return body["token"]


def run_class(token, row, frames):
    section, aid, rid, cid = row
    t0 = time.time()
    st, b = req("POST", f"/capture/multi-shot/start?roomId={rid}&cameraId={cid}&assignmentId={aid}", token)
    if st != 200:
        return (section, time.time() - t0, f"start {st}: {b}")
    sid = b.get("sessionId")
    for _ in range(frames):
        st, b = req("POST", f"/capture/multi-shot/{sid}/frame", token,
                    files={"image": ("frame.jpg", JPEG, "image/jpeg")})
        if st != 200:
            return (section, time.time() - t0, f"frame {st}: {b}")
    st, b = req("POST", f"/capture/multi-shot/{sid}/finalise", token)
    if st != 200:
        return (section, time.time() - t0, f"finalise {st}: {b}")
    return (section, time.time() - t0, "ok")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--classes", type=int, default=30)
    ap.add_argument("--frames", type=int, default=3)
    ap.add_argument("--concurrency", type=int, default=10)
    ap.add_argument("--budget", type=int, default=600)
    ap.add_argument("--manifest", default="manifest.csv")
    args = ap.parse_args()

    with open(args.manifest, newline="") as f:
        rows = list(csv.reader(f))
    rows = rows[1:] if rows and rows[0][0].lower() in ("section", "cs.name") else rows
    rows = rows[: args.classes]
    if len(rows) < args.classes:
        print(f"WARNING: manifest has {len(rows)} classes, wanted {args.classes}")

    token = login()
    print(f"Loaded {len(rows)} classes, concurrency={args.concurrency}, frames={args.frames}")
    t0 = time.time()
    results = []
    with ThreadPoolExecutor(max_workers=args.concurrency) as ex:
        for res in ex.map(lambda r: run_class(token, r, args.frames), rows):
            results.append(res)
            print(f"  {res[0]}: {res[1]:.1f}s {res[2]}", flush=True)
    elapsed = time.time() - t0
    ok = [r for r in results if r[2] == "ok"]
    lat = sorted(r[1] for r in ok)
    print("\n=== LOAD TEST RESULT ===")
    print(f"classes_ok={len(ok)}/{len(results)} elapsed={elapsed:.1f}s budget={args.budget}s")
    if lat:
        print(f"per_class avg={sum(lat)/len(lat):.1f}s p50={lat[len(lat)//2]:.1f}s max={lat[-1]:.1f}s")
    print("VERDICT:", "PASS" if elapsed <= args.budget and len(ok) == len(results) else "FAIL")
    sys.exit(0 if elapsed <= args.budget and len(ok) == len(results) else 1)


if __name__ == "__main__":
    main()
