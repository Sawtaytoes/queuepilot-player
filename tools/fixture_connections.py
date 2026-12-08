"""How the fixture server ends its connections, and a server that closes a kept connection.

The fixture answers as HTTP/1.0 and closes each connection after one answer. Android's HTTP
client (the platform's OkHttp) still pools an HTTP/1.0 connection unless the answer says
`Connection: close`. Its next request then goes into a socket that this server already closed,
and on a busy emulator the close can arrive too late for the client's health check: the app
reports `unexpected end of stream`. So every answer says `Connection: close`.

POST /_close_kept_session arms the case a real server's keep-alive timeout makes. Answers keep
their connection open, and the next queue start (POST /api/native/sessions or
/api/native/remote-starts) that arrives on a connection that already carried an answer is read
and closed with no answer, as if the server's idle timeout ended the connection as the request
arrived. The client then sends it again on another connection. Only one start is closed;
GET /_kept_drops lists it. /_online disarms the switch.
"""
import threading

kept = {'is_armed': False, 'drops': []}
lock = threading.Lock()


def arm():
    with lock:
        kept['is_armed'] = True


def disarm(forget=False):
    with lock:
        kept['is_armed'] = False
        if forget:
            kept['drops'].clear()


def drops():
    with lock:
        return list(kept['drops'])


class Connections:
    """A mixin for BaseHTTPRequestHandler; one handler serves one connection."""

    def setup(self):
        super().setup()
        self.answered = 0

    def end_headers(self):
        # An answer that already names its connection (send_error's `Connection: close`, also for a
        # request that could not be parsed) keeps that choice.
        if not any(line.lower().startswith(b'connection:') for line in getattr(self, '_headers_buffer', [])):
            headers = getattr(self, 'headers', None)
            asks_close = headers is not None and headers.get('Connection', '').lower() == 'close'
            with lock:
                keeps = kept['is_armed'] and not asks_close
            # send_header sets close_connection to match, so the handler reads the next request
            # on this connection only when the answer said keep-alive.
            self.send_header('Connection', 'keep-alive' if keeps else 'close')
        self.answered += 1
        super().end_headers()

    def drops_kept(self, path):
        """True when this queue start is the one the armed server closes with no answer. The
        caller has read the request's body, so the close sends FIN, not a reset."""
        with lock:
            if not (kept['is_armed'] and self.answered):
                return False
            kept['is_armed'] = False
            kept['drops'].append({'path': path, 'answeredOnConnection': self.answered})
        self.close_connection = True
        return True
