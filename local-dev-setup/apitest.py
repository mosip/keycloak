#!/usr/bin/env python3
"""Laptop API checks for local Keycloak 26. Stdlib only. Does not print secrets or tokens.

This is not mosip-functional-tests (cluster apitest-rig for IDA/PMS/prereg).

  python apitest.py
  python apitest.py http://127.0.0.1:8180/auth/ admin admin
  python apitest.py http://keycloak:8080/auth/ admin admin
"""
from __future__ import annotations

import base64
import json
import sys
import urllib.error
import urllib.parse
import urllib.request

DEFAULT_BASE = "http://127.0.0.1:8180/auth/"
SMOKE_USERNAME = "kc16-local-smoke"
MIGRATE_USERS_MIN = 700
MIGRATE_CLIENTS = 45
CC_CLIENT_HINTS = (
    "mosip-prereg-client",
    "preregistration",
    "mosip-ida-client",
    "mosip-pms-client",
    "mosip-resident-client",
    "mosip-toolkit-client",
)


class ApiError(RuntimeError):
    def __init__(self, status, body, url):
        super().__init__("HTTP %s %s: %s" % (status, url, body[:300]))
        self.status = status
        self.body = body
        self.url = url


def request(method, url, token=None, data=None, timeout=60, form=False):
    headers = {}
    body = None
    if token:
        headers["Authorization"] = "Bearer " + token
    if data is not None:
        if form:
            body = urllib.parse.urlencode(data).encode("utf-8")
            headers["Content-Type"] = "application/x-www-form-urlencoded"
        else:
            body = json.dumps(data).encode("utf-8")
            headers["Content-Type"] = "application/json"
    req = urllib.request.Request(url, data=body, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read()
            return resp.status, raw.decode("utf-8", errors="replace") if raw else ""
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", errors="replace")
        raise ApiError(e.code, raw, url) from e


def get_json(url, token=None, timeout=60):
    status, body = request("GET", url, token=token, timeout=timeout)
    return status, json.loads(body) if body else {}


def jwt_payload(access_token):
    parts = access_token.split(".")
    if len(parts) < 2:
        raise ValueError("not a JWT")
    pad = "=" * ((4 - len(parts[1]) % 4) % 4)
    return json.loads(base64.urlsafe_b64decode(parts[1] + pad))


class Rig:
    def __init__(self, base, user, password):
        self.base = base.rstrip("/") + "/"
        self.user = user
        self.password = password
        self.tok = None
        self.failed = 0
        self.passed = 0
        self.skipped = 0

    def url(self, path):
        return self.base.rstrip("/") + "/" + path.lstrip("/")

    def ok(self, name, detail=""):
        self.passed += 1
        extra = ("  " + detail) if detail else ""
        print("PASS  %s%s" % (name, extra))

    def fail(self, name, detail):
        self.failed += 1
        print("FAIL  %s  %s" % (name, detail))

    def skip(self, name, detail):
        self.skipped += 1
        print("SKIP  %s  %s" % (name, detail))

    def check(self, name, cond, detail_ok="", detail_fail=""):
        if cond:
            self.ok(name, detail_ok)
        else:
            self.fail(name, detail_fail or "assertion failed")

    def admin_token(self):
        status, body = request(
            "POST",
            self.url("realms/master/protocol/openid-connect/token"),
            form=True,
            data={
                "grant_type": "password",
                "client_id": "admin-cli",
                "username": self.user,
                "password": self.password,
            },
        )
        data = json.loads(body)
        tok = data.get("access_token")
        if not tok:
            raise RuntimeError("admin token missing")
        self.tok = tok
        return tok

    def admin(self, path):
        return get_json(self.url("admin/" + path.lstrip("/")), token=self.tok)

    def run(self):
        print("base=%s" % self.base.rstrip("/"))
        self.test_master_realm()
        self.test_admin_token()
        self.test_mosip_realm()
        realm = self._realm
        mode = self.detect_mode()
        print("mode=%s" % mode)
        self.test_themes(realm)
        self.test_discovery()
        self.test_jwks()
        self.test_admin_console_html()
        self.test_account_console_html()
        self.test_login_page()
        self.test_clients(mode)
        self.test_client_credentials()
        if mode == "migrate":
            self.test_migrate_counts()
            self.test_session_state_scope()
            self.test_registration_profile()
            self.test_smoke_user()
        elif mode == "init":
            self.test_init_client()
        print("")
        print(
            "%s passed, %s failed, %s skipped"
            % (self.passed, self.failed, self.skipped)
        )
        return 1 if self.failed else 0

    def detect_mode(self):
        try:
            _, body = request(
                "GET",
                self.url("admin/realms/mosip/users/count?enabled=true"),
                token=self.tok,
            )
            n = int(body)
        except (ApiError, ValueError):
            return "unknown"
        if n >= MIGRATE_USERS_MIN:
            return "migrate"
        return "init"

    def test_master_realm(self):
        try:
            status, data = get_json(self.url("realms/master"))
            self.check(
                "master_realm",
                status == 200 and data.get("realm") == "master",
                "200",
                "status=%s realm=%s" % (status, data.get("realm")),
            )
        except Exception as e:
            self.fail("master_realm", str(e))

    def test_admin_token(self):
        try:
            self.admin_token()
            self.ok("admin_token", "grant_type=password client_id=admin-cli")
        except Exception as e:
            self.fail("admin_token", str(e))
            raise SystemExit(1)

    def test_mosip_realm(self):
        try:
            status, data = self.admin("realms/mosip")
            self._realm = data
            self.check(
                "mosip_realm",
                status == 200 and data.get("realm") == "mosip",
                "200",
                "run init or migrate first (status=%s)" % status,
            )
        except ApiError as e:
            self._realm = {}
            self.fail("mosip_realm", "run init or migrate first (%s)" % e)

    def test_themes(self, realm):
        names = (
            realm.get("loginTheme"),
            realm.get("accountTheme"),
            realm.get("adminTheme"),
            realm.get("emailTheme"),
        )
        self.check(
            "themes_mosip",
            names == ("mosip", "mosip", "mosip", "mosip"),
            "login/account/admin/email=mosip",
            "got %s" % (names,),
        )

    def test_discovery(self):
        try:
            status, conf = get_json(self.url("realms/mosip/.well-known/openid-configuration"))
            issuer = conf.get("issuer") or ""
            self.check(
                "discovery_issuer_auth",
                status == 200 and "/auth/realms/mosip" in issuer,
                issuer,
                "issuer=%s" % issuer,
            )
            missing = [
                k
                for k in (
                    "authorization_endpoint",
                    "token_endpoint",
                    "jwks_uri",
                    "end_session_endpoint",
                )
                if "/auth/" not in (conf.get(k) or "")
            ]
            self.check(
                "discovery_auth_path",
                not missing,
                "token/jwks/logout under /auth/",
                "missing /auth/ on %s" % missing,
            )
            self._conf = conf
        except Exception as e:
            self._conf = {}
            self.fail("discovery_issuer_auth", str(e))

    def test_jwks(self):
        jwks_uri = (self._conf or {}).get("jwks_uri")
        if not jwks_uri:
            self.fail("jwks", "no jwks_uri in discovery")
            return
        try:
            # Discovery may list localhost; use the same host as --base.
            path = "realms/mosip/protocol/openid-connect/certs"
            status, data = get_json(self.url(path))
            n = len(data.get("keys") or [])
            self.check("jwks", status == 200 and n >= 1, "%s keys" % n, "keys=%s" % n)
        except Exception as e:
            self.fail("jwks", str(e))

    def test_admin_console_html(self):
        try:
            status, html = request("GET", self.url("admin/mosip/console/"))
            ok = (
                status == 200
                and "index.ftl" not in html
                and "admin/mosip" in html
                and "mosip.css" in html
                and "mosiplogo" in html
            )
            self.check(
                "admin_console_theme",
                ok,
                "mosip.css + mosiplogo, no index.ftl",
                "status=%s snippet check failed" % status,
            )
        except Exception as e:
            self.fail("admin_console_theme", str(e))

    def test_account_console_html(self):
        try:
            status, html = request("GET", self.url("realms/mosip/account/"))
            ok = status == 200 and "account/mosip" in html and "mosip.css" in html
            self.check(
                "account_console_theme",
                ok,
                "account/mosip + mosip.css",
                "status=%s snippet check failed" % status,
            )
        except Exception as e:
            self.fail("account_console_theme", str(e))

    def test_login_page(self):
        q = urllib.parse.urlencode(
            {
                "client_id": "account",
                "redirect_uri": "http://localhost:8180/auth/realms/mosip/account/",
                "response_type": "code",
                "scope": "openid",
            }
        )
        try:
            status, html = request(
                "GET",
                self.url("realms/mosip/protocol/openid-connect/auth?") + q,
            )
            lowered = html.lower()
            ok = status == 200 and (
                "mosip" in lowered or "mosiplogo" in lowered or "sign in" in lowered
            )
            self.check(
                "login_page",
                ok,
                "200 MOSIP login HTML",
                "status=%s" % status,
            )
        except Exception as e:
            self.fail("login_page", str(e))

    def test_clients(self, mode):
        try:
            _, clients = self.admin("realms/mosip/clients?max=200")
            n = len(clients)
            self._clients = clients
            if mode == "migrate":
                self.check(
                    "clients_count",
                    n >= MIGRATE_CLIENTS,
                    "%s" % n,
                    "expected >= %s got %s" % (MIGRATE_CLIENTS, n),
                )
            else:
                self.check("clients_present", n >= 1, "%s" % n, "no clients")
        except Exception as e:
            self._clients = []
            self.fail("clients_present", str(e))

    def _pick_confidential(self):
        by_id = {c.get("clientId"): c for c in self._clients}
        for hint in CC_CLIENT_HINTS:
            c = by_id.get(hint)
            if c and not c.get("publicClient"):
                return c
        for c in self._clients:
            if c.get("serviceAccountsEnabled") and not c.get("publicClient"):
                return c
        return None

    def test_client_credentials(self):
        client = self._pick_confidential()
        if not client:
            self.skip("client_credentials", "no confidential client with a service account")
            return
        cid = client.get("id")
        client_id = client.get("clientId")
        try:
            _, secret_body = self.admin("realms/mosip/clients/%s/client-secret" % cid)
            secret = (secret_body or {}).get("value")
            if not secret:
                self.fail("client_credentials", "empty secret for %s" % client_id)
                return
            _, body = request(
                "POST",
                self.url("realms/mosip/protocol/openid-connect/token"),
                form=True,
                data={
                    "grant_type": "client_credentials",
                    "client_id": client_id,
                    "client_secret": secret,
                },
            )
            data = json.loads(body)
            access = data.get("access_token")
            claims = jwt_payload(access)
            has_sub = bool(claims.get("sub"))
            self.check(
                "client_credentials",
                has_sub and data.get("token_type", "").lower() == "bearer",
                "client=%s token_type=bearer sub present" % client_id,
                "client=%s missing sub or bearer" % client_id,
            )
        except Exception as e:
            self.fail("client_credentials", "%s: %s" % (client_id, e))

    def test_migrate_counts(self):
        try:
            _, body = request(
                "GET",
                self.url("admin/realms/mosip/users/count?enabled=true"),
                token=self.tok,
            )
            n = int(body)
            self.check(
                "users_enabled",
                n >= MIGRATE_USERS_MIN,
                "%s" % n,
                "expected >= %s got %s" % (MIGRATE_USERS_MIN, n),
            )
        except Exception as e:
            self.fail("users_enabled", str(e))

    def test_session_state_scope(self):
        try:
            _, scopes = self.admin("realms/mosip/client-scopes")
            names = {s.get("name") for s in scopes}
            self.check(
                "session_state_scope",
                "session_state" in names,
                "client scope present",
                "scope missing (run migrate-repair)",
            )
        except Exception as e:
            self.fail("session_state_scope", str(e))

    def test_registration_profile(self):
        try:
            _, realm = self.admin("realms/mosip")
            alias = realm.get("registrationFlow") or "registration"
            _, executions = self.admin(
                "realms/mosip/authentication/flows/%s/executions"
                % urllib.parse.quote(alias, safe="")
            )
            providers = {ex.get("providerId") for ex in executions}
            self.check(
                "registration_profile_action",
                "registration-profile-action" in providers,
                "flow=%s" % alias,
                "provider missing on flow %s (got %s)" % (alias, sorted(p for p in providers if p)),
            )
        except Exception as e:
            self.fail("registration_profile_action", str(e))

    def test_smoke_user(self):
        try:
            q = urllib.parse.urlencode({"username": SMOKE_USERNAME, "exact": "true"})
            _, users = self.admin("realms/mosip/users?%s" % q)
            found = any(u.get("username") == SMOKE_USERNAME for u in users)
            self.check(
                "smoke_user",
                found,
                SMOKE_USERNAME,
                "missing (run migrate-repair)",
            )
        except Exception as e:
            self.fail("smoke_user", str(e))

    def test_init_client(self):
        ids = {c.get("clientId") for c in self._clients}
        self.check(
            "init_toolkit_client",
            "mosip-toolkit-client" in ids,
            "mosip-toolkit-client",
            "client missing after init",
        )


def main(argv):
    base = argv[1] if len(argv) > 1 else DEFAULT_BASE
    user = argv[2] if len(argv) > 2 else "admin"
    password = argv[3] if len(argv) > 3 else "admin"
    return Rig(base, user, password).run()


if __name__ == "__main__":
    sys.exit(main(sys.argv))
