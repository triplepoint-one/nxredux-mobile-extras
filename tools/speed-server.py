#!/usr/bin/env python3
"""A home server for Speed, so that it can measure the Wi-Fi and leave the internet out of it.

    python3 tools/speed-server.py [port]

Run it on a computer in the same network as the console, then tell Speed where it is:

    tools/install.sh --speed-server http://ADDRESS-OF-THE-COMPUTER:8080

or write the line  server=http://ADDRESS-OF-THE-COMPUTER:8080  into
Android/data/com.nxextras/files/Speed/speed.txt on the console. Then pick "Home server" in Speed.

GET /down?bytes=N  sends N zeros (at most 1 GB). POST /up  takes whatever comes and forgets it. GET /  says "speed".
It needs Python 3 and nothing else, and it stores nothing. It answers every device in the network for as long as it
runs, so stop it with Ctrl+C when you're done.
"""
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

CHUNK = bytes(65536)


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def do_GET(self):
        u = urlparse(self.path)
        if u.path == "/down":
            n = min(int(parse_qs(u.query).get("bytes", ["100000000"])[0]), 1 << 30)
            self.send_response(200)
            self.send_header("Content-Type", "application/octet-stream")
            self.send_header("Content-Length", str(n))
            self.end_headers()
            try:
                while n > 0:
                    k = min(n, len(CHUNK)); self.wfile.write(CHUNK[:k]); n -= k
            except (BrokenPipeError, ConnectionResetError):
                pass
        else:
            self.reply(b"speed\n")

    def do_POST(self):
        n = int(self.headers.get("Content-Length", 0))
        try:
            while n > 0:
                got = self.rfile.read(min(n, 65536))
                if not got:
                    break
                n -= len(got)
        except (ConnectionResetError, TimeoutError):
            return
        self.reply(b"ok\n")

    def reply(self, body):
        self.send_response(200)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, fmt, *args):
        pass


port = int(sys.argv[1]) if len(sys.argv) > 1 else 8080
print(f"Speed's home server is running on port {port}. Ctrl+C stops it.")
try:
    ThreadingHTTPServer(("0.0.0.0", port), Handler).serve_forever()
except KeyboardInterrupt:
    print()
