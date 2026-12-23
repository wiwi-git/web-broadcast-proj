"""edge/test/run.sh가 쓰는 가짜 원본. 받은 요청 헤더를 기록하고, Spring처럼 no-store·Set-Cookie·Vary를 붙인다."""
import gzip
import json
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

hits = []


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        if self.path == "/__hits":
            body = json.dumps(hits).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        hits.append({"path": self.path, "cookie": self.headers.get("Cookie"),
                     "authorization": self.headers.get("Authorization"), "origin": self.headers.get("Origin"),
                     "accept_encoding": self.headers.get("Accept-Encoding")})
        if "missing" in self.path or self.path.startswith("/api/broadcasts/00000000"):
            status, payload = 404, {"detail": "방송을 찾을 수 없습니다."}
        else:
            status, payload = 200, {"path": self.path, "n": len(hits), "pad": "x" * 2000}
        raw = json.dumps(payload).encode()
        gz = "gzip" in (self.headers.get("Accept-Encoding") or "")
        body = gzip.compress(raw) if gz else raw
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        if gz:
            self.send_header("Content-Encoding", "gzip")
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-cache, no-store, max-age=0, must-revalidate")
        self.send_header("Vary", "Origin, Access-Control-Request-Method")
        self.send_header("Set-Cookie", "XSRF-TOKEN=secret; Path=/")
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, *args):
        pass


ThreadingHTTPServer(("0.0.0.0", int(sys.argv[1])), Handler).serve_forever()
