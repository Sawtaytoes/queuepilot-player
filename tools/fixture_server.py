#!/usr/bin/env python3
"""Local Plex-shaped fixture. All identities and tokens are invented.

Each route group has its own module, and every switch lives in fixture_state.py.
"""

from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse

import fixture_account_routes
import fixture_connections
import fixture_controls
import fixture_playback_routes
import fixture_plex_routes
import fixture_queue_routes
import fixture_session_routes


class Handler(fixture_connections.Connections, BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def respond(self, data, mime="application/xml", code=200):
        if isinstance(data, str):
            data = data.encode()
        self.send_response(code)
        self.send_header("Content-Type", mime)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_POST(self):
        path = urlparse(self.path).path
        # Read first, so a kept connection's next request never starts inside this one's body.
        body = self.rfile.read(int(self.headers.get("Content-Length", "0"))).decode()
        if fixture_controls.post(self, path):
            return
        if path.startswith("/api/native/") and fixture_session_routes.post(self, path, body):
            return
        if fixture_account_routes.post(self, path, body):
            return
        self.respond("missing", code=404)

    def do_GET(self):
        parsed = urlparse(self.path)
        path = parsed.path
        if fixture_controls.get(self, path):
            return
        if fixture_queue_routes.get(self, path, parsed):
            return
        if fixture_account_routes.get(self, path):
            return
        if fixture_plex_routes.admit(self, path, parsed):
            return
        if fixture_plex_routes.get(self, path, parsed):
            return
        if fixture_playback_routes.get(self, path, parsed):
            return
        self.respond("missing", code=404)

    do_PUT = fixture_playback_routes.put


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", 9010), Handler).serve_forever()
