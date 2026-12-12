import io
import os

import requests
from PIL import Image


BASE_URL = os.getenv("CLASSSIGHT_BACKEND_URL", "https://localhost").rstrip("/")
VERIFY_TLS = os.getenv("CLASSSIGHT_TLS_VERIFY", "true").lower() not in ("false", "0", "no")
USERNAME = os.getenv("CLASSSIGHT_USER", "teacher2")
PASSWORD = os.getenv("CLASSSIGHT_PASSWORD", "teacher123")
XHR = {"X-Requested-With": "XMLHttpRequest"}


def _first_id(items, *keys):
    for item in items:
        for key in keys:
            if item.get(key) is not None:
                return item[key]
    raise AssertionError(f"No item had any of the expected identifiers: {keys}")


def _items(payload):
    if isinstance(payload, list):
        return payload
    if isinstance(payload, dict):
        for key in ("content", "items", "data", "assignments", "rooms", "cameras"):
            if isinstance(payload.get(key), list):
                return payload[key]
        return [payload]
    return []


def test_https_proxy_login_capture_review_and_finalize():
    client = requests.Session()
    client.verify = VERIFY_TLS
    created_session_id = None
    try:
        plans = client.get(f"{BASE_URL}/public/plans", timeout=30)
        assert plans.status_code == 200
        assert isinstance(plans.json(), dict)

        page = client.get(f"{BASE_URL}/login", timeout=30)
        assert page.status_code == 200
        assert page.url.startswith("https://")

        login = client.post(
            f"{BASE_URL}/auth/login",
            json={"usernameOrEmail": USERNAME, "password": PASSWORD},
            headers=XHR,
            timeout=30,
        )
        assert login.status_code == 200, login.text[:300]
        set_cookie_headers = (
            login.raw.headers.getlist("Set-Cookie")
            if hasattr(login.raw.headers, "getlist")
            else [login.headers.get("Set-Cookie", "")]
        )
        set_cookie = "\n".join(set_cookie_headers)
        assert "cs_access=" in set_cookie and "Secure" in set_cookie
        assert "cs_refresh=" in set_cookie and "Secure" in set_cookie

        assignments = client.get(f"{BASE_URL}/teacher/assignments", timeout=30)
        rooms = client.get(f"{BASE_URL}/api/rooms", timeout=30)
        cameras = client.get(f"{BASE_URL}/api/cameras", timeout=30)
        assert assignments.status_code == rooms.status_code == cameras.status_code == 200
        assignment_id = _first_id(_items(assignments.json()), "id", "assignmentId")
        room_id = _first_id(_items(rooms.json()), "id", "roomId")
        camera_id = _first_id(_items(cameras.json()), "id", "cameraId")

        start = client.post(
            f"{BASE_URL}/capture/multi-shot/start",
            params={
                "roomId": room_id,
                "cameraId": camera_id,
                "assignmentId": assignment_id,
                "sessionType": "TEST",
            },
            headers=XHR,
            timeout=60,
        )
        assert start.status_code == 200, start.text[:300]
        created_session_id = start.json()["sessionId"]

        image_buffer = io.BytesIO()
        Image.new("RGB", (640, 480), color=(210, 210, 210)).save(image_buffer, format="JPEG")
        frame = client.post(
            f"{BASE_URL}/capture/multi-shot/{created_session_id}/frame",
            files={"image": ("blank-smoke.jpg", image_buffer.getvalue(), "image/jpeg")},
            headers=XHR,
            timeout=180,
        )
        assert frame.status_code == 200, frame.text[:300]

        finalise = client.post(
            f"{BASE_URL}/capture/multi-shot/{created_session_id}/finalise",
            headers=XHR,
            timeout=60,
        )
        assert finalise.status_code == 200, finalise.text[:300]
        assert finalise.json()["sessionStatus"] == "REVIEW_REQUIRED"

        review = client.get(
            f"{BASE_URL}/api/attendance-sessions/{created_session_id}/review",
            timeout=30,
        )
        assert review.status_code == 200, review.text[:300]
        assert review.json()["status"] == "REVIEW_REQUIRED"
        decisions = [
            {"studentId": row["studentId"], "decision": "ABSENT"}
            for row in review.json().get("allRecords", [])
            if row.get("status") == "REVIEW"
        ]
        completed = client.post(
            f"{BASE_URL}/api/attendance-sessions/{created_session_id}/review",
            json={"decisions": decisions, "acknowledgeUnknownFaces": True},
            headers=XHR,
            timeout=30,
        )
        assert completed.status_code == 200, completed.text[:300]
        assert completed.json()["status"] == "FINALIZED"

        actuator = client.get(f"{BASE_URL}/actuator/prometheus", timeout=30)
        assert actuator.status_code != 200, "Actuator must not be routed through the public Caddy listener"
    finally:
        if created_session_id is not None:
            client.delete(
                f"{BASE_URL}/api/attendance-sessions/{created_session_id}",
                headers=XHR,
                timeout=30,
            )
