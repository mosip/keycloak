#!/usr/bin/env python3
"""Import a Keycloak 16 mosip realm JSON into Keycloak 26, then apply 26 repairs.

Usage (inside the compose network or against the published port):
  python migrate.py import  http://keycloak:8080/auth/ admin admin /data/mosip-realm.json
  python migrate.py repair  http://keycloak:8080/auth/ admin admin
  python migrate.py verify  http://keycloak:8080/auth/ admin admin
  python migrate.py all     http://keycloak:8080/auth/ admin admin /data/mosip-realm.json

Does not import master. Does not print secrets, hashes, or signing keys.
"""
from __future__ import annotations

import json
import sys
import urllib.error
import urllib.parse
import urllib.request

PARTNER_ATTRS = (
    "partnerType",
    "organizationName",
    "phoneNumber",
    "address",
    "individual_id",
    "rid",
    "mobile",
)
PARTNER_TYPES = (
    "DEVICE_PROVIDER",
    "FTM_PROVIDER",
    "AUTH_PARTNER",
    "CREDENTIAL_PARTNER",
    "ABIS_PARTNER",
    "SDK_PARTNER",
)
LOCAL_FRONTEND = "http://localhost:8180/auth"
LOCAL_LOGIN_PASSWORD = "mosip1234"
SMOKE_USERNAME = "kc16-local-smoke"


class ApiError(RuntimeError):
    def __init__(self, status, body, url):
        super().__init__("HTTP %s %s: %s" % (status, url, body[:500]))
        self.status = status
        self.body = body
        self.url = url


def request(method, url, token=None, data=None, timeout=600, form=False):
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
            return resp.status, raw.decode("utf-8") if raw else ""
    except urllib.error.HTTPError as e:
        raw = e.read().decode("utf-8", errors="replace")
        raise ApiError(e.code, raw, url) from e


def token(base, user, password):
    url = base.rstrip("/") + "/realms/master/protocol/openid-connect/token"
    status, body = request(
        "POST",
        url,
        form=True,
        data={
            "grant_type": "password",
            "client_id": "admin-cli",
            "username": user,
            "password": password,
        },
        timeout=60,
    )
    if status != 200:
        raise ApiError(status, body, url)
    return json.loads(body)["access_token"]


def admin(base, tok, method, path, data=None, timeout=600):
    url = base.rstrip("/") + "/admin/" + path.lstrip("/")
    return request(method, url, token=tok, data=data, timeout=timeout)


def load_realm(path):
    with open(path, encoding="utf-8") as fh:
        realm = json.load(fh)
    if realm.get("realm") != "mosip":
        raise SystemExit("Expected realm mosip, got %s" % realm.get("realm"))
    attrs = realm.setdefault("attributes", {})
    attrs["frontendUrl"] = LOCAL_FRONTEND
    # Login is the 16 MOSIP FTL. Admin/account keep the mosip name but parent
    # keycloak.v2 / keycloak.v3 (the 16 AngularJS / PF1 consoles cannot boot on 26).
    realm["adminTheme"] = "mosip"
    realm["accountTheme"] = "mosip"
    realm["loginTheme"] = "mosip"
    realm["emailTheme"] = "mosip"
    stripped_authz = 0
    for client in realm.get("clients") or []:
        if client.pop("authorizationSettings", None) is not None:
            client["authorizationServicesEnabled"] = False
            stripped_authz += 1
    if stripped_authz:
        print("Stripped authorizationSettings from %s clients (16 used JS policies; 26 has no js provider)." % stripped_authz)
    return realm


def realm_exists(base, tok, name):
    try:
        admin(base, tok, "GET", "realms/%s" % name, timeout=60)
        return True
    except ApiError as e:
        if e.status == 404:
            return False
        raise


def import_realm(base, tok, path):
    realm = load_realm(path)
    users = list(realm.get("users") or [])
    print("Loaded mosip JSON: %s users, %s clients" % (len(users), len(realm.get("clients") or [])))
    if realm_exists(base, tok, "mosip"):
        print("Realm mosip already exists; deleting it before import")
        admin(base, tok, "DELETE", "realms/mosip", timeout=120)
    try:
        admin(base, tok, "POST", "realms", data=realm, timeout=600)
        print("Imported mosip in one POST (users included)")
        return
    except ApiError as e:
        print("Full-realm POST failed (%s). Importing realm without users, then users in batches." % e.status)
        realm_no_users = dict(realm)
        realm_no_users["users"] = []
        try:
            admin(base, tok, "POST", "realms", data=realm_no_users, timeout=600)
        except ApiError as e2:
            if e2.status == 409:
                print("Realm exists after failed full import; continuing with users")
            else:
                raise
        created = 0
        skipped = 0
        for user in users:
            try:
                admin(base, tok, "POST", "realms/mosip/users", data=user, timeout=60)
                created += 1
            except ApiError as err:
                if err.status in (409, 400):
                    skipped += 1
                else:
                    raise
            if (created + skipped) % 100 == 0:
                print("  users posted=%s skipped=%s" % (created, skipped))
        print("Users posted=%s skipped=%s" % (created, skipped))


def _scope_id(base, tok, name):
    status, body = admin(base, tok, "GET", "realms/mosip/client-scopes", timeout=60)
    for scope in json.loads(body):
        if scope.get("name") == name:
            return scope.get("id")
    return None


def ensure_session_state(base, tok):
    scope_id = _scope_id(base, tok, "session_state")
    if not scope_id:
        admin(
            base,
            tok,
            "POST",
            "realms/mosip/client-scopes",
            data={
                "name": "session_state",
                "protocol": "openid-connect",
                "attributes": {
                    "include.in.token.scope": "false",
                    "display.on.consent.screen": "false",
                },
            },
            timeout=60,
        )
        scope_id = _scope_id(base, tok, "session_state")
    mapper = {
        "name": "session_state",
        "protocol": "openid-connect",
        "protocolMapper": "oidc-session-state-mapper",
        "config": {
            "access.token.claim": "true",
            "id.token.claim": "true",
            "userinfo.token.claim": "true",
            "introspection.token.claim": "true",
        },
    }
    try:
        admin(base, tok, "POST", "realms/mosip/client-scopes/%s/protocol-mappers/models" % scope_id, data=mapper, timeout=60)
    except ApiError as e:
        if e.status != 409:
            raise
    try:
        admin(base, tok, "PUT", "realms/mosip/default-default-client-scopes/%s" % scope_id, data={}, timeout=60)
    except ApiError as e:
        if e.status not in (204, 409):
            # PUT with empty body can 204; urllib may treat 204 as success already
            if e.status != 204:
                raise
    print("session_state client scope ready")


def ensure_user_profile(base, tok):
    status, body = admin(base, tok, "GET", "realms/mosip/users/profile", timeout=60)
    profile = json.loads(body)
    names = set()
    for attr in profile.get("attributes") or []:
        if not isinstance(attr, dict) or not attr.get("name"):
            continue
        names.add(attr["name"])
        if attr["name"] in PARTNER_ATTRS:
            perms = attr.setdefault("permissions", {})
            view = list(perms.get("view") or [])
            if "admin" not in view:
                view.append("admin")
            if "user" not in view:
                view.append("user")
            perms["view"] = view
            perms["edit"] = ["admin"]
        if attr["name"] == "partnerType":
            attr.setdefault("annotations", {})["inputType"] = "select"
            attr.setdefault("validations", {})["options"] = {"options": list(PARTNER_TYPES)}
    for name in PARTNER_ATTRS:
        if name in names:
            continue
        entry = {
            "name": name,
            "displayName": "${profile.attributes.%s}" % name,
            "permissions": {"view": ["admin", "user"], "edit": ["admin"]},
            "multivalued": False,
        }
        if name == "partnerType":
            entry["annotations"] = {"inputType": "select"}
            entry["validations"] = {"options": {"options": list(PARTNER_TYPES)}}
        profile.setdefault("attributes", []).append(entry)
    profile["unmanagedAttributePolicy"] = "ENABLED"
    admin(base, tok, "PUT", "realms/mosip/users/profile", data=profile, timeout=60)
    print("user profile attributes declared")


def ensure_basic_scope(base, tok):
    status, body = admin(base, tok, "GET", "realms/mosip/client-scopes", timeout=60)
    basic_id = None
    for scope in json.loads(body):
        if scope.get("name") == "basic":
            basic_id = scope.get("id")
            break
    if not basic_id:
        print("basic client scope not present (skip)")
        return
    status, body = admin(base, tok, "GET", "realms/mosip/clients?max=200", timeout=60)
    assigned = 0
    for client in json.loads(body):
        cid = client.get("id")
        try:
            admin(base, tok, "PUT", "realms/mosip/clients/%s/default-client-scopes/%s" % (cid, basic_id), data={}, timeout=30)
            assigned += 1
        except ApiError as e:
            if e.status not in (204, 409):
                pass
    print("basic scope assigned on %s clients" % assigned)


def ensure_registration_profile(base, tok):
    copy_alias = "MOSIP Registration"
    status, body = admin(base, tok, "GET", "realms/mosip/authentication/flows", timeout=60)
    aliases = {f.get("alias") for f in json.loads(body)}
    if copy_alias not in aliases:
        try:
            admin(
                base,
                tok,
                "POST",
                "realms/mosip/authentication/flows/registration/copy",
                data={"newName": copy_alias},
                timeout=60,
            )
            print("copied built-in registration flow to %s" % copy_alias)
        except ApiError as e:
            if e.status != 409:
                raise
    encoded = urllib.parse.quote(copy_alias, safe="")
    status, body = admin(base, tok, "GET", "realms/mosip/authentication/flows/%s/executions" % encoded, timeout=60)
    executions = json.loads(body)
    for ex in executions:
        if ex.get("providerId") == "registration-profile-action" or ex.get("displayName") == "PMS Profile Validation":
            print("registration-profile-action already on %s" % copy_alias)
            break
    else:
        form_alias = None
        for ex in executions:
            if (ex.get("displayName") or "").lower() == "registration form" or ex.get("providerId") == "registration-page-form":
                form_alias = ex.get("displayName") or "registration form"
                break
        if not form_alias:
            form_alias = copy_alias
        try:
            admin(
                base,
                tok,
                "POST",
                "realms/mosip/authentication/flows/%s/executions/execution" % urllib.parse.quote(form_alias, safe=""),
                data={"provider": "registration-profile-action"},
                timeout=60,
            )
        except ApiError as e:
            if "built in" in e.body:
                admin(
                    base,
                    tok,
                    "POST",
                    "realms/mosip/authentication/flows/%s/executions/execution" % encoded,
                    data={"provider": "registration-profile-action"},
                    timeout=60,
                )
            else:
                raise
        print("added registration-profile-action")
    status, body = admin(base, tok, "GET", "realms/mosip", timeout=60)
    realm = json.loads(body)
    realm["registrationFlow"] = copy_alias
    admin(base, tok, "PUT", "realms/mosip", data=realm, timeout=60)
    print("realm registrationFlow=%s" % copy_alias)


def ensure_smoke_user(base, tok):
    q = urllib.parse.urlencode({"username": SMOKE_USERNAME, "exact": "true"})
    status, body = admin(base, tok, "GET", "realms/mosip/users?%s" % q, timeout=60)
    found = json.loads(body)
    if found:
        uid = found[0]["id"]
    else:
        admin(
            base,
            tok,
            "POST",
            "realms/mosip/users",
            data={
                "username": SMOKE_USERNAME,
                "enabled": True,
                "emailVerified": True,
                "email": "kc16-local-smoke@localhost",
                "firstName": "KC16",
                "lastName": "Smoke",
            },
            timeout=60,
        )
        status, body = admin(base, tok, "GET", "realms/mosip/users?%s" % q, timeout=60)
        uid = json.loads(body)[0]["id"]
    admin(
        base,
        tok,
        "PUT",
        "realms/mosip/users/%s/reset-password" % uid,
        data={"type": "password", "value": LOCAL_LOGIN_PASSWORD, "temporary": False},
        timeout=60,
    )
    print("smoke user %s password set (local only)" % SMOKE_USERNAME)


def ensure_themes(base, tok):
    status, body = admin(base, tok, "GET", "realms/mosip", timeout=60)
    realm = json.loads(body)
    realm["adminTheme"] = "mosip"
    realm["accountTheme"] = "mosip"
    realm["loginTheme"] = "mosip"
    realm["emailTheme"] = "mosip"
    attrs = realm.setdefault("attributes", {})
    attrs["frontendUrl"] = LOCAL_FRONTEND
    admin(base, tok, "PUT", "realms/mosip", data=realm, timeout=60)
    print("themes login/account/admin/email=mosip")


def repair(base, tok):
    ensure_themes(base, tok)
    ensure_user_profile(base, tok)
    ensure_session_state(base, tok)
    ensure_basic_scope(base, tok)
    ensure_registration_profile(base, tok)
    ensure_smoke_user(base, tok)


def verify(base, tok):
    status, body = admin(base, tok, "GET", "realms/mosip", timeout=60)
    realm = json.loads(body)
    print("realm=%s loginTheme=%s accountTheme=%s adminTheme=%s" % (
        realm.get("realm"), realm.get("loginTheme"), realm.get("accountTheme"), realm.get("adminTheme")))
    print("frontendUrl=%s" % (realm.get("attributes") or {}).get("frontendUrl"))
    status, body = admin(base, tok, "GET", "realms/mosip/users?max=1", timeout=60)
    # count via search
    status, body = admin(base, tok, "GET", "realms/mosip/users/count", timeout=60)
    print("users=%s" % body)
    status, body = admin(base, tok, "GET", "realms/mosip/clients?max=200", timeout=60)
    clients = json.loads(body)
    print("clients=%s" % len(clients))
    flow_alias = realm.get("registrationFlow") or "registration"
    try:
        status, body = admin(
            base, tok, "GET",
            "realms/mosip/authentication/flows/%s/executions" % urllib.parse.quote(flow_alias, safe=""),
            timeout=60,
        )
        providers = sorted({ex.get("providerId") or ex.get("displayName") for ex in json.loads(body)})
        print("registrationFlow=%s providers=%s" % (flow_alias, providers))
    except ApiError as e:
        print("registrationFlow=%s executions lookup failed: %s" % (flow_alias, e.status))
    disc_status, disc = request("GET", base.rstrip("/") + "/realms/mosip/.well-known/openid-configuration", timeout=30)
    conf = json.loads(disc)
    for key in ("issuer", "authorization_endpoint", "token_endpoint", "userinfo_endpoint", "jwks_uri", "end_session_endpoint"):
        print("%s=%s" % (key, conf.get(key)))
        if "/auth/" not in (conf.get(key) or ""):
            print("WARN: %s does not contain /auth/" % key)
    account_login = (
        conf.get("authorization_endpoint")
        + "?client_id=account&redirect_uri="
        + urllib.parse.quote(LOCAL_FRONTEND + "/realms/mosip/account/", safe="")
        + "&response_type=code&scope=openid"
    )
    print("account-login=%s" % account_login)
    # password grant against public account often fails; use direct-access if enabled.
    # Always try the token endpoint with password grant on admin-cli is master-only.
    # Direct grant on mosip public client account is usually off. Browser login is the check.
    print("browser-smoke-user=%s" % SMOKE_USERNAME)
    print("browser-smoke-password is the local placeholder (not an imported 16 password)")
    print("admin-console=%s/admin/" % LOCAL_FRONTEND)
    print("mosip-console=%s/admin/mosip/console/" % LOCAL_FRONTEND)
    print("account-page=%s/realms/mosip/account/" % LOCAL_FRONTEND)


def main(argv):
    if len(argv) < 5:
        print(__doc__)
        return 2
    cmd, base, user, password = argv[1], argv[2], argv[3], argv[4]
    tok = token(base, user, password)
    if cmd == "import":
        import_realm(base, tok, argv[5])
    elif cmd == "repair":
        repair(base, tok)
    elif cmd == "verify":
        verify(base, tok)
    elif cmd == "all":
        import_realm(base, tok, argv[5])
        tok = token(base, user, password)
        repair(base, tok)
        tok = token(base, user, password)
        verify(base, tok)
    else:
        raise SystemExit("unknown command %s" % cmd)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
