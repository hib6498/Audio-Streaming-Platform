#!/usr/bin/env python3
"""Records how the running HTTP API behaves, and compares a later run against that record.

    python3 baseline.py record     writes baseline.json
    python3 baseline.py compare    exits 1 and lists every difference

Needs the whole stack running (both services, the worker and storage) on a development database:
it registers two users that it cannot delete. AUTH_URL, AUDIO_URL and ORIGIN override the defaults.
"""
import base64, io, json, os, re, secrets, struct, sys, time, urllib.error, urllib.parse, urllib.request
import wave, zlib

AUTH = os.environ.get("AUTH_URL", "http://localhost:8080/api/v1")
AUDIO = os.environ.get("AUDIO_URL", "http://localhost:8090/api/v1")
ORIGIN = os.environ.get("ORIGIN", "http://localhost:5173")
FILE = os.path.join(os.path.dirname(os.path.abspath(__file__)), "baseline.json")
RUN = secrets.token_hex(4)

# Values under these keys are part of the contract, so they are kept and not reduced to a type.
EXACT_KEYS = {"code", "status", "trackStatus", "method", "title", "detail", "message", "type", "field"}
HEADERS = ("content-type", "cache-control", "www-authenticate", "access-control-allow-origin",
           "access-control-allow-credentials", "access-control-allow-methods", "location", "etag")
TIMESTAMP = re.compile(r"^\d{4}-\d\d-\d\dT\d\d:\d\d(:\d\d(\.\d+)?)?(Z|[+-]\d\d:\d\d)$")

results = {}


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


opener = urllib.request.build_opener(NoRedirect)


def send(method, url, body=None, headers=None):
    request = urllib.request.Request(url, data=body, method=method, headers=headers or {})
    try:
        with opener.open(request, timeout=30) as response:
            return response.status, response.headers, response.read()
    except urllib.error.HTTPError as error:
        return error.code, error.headers, error.read()


def numbers_out(text):
    return re.sub(r"\d+", "{n}", text.replace(RUN, "{run}"))


def url_shape(value):
    parts = urllib.parse.urlsplit(value)
    keys = sorted(k for k, _ in urllib.parse.parse_qsl(parts.query, keep_blank_values=True))
    start = "url:" if parts.scheme else "path:"
    return start + numbers_out(parts.path) + ("?" + "&".join(keys) if keys else "")


def shape(value, key=None):
    if isinstance(value, dict):
        return {k: shape(v, k) for k, v in sorted(value.items())}
    if isinstance(value, list):
        # Order and length depend on the data; only the distinct element shapes matter.
        distinct = {json.dumps(shape(v, key), sort_keys=True) for v in value}
        return [json.loads(s) for s in sorted(distinct)]
    if value is None:
        return "null"
    if isinstance(value, bool):
        return "bool"
    if isinstance(value, (int, float)):
        if key == "status":
            return value
        return "int" if isinstance(value, int) else "float"
    if TIMESTAMP.match(value):
        return "timestamp(Z)" if value.endswith("Z") else "timestamp(offset)"
    if value.count(".") == 2 and value.startswith("eyJ"):
        header, claims = (json.loads(base64.urlsafe_b64decode(p + "==")) for p in value.split(".")[:2])
        return {"jwt-alg": header.get("alg"), "jwt-claims": sorted(claims)}
    if value.startswith(("http://", "https://", "/")):
        return url_shape(value)
    if key in EXACT_KEYS:
        return numbers_out(value)
    return "string" if value else "empty-string"


def header_shape(headers):
    found = {}
    for name in HEADERS:
        value = headers.get(name)
        if value is None:
            continue
        if name == "location":
            found[name] = url_shape(value)
        elif name == "etag":
            found[name] = "present"
        else:
            found[name] = value
    cookies = []
    for cookie in headers.get_all("set-cookie") or []:
        first, *attributes = [p.strip() for p in cookie.split(";")]
        kept = sorted(a for a in attributes if not a.lower().startswith("expires="))
        cookies.append([first.split("=")[0], "set" if first.split("=", 1)[1] else "cleared", *kept])
    if cookies:
        found["set-cookie"] = cookies
    return found


def call(name, method, url, json_body=None, token=None, headers=None, body=None):
    headers = {"Origin": ORIGIN, **(headers or {})}
    if token:
        headers["Authorization"] = "Bearer " + token
    if json_body is not None:
        body = json.dumps(json_body).encode()
        headers["Content-Type"] = "application/json"
    status, response_headers, raw = send(method, url, body, headers)
    try:
        data = json.loads(raw) if raw else None
        recorded = shape(data) if raw else "empty"
    except (ValueError, UnicodeDecodeError):
        data, recorded = None, "not-json"
    if name:
        results[name] = {"status": status, "headers": header_shape(response_headers), "body": recorded}
        print(f"{status}  {name}")
    return status, response_headers, data


def require(condition, message):
    if not condition:
        sys.exit("STOPPED: " + message)


def wait_for(what, probe, seconds=90):
    for _ in range(seconds):
        value = probe()
        if value:
            return value
        time.sleep(1)
    sys.exit(f"STOPPED: gave up waiting for {what}")


def wav_bytes():
    buffer = io.BytesIO()
    with wave.open(buffer, "wb") as out:
        out.setnchannels(1)
        out.setsampwidth(2)
        out.setframerate(8000)
        out.writeframes(b"".join(struct.pack("<h", (i % 40) * 500 - 10000) for i in range(16000)))
    return buffer.getvalue()


def png_bytes():
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    header = struct.pack(">IIBBBBB", 8, 8, 8, 2, 0, 0, 0)
    pixels = zlib.compress((b"\x00" + b"\x20\x80\xc0" * 8) * 8)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", pixels) + chunk(b"IEND", b"")


def multipart(data):
    boundary = "baseline" + RUN
    body = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.png\"\r\n"
            "Content-Type: image/png\r\n\r\n").encode() + data + f"\r\n--{boundary}--\r\n".encode()
    return body, {"Content-Type": "multipart/form-data; boundary=" + boundary}


def register(label, name):
    user = {"username": f"bl{label}{RUN}", "email": f"bl{label}{RUN}@example.com",
            "password": "baseline-pass-1", "displayName": f"Baseline {label} {RUN}"}
    status, _, data = call(name, "POST", AUTH + "/auth/register", user)
    require(status < 300, f"registration failed with {status}: {data}")
    return user, data["userId"]


def login(user, name=None):
    credentials = {"username": user["username"], "password": user["password"]}
    status, headers, data = call(name, "POST", AUTH + "/auth/login", credentials)
    require(status < 300, f"login failed with {status}")
    # The cookie is marked Secure, so a cookie jar would not send it back over plain http.
    cookie = "; ".join(c.split(";")[0] for c in headers.get_all("set-cookie") or [])
    return data["accessToken"], cookie


def auth_checks():
    a, a_id = register("a", "register")
    b, b_id = register("b", None)
    call("register: name taken", "POST", AUTH + "/auth/register", a)
    call("register: invalid", "POST", AUTH + "/auth/register",
         {"username": "x", "email": "no", "password": "1", "displayName": ""})
    call("register: broken json", "POST", AUTH + "/auth/register", body=b"{",
         headers={"Content-Type": "application/json"})
    call("login: wrong password", "POST", AUTH + "/auth/login",
         {"username": a["username"], "password": "not-the-password"})
    call("login: nothing given", "POST", AUTH + "/auth/login", {})
    token, cookie = login(a, "login")
    other, _ = login(b)
    call("refresh: no cookie", "POST", AUTH + "/auth/refresh")
    status, headers, _ = call("refresh", "POST", AUTH + "/auth/refresh", headers={"Cookie": cookie})
    require(status < 300, f"refresh failed with {status}")
    cookie = "; ".join(c.split(";")[0] for c in headers.get_all("set-cookie") or []) or cookie
    call("me", "GET", AUTH + "/users/me", token=token)
    call("me: no token", "GET", AUTH + "/users/me")
    call("me: bad token", "GET", AUTH + "/users/me", token="not.a.token")
    call("patch me", "PATCH", AUTH + "/users/me", {"description": "hello"}, token)
    call("patch me: clear", "PATCH", AUTH + "/users/me", {"description": None}, token)
    call("patch me: nothing", "PATCH", AUTH + "/users/me", {}, token)
    call("public user", "GET", f"{AUTH}/users/{a_id}")
    call("public user: unknown", "GET", AUTH + "/users/999999999")
    body, content = multipart(png_bytes())
    call("avatar upload", "PUT", AUTH + "/users/me/avatar", token=token, body=body, headers=content)
    call("internal: no token", "GET", AUTH + "/internal/users")
    call("cors preflight", "OPTIONS", AUTH + "/users/me",
         headers={"Access-Control-Request-Method": "PATCH",
                  "Access-Control-Request-Headers": "authorization,content-type"})
    return token, other, cookie, a_id, b_id


def audio_checks(token, other, a_id, b_id):
    def replicated():
        url = f"{AUDIO}/search/users?q=@blb{RUN}"
        status, _, data = call(None, "GET", url, token=token)
        return status == 200 and data

    wait_for("the new user to reach audio_service", replicated, 30)
    call("search users", "GET", f"{AUDIO}/search/users?q=@blb{RUN}", token=token)
    call("search users: no token", "GET", AUDIO + "/search/users?q=ab")
    call("search: too short", "GET", AUDIO + "/search/tracks?q=a")
    call("page size too large", "GET", AUDIO + "/tracks?size=100000")
    call("track: unknown", "GET", AUDIO + "/tracks/999999999")
    call("my tracks: no token", "GET", AUDIO + "/me/tracks")
    call("upload: no token", "POST", AUDIO + "/uploads", {})
    call("upload: invalid", "POST", AUDIO + "/uploads",
         {"title": "", "contentType": "text/plain", "sizeBytes": 0}, token)

    audio = wav_bytes()
    status, _, upload = call("upload: create", "POST", AUDIO + "/uploads",
                             {"title": "Baseline " + RUN, "contentType": "audio/wav",
                              "sizeBytes": len(audio)}, token)
    require(status < 300, f"creating an upload failed with {status}: {upload}")
    status, _, _ = send(upload["method"], upload["uploadUrl"], audio, upload["headers"])
    require(status < 300, f"storage refused the upload with {status}")
    upload_url = f"{AUDIO}/uploads/{upload['uploadId']}"
    call("upload: complete", "POST", upload_url + "/complete", token=token)
    track_url = f"{AUDIO}/tracks/{upload['trackId']}"

    def ready():
        _, _, data = call(None, "GET", upload_url, token=token)
        require(data.get("trackStatus") != "FAILED", "transcoding failed")
        return data.get("trackStatus") == "READY"

    wait_for("transcoding", ready)
    call("upload: status", "GET", upload_url, token=token)
    call("track", "GET", track_url)
    _, _, stream = call("stream url", "GET", track_url + "/stream-url")
    status, _, _ = send("GET", stream["url"], headers={"Range": "bytes=0-99"})
    results["stream file"] = {"status": status}

    body, content = multipart(png_bytes())
    call("artwork upload", "PUT", track_url + "/artwork", token=token, body=body, headers=content)
    _, headers, _ = call("artwork", "GET", track_url + "/artwork")
    if headers.get("etag"):
        call("artwork: not modified", "GET", track_url + "/artwork",
             headers={"If-None-Match": headers["etag"]})
    call("patch track", "PATCH", track_url, {"featuredArtistIds": [b_id]}, token)
    call("patch track: null title", "PATCH", track_url, {"title": None}, token)
    call("patch track: not owner", "PATCH", track_url, {"title": "x"}, other)
    call("my tracks", "GET", AUDIO + "/me/tracks", token=token)
    call("artist tracks", "GET", f"{AUDIO}/users/{a_id}/tracks")
    call("artists", "GET", AUDIO + "/artists?size=1")
    call("search suggest", "GET", f"{AUDIO}/search/suggest?q={RUN}")
    call("search tracks", "GET", f"{AUDIO}/search/tracks?q={RUN}")
    call("search artists", "GET", f"{AUDIO}/search/artists?q={RUN}")

    status, _, playlist = call("playlist: create", "POST", AUDIO + "/playlists",
                               {"title": "Baseline " + RUN, "description": None}, token)
    require(status < 300, f"creating a playlist failed with {status}")
    url = f"{AUDIO}/playlists/{playlist['playlistId']}"
    member = f"{url}/tracks/{upload['trackId']}"
    call("playlist: add track", "PUT", member, token=token)
    call("playlist", "GET", url)
    call("playlist: tracks", "GET", url + "/tracks")
    call("playlists of user", "GET", f"{AUDIO}/users/{a_id}/playlists")
    call("playlist: patch", "PATCH", url, {"description": "about"}, token)
    call("playlist: not owner", "DELETE", url, token=other)
    call("playlist: remove track", "DELETE", member, token=token)
    call("playlist: delete", "DELETE", url, token=token)
    call("track: delete", "DELETE", track_url, token=token)
    call("track: after delete", "GET", track_url)


def differences(old, new, where=""):
    if isinstance(old, dict) and isinstance(new, dict):
        for key in sorted(old.keys() | new.keys()):
            here = f"{where} > {key}" if where else key
            if key not in new:
                yield f"{here}: missing now (was {json.dumps(old[key])})"
            elif key not in old:
                yield f"{here}: new {json.dumps(new[key])}"
            else:
                yield from differences(old[key], new[key], here)
    elif old != new:
        yield f"{where}: {json.dumps(old)} -> {json.dumps(new)}"


def main():
    mode = sys.argv[1] if len(sys.argv) == 2 else ""
    require(mode in ("record", "compare"), "usage: baseline.py record|compare")
    token, other, cookie, a_id, b_id = auth_checks()
    audio_checks(token, other, a_id, b_id)
    call("logout", "POST", AUTH + "/auth/logout", headers={"Cookie": cookie})
    call("refresh: after logout", "POST", AUTH + "/auth/refresh", headers={"Cookie": cookie})

    broken = [n for n, r in results.items() if r["status"] >= 500]
    require(not broken, "server errors, so there is nothing sound to record: " + ", ".join(broken))
    if mode == "record":
        with open(FILE, "w") as out:
            json.dump(results, out, indent=1, sort_keys=True)
            out.write("\n")
        print(f"Recorded {len(results)} responses in {FILE}")
        return
    with open(FILE) as recorded:
        found = list(differences(json.load(recorded), results))
    print("\n".join(found) or f"All {len(results)} responses match.")
    sys.exit(1 if found else 0)


if __name__ == "__main__":
    main()
