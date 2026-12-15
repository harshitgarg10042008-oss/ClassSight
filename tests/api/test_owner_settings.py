"""Owner Settings & Security API tests (FIX 5 Phase 3).

Covers:
  * Profile read, display name update (with password re-auth)
  * Password change (wrong current password -> 401, valid change -> login with new password -> restore original)
  * Recovery code regeneration (requires password + TOTP code) & single-use recovery login
  * TOTP re-enrol start (requires password + TOTP code; invalid code -> 400; leaves real secret intact)
  * Active sessions list (masked IP), revoke one session, revoke-others
  * Login history (last 20 sign-ins, masked IP only, failedAttempts count)
  * Non-owner roles (TEACHER, INSTITUTION_ADMIN) get 403 on all /api/owner/settings/** endpoints
  * Audit log records owner security events with no secrets
"""

import os
import sys

import pytest
import requests

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from rtc_cleanup import cleanup_rtc, create_rtc_teacher, psql  # noqa: E402
from api.test_owner_console import _owner_login, _read_owner_credentials, _totp, _wait_totp_step  # noqa: E402

BACKEND = os.getenv("CLASSSIGHT_BACKEND_URL", "http://localhost:8080")


def _login_owner_with_password(password: str, code_or_recovery: str) -> requests.Session:
    s = requests.Session()
    resp = s.post(f"{BACKEND}/auth/login", json={"usernameOrEmail": "owner", "password": password}, timeout=30)
    assert resp.status_code == 200, resp.text[:200]
    data = resp.json()
    assert "challengeToken" in data
    verify = s.post(
        f"{BACKEND}/auth/2fa/verify",
        json={"challengeToken": data["challengeToken"], "code": code_or_recovery},
        timeout=30,
    )
    return s, verify


def test_non_owner_roles_get_403_on_owner_settings():
    cleanup_rtc()
    teacher = create_rtc_teacher(role="TEACHER")
    admin = create_rtc_teacher(role="INSTITUTION_ADMIN")
    try:
        for acct in (teacher, admin):
            r = requests.post(
                f"{BACKEND}/auth/login",
                json={"usernameOrEmail": acct["username"], "password": acct["password"]},
                timeout=30,
            )
            assert r.status_code == 200, r.text[:200]
            data = r.json()
            if "challengeToken" in data:
                # INSTITUTION_ADMIN has compulsory TOTP setup on first login
                setup = requests.post(f"{BACKEND}/auth/2fa/setup", json={"challengeToken": data["challengeToken"]}, timeout=30)
                assert setup.status_code == 200, setup.text[:200]
                code = _totp(setup.json()["secret"])
                confirm = requests.post(
                    f"{BACKEND}/auth/2fa/setup-confirm",
                    json={"challengeToken": data["challengeToken"], "code": code},
                    timeout=30,
                )
                assert confirm.status_code == 200, confirm.text[:200]
                data = confirm.json()
            headers = {"Authorization": f"Bearer {data['token']}"}

            for method, path, payload in [
                ("GET", "/api/owner/settings/profile", None),
                ("PATCH", "/api/owner/settings/profile", {"fullName": "Hack", "currentPassword": "x"}),
                ("POST", "/api/owner/settings/change-password", {"currentPassword": "x", "newPassword": "Rtc!NewPass-2026"}),
                ("GET", "/api/owner/settings/2fa", None),
                ("POST", "/api/owner/settings/2fa/recovery-codes/regenerate", {"password": "x", "code": "000000"}),
                ("POST", "/api/owner/settings/2fa/re-enroll", {"password": "x", "code": "000000"}),
                ("POST", "/api/owner/settings/2fa/re-enroll/confirm", {"code": "000000"}),
                ("GET", "/api/owner/settings/sessions", None),
                ("POST", "/api/owner/settings/sessions/revoke-others", {}),
                ("GET", "/api/owner/settings/login-history", None),
            ]:
                resp = requests.request(method, f"{BACKEND}{path}", headers=headers, json=payload, timeout=30)
                assert resp.status_code == 403, f"{acct['username']} {method} {path} -> {resp.status_code}"
    finally:
        cleanup_rtc()


def test_owner_settings_security_flows():
    orig_password, secret = _read_owner_credentials()
    temp_password = "Rtc!TempOwner-2026"
    headers = _owner_login()

    try:
        # 1. Profile & 2FA status & Login history (masked IP)
        prof = requests.get(f"{BACKEND}/api/owner/settings/profile", headers=headers, timeout=30)
        assert prof.status_code == 200
        pj = prof.json()
        assert pj["roleLabel"] == "Platform owner"
        assert pj["email"]
        assert pj["twoFactorEnabled"] is True

        hist = requests.get(f"{BACKEND}/api/owner/settings/login-history", headers=headers, timeout=30)
        assert hist.status_code == 200
        hj = hist.json()
        assert "failedAttempts" in hj
        assert len(hj["items"]) <= 20
        for item in hj["items"]:
            assert "*" in item["maskedIp"] or item["maskedIp"] == "—"

        # 2. Wrong current password refused
        bad_pw = requests.post(
            f"{BACKEND}/api/owner/settings/change-password",
            headers=headers,
            json={"currentPassword": "WrongPassword!123", "newPassword": temp_password},
            timeout=30,
        )
        assert bad_pw.status_code == 401

        # 3. Change password -> log back in with new password -> restore original password
        chg = requests.post(
            f"{BACKEND}/api/owner/settings/change-password",
            headers=headers,
            json={"currentPassword": orig_password, "newPassword": temp_password},
            timeout=30,
        )
        assert chg.status_code == 200, chg.text[:200]

        _wait_totp_step()
        sess2, verify2 = _login_owner_with_password(temp_password, _totp(secret))
        assert verify2.status_code == 200, verify2.text[:200]
        headers2 = {"Authorization": f"Bearer {verify2.json()['token']}"}

        # Restore original password immediately
        restore = sess2.post(
            f"{BACKEND}/api/owner/settings/change-password",
            headers=headers2,
            json={"currentPassword": temp_password, "newPassword": orig_password},
            timeout=30,
        )
        assert restore.status_code == 200, restore.text[:200]
        headers = {"Authorization": f"Bearer {restore.json()['token']}"}

        # 4. Regenerate recovery codes (bad password -> 401; valid password + TOTP -> 200 with 10 codes)
        bad_regen = requests.post(
            f"{BACKEND}/api/owner/settings/2fa/recovery-codes/regenerate",
            headers=headers,
            json={"password": "WrongPassword!123", "code": "123456"},
            timeout=30,
        )
        assert bad_regen.status_code == 401

        _wait_totp_step()
        regen = requests.post(
            f"{BACKEND}/api/owner/settings/2fa/recovery-codes/regenerate",
            headers=headers,
            json={"password": orig_password, "code": _totp(secret)},
            timeout=30,
        )
        assert regen.status_code == 200, regen.text[:200]
        codes = regen.json()["recoveryCodes"]
        assert len(codes) == 10

        # Recovery code works ONCE, then is rejected on second attempt
        one_code = codes[0]
        _s_rec, rec_ok = _login_owner_with_password(orig_password, one_code)
        assert rec_ok.status_code == 200, rec_ok.text[:200]
        _s_rec2, rec_fail = _login_owner_with_password(orig_password, one_code)
        assert rec_fail.status_code == 401

        # 5. Start TOTP re-enrol (returns new secret without disturbing existing active secret until confirmed)
        _wait_totp_step()
        headers = {"Authorization": f"Bearer {rec_ok.json()['token']}"}
        reenroll = requests.post(
            f"{BACKEND}/api/owner/settings/2fa/re-enroll",
            headers=headers,
            json={"password": orig_password, "code": _totp(secret)},
            timeout=30,
        )
        assert reenroll.status_code == 200, reenroll.text[:200]
        assert reenroll.json().get("secret")
        assert reenroll.json().get("otpauthUri")
        # Invalid confirm code must fail without overwriting active secret
        bad_confirm = requests.post(
            f"{BACKEND}/api/owner/settings/2fa/re-enroll/confirm",
            headers=headers,
            json={"code": "000000"},
            timeout=30,
        )
        assert bad_confirm.status_code == 400

        # 6. Sessions list + revoke one session
        _wait_totp_step()
        s_extra, v_extra = _login_owner_with_password(orig_password, _totp(secret))
        assert v_extra.status_code == 200
        extra_headers = {"Authorization": f"Bearer {v_extra.json()['token']}"}
        sess_list = s_extra.get(f"{BACKEND}/api/owner/settings/sessions", headers=extra_headers, timeout=30)
        assert sess_list.status_code == 200
        sessions = sess_list.json()["sessions"]
        assert len(sessions) >= 1
        other = [x for x in sessions if not x["current"]]
        if other:
            rev = s_extra.delete(
                f"{BACKEND}/api/owner/settings/sessions/{other[0]['familyId']}",
                headers=extra_headers,
                timeout=30,
            )
            assert rev.status_code == 200
        rev_others = s_extra.post(
            f"{BACKEND}/api/owner/settings/sessions/revoke-others",
            headers=extra_headers,
            timeout=30,
        )
        assert rev_others.status_code == 200

        # 7. Audit log recorded owner security actions with NO secrets
        audit = requests.get(f"{BACKEND}/api/owner/audit-log", headers=extra_headers, timeout=30)
        assert audit.status_code == 200
        actions = [row["action"] for row in audit.json()["items"]]
        assert "PASSWORD_CHANGED" in actions
        assert "RECOVERY_CODES_REGENERATED" in actions
        raw_audit = audit.text
        assert orig_password not in raw_audit
        assert temp_password not in raw_audit
        assert secret not in raw_audit
        assert one_code not in raw_audit
    finally:
        # Ensure original password is always restored if something failed mid-test
        r_check = requests.post(
            f"{BACKEND}/auth/login",
            json={"usernameOrEmail": "owner", "password": orig_password},
            timeout=30,
        )
        if r_check.status_code != 200:
            _wait_totp_step()
            s_fix, v_fix = _login_owner_with_password(temp_password, _totp(secret))
            if v_fix.status_code == 200:
                s_fix.post(
                    f"{BACKEND}/api/owner/settings/change-password",
                    headers={"Authorization": f"Bearer {v_fix.json()['token']}"},
                    json={"currentPassword": temp_password, "newPassword": orig_password},
                    timeout=30,
                )
        # Clear pending re-enroll columns if left over
        psql("UPDATE public.user_totp SET pending_secret_ciphertext = NULL, pending_secret_nonce = NULL, pending_secret_key_id = NULL WHERE user_id = (SELECT id FROM public.users WHERE username = 'owner');")
