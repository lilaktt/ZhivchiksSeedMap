import json
import os
import re
import sqlite3
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

DB_PATH = os.environ.get("DB_PATH", "/data/visited.db")
TOKEN = os.environ.get("SYNC_TOKEN", "")
PORT = int(os.environ.get("PORT", "8790"))
MAX_BODY = 64 * 1024
MAX_ITEMS_PER_POST = 500
MAX_ROWS_PER_WORLD = 100_000
RATE_PER_MINUTE = 120

WORLD_RE = re.compile(r"^[\w.:\-|@\[\]]{1,200}$")
DIM_RE = re.compile(r"^[a-z0-9_.\-]+:[a-z0-9_./\-]+$")
TEXT_RE = re.compile(r"^[\w.\-:]{0,64}$")

_db_lock = threading.Lock()
_db = sqlite3.connect(DB_PATH, check_same_thread=False)
_db.execute("PRAGMA journal_mode=WAL")
_db.execute(
    """CREATE TABLE IF NOT EXISTS visited (
        world TEXT NOT NULL, dim TEXT NOT NULL, x INTEGER NOT NULL, z INTEGER NOT NULL,
        cat TEXT NOT NULL, by TEXT NOT NULL, t INTEGER NOT NULL,
        PRIMARY KEY (world, dim, x, z))"""
)
_db.execute("CREATE INDEX IF NOT EXISTS visited_world_t ON visited(world, t)")
_db.commit()

_rate = {}
_rate_lock = threading.Lock()


def now_ms():
    return int(time.time() * 1000)


def rate_ok(ip):
    minute = int(time.time() // 60)
    with _rate_lock:
        if len(_rate) > 10_000:
            _rate.clear()
        key = (ip, minute)
        _rate[key] = _rate.get(key, 0) + 1
        return _rate[key] <= RATE_PER_MINUTE


class Handler(BaseHTTPRequestHandler):
    server_version = "ZhivchikSeedMapSync/1.0"

    def log_message(self, fmt, *args):
        pass

    def _send(self, code, payload):
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _client_ip(self):
        return self.headers.get("X-Real-IP") or self.client_address[0]

    def _guard(self):
        if not rate_ok(self._client_ip()):
            self._send(429, {"error": "rate limit"})
            return False
        if not TOKEN or self.headers.get("X-Zhivchik-Token") != TOKEN:
            self._send(401, {"error": "unauthorized"})
            return False
        return True

    def do_GET(self):
        url = urlparse(self.path)
        if url.path == "/health":
            self._send(200, {"ok": True})
            return
        if url.path != "/api/visited":
            self._send(404, {"error": "not found"})
            return
        if not self._guard():
            return
        q = parse_qs(url.query)
        world = (q.get("world") or [""])[0]
        try:
            since = int((q.get("since") or ["0"])[0])
        except ValueError:
            since = 0
        if not WORLD_RE.match(world):
            self._send(400, {"error": "bad world"})
            return
        ts = now_ms()
        with _db_lock:
            rows = _db.execute(
                "SELECT dim, x, z, cat, by, t FROM visited WHERE world=? AND t>? ORDER BY t LIMIT 20000",
                (world, since),
            ).fetchall()
        items = [{"dim": r[0], "x": r[1], "z": r[2], "cat": r[3], "by": r[4], "t": r[5]} for r in rows]
        self._send(200, {"now": rows[-1][5] if len(rows) == 20000 else ts, "items": items})

    def do_POST(self):
        url = urlparse(self.path)
        if url.path != "/api/visited":
            self._send(404, {"error": "not found"})
            return
        if not self._guard():
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            length = 0
        if length <= 0 or length > MAX_BODY:
            self._send(413, {"error": "bad length"})
            return
        try:
            data = json.loads(self.rfile.read(length).decode("utf-8"))
            world = data["world"]
            items = data["items"]
        except Exception:
            self._send(400, {"error": "bad json"})
            return
        if not isinstance(world, str) or not WORLD_RE.match(world) or not isinstance(items, list) or len(items) > MAX_ITEMS_PER_POST:
            self._send(400, {"error": "bad request"})
            return
        rows = []
        ts = now_ms()
        for it in items:
            try:
                dim, x, z = it["dim"], int(it["x"]), int(it["z"])
                cat, by = str(it.get("cat", ""))[:64], str(it.get("by", ""))[:32]
            except Exception:
                continue
            if not isinstance(dim, str) or not DIM_RE.match(dim) or not TEXT_RE.match(cat) or not TEXT_RE.match(by):
                continue
            if abs(x) > 30_000_000 or abs(z) > 30_000_000:
                continue
            rows.append((world, dim, x, z, cat, by, ts))
        added = 0
        with _db_lock:
            count = _db.execute("SELECT COUNT(*) FROM visited WHERE world=?", (world,)).fetchone()[0]
            if count + len(rows) > MAX_ROWS_PER_WORLD:
                self._send(507, {"error": "world full"})
                return
            for r in rows:
                cur = _db.execute(
                    "INSERT INTO visited VALUES (?,?,?,?,?,?,?) ON CONFLICT(world, dim, x, z) DO UPDATE SET "
                    "cat=excluded.cat, by=excluded.by, t=excluded.t "
                    "WHERE excluded.cat LIKE 'looted%' AND visited.cat NOT LIKE 'looted%'", r)
                added += cur.rowcount
            _db.commit()
        self._send(200, {"ok": True, "added": added})


def main():
    if not TOKEN:
        raise SystemExit("SYNC_TOKEN is not set")
    srv = ThreadingHTTPServer(("0.0.0.0", PORT), Handler)
    srv.daemon_threads = True
    print(f"Zhivchik SeedMap sync listening on :{PORT}", flush=True)
    srv.serve_forever()


if __name__ == "__main__":
    main()
