#!/usr/bin/env python3
"""Contract smoke test for an isolated, disposable local Sky Take-Out instance."""
import argparse
import http.client
import json
import os
from urllib.parse import urlsplit


def check(condition, step):
    if not condition:
        raise SystemExit("FAIL: " + step)


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--base-url", required=True)
    p.add_argument("--allow-test-writes", action="store_true",
                   help="confirm this app uses a disposable test DB and Redis")
    args = p.parse_args()
    endpoint = urlsplit(args.base_url)
    check(endpoint.scheme == "http" and endpoint.hostname in {"127.0.0.1", "::1"}
          and endpoint.port and not endpoint.username and not endpoint.password
          and endpoint.path in {"", "/"} and not endpoint.query and not endpoint.fragment,
          "expected an explicit loopback HTTP port")
    check(args.allow_test_writes, "this script mutates Redis; explicitly allow writes to a disposable instance")
    username = os.environ.get("SKY_SMOKE_EMPLOYEE_USERNAME")
    password = os.environ.get("SKY_SMOKE_EMPLOYEE_PASSWORD")
    check(username and password, "set isolated employee fixture credentials via environment variables")

    def call(method, path, data=None, token=None):
        headers = {}
        if data is not None:
            headers["Content-Type"] = "application/json"
        if token:
            headers["token"] = token
        conn = http.client.HTTPConnection(endpoint.hostname, endpoint.port, timeout=8)
        try:
            conn.request(method, path, json.dumps(data) if data is not None else None, headers)
            response = conn.getresponse()
            raw = response.read()
            print(f"{method} {path} -> HTTP {response.status}")
            try:
                parsed = json.loads(raw)
            except (ValueError, UnicodeError):
                parsed = {}
            return response.status, parsed if isinstance(parsed, dict) else {}
        finally:
            conn.close()

    status, login = call("POST", "/admin/employee/login", {"username": username, "password": password})
    token = (login.get("data") or {}).get("token")
    check(status == 200 and login.get("code") == 1 and token, "test employee login")
    status, categories = call("GET", "/admin/category/page?page=1&pageSize=2", token=token)
    page = categories.get("data") or {}
    check(status == 200 and categories.get("code") == 1 and len(page.get("records") or []) == 2,
          "seeded category page")
    check(call("PUT", "/admin/shop/1")[0] == 401, "unauthenticated admin write rejected")
    for value in (1, 0):
        status, written = call("PUT", f"/admin/shop/{value}", token=token)
        check(status == 200 and written.get("code") == 1, f"set shop status {value}")
        status, read = call("GET", "/user/shop/status")
        check(status == 200 and read.get("code") == 1 and read.get("data") == value,
              f"read shop status {value}")
    print("PASS: employee login, category page, admin auth, shop state 1→0")


if __name__ == "__main__":
    main()
