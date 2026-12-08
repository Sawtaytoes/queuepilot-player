#!/usr/bin/env python3
"""Tests how fixture_server.py ends its connections (fixture_connections.py); needs no emulator.

Run: python3 tools/fixture_connections_test.py
"""
import json
import socket
import sys
import threading
import unittest
from http.server import ThreadingHTTPServer
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import fixture_server  # noqa: E402

START = json.dumps({'setId': 'ada-watch', 'ticket': '00000000-0000-4000-8000-000000000001'}).encode()


def request(connection, method, path, body=b'', headers=''):
    connection.sendall((f'{method} {path} HTTP/1.1\r\nHost: fixture\r\n{headers}'
                        f'Content-Length: {len(body)}\r\n\r\n').encode() + body)


def answer(connection):
    """(status, headers, body) of one answer, or None when the server closed with no answer."""
    data = b''
    while b'\r\n\r\n' not in data:
        chunk = connection.recv(65536)
        if not chunk:
            assert not data, ('A partial answer', data)
            return None
        data += chunk
    head, body = data.split(b'\r\n\r\n', 1)
    lines = head.decode().split('\r\n')
    headers = {name.lower(): value.strip() for name, value in (line.split(':', 1) for line in lines[1:])}
    while len(body) < int(headers.get('content-length', '0')):
        body += connection.recv(65536)
    return int(lines[0].split()[1]), headers, body


def is_closed(connection):
    return connection.recv(1) == b''


class ConnectionsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.server = ThreadingHTTPServer(('127.0.0.1', 0), fixture_server.Handler)
        cls.server.daemon_threads = True
        threading.Thread(target=cls.server.serve_forever, daemon=True).start()

    @classmethod
    def tearDownClass(cls):
        cls.server.shutdown()
        cls.server.server_close()

    def setUp(self):
        self.post('/_online')
        self.post('/_native_reset')

    def connect(self):
        connection = socket.create_connection(self.server.server_address, timeout=5)
        self.addCleanup(connection.close)
        return connection

    def post(self, path):
        connection = self.connect()
        request(connection, 'POST', path, headers='Connection: close\r\n')
        return answer(connection)

    def drops(self):
        connection = self.connect()
        request(connection, 'GET', '/_kept_drops')
        return json.loads(answer(connection)[2])

    def test_every_answer_says_it_closes_and_does(self):
        connection = self.connect()
        request(connection, 'GET', '/_native_events')
        status, headers, _ = answer(connection)
        self.assertEqual((status, headers['connection']), (200, 'close'))
        self.assertTrue(is_closed(connection))

    def test_armed_server_closes_the_next_start_on_a_kept_connection(self):
        self.post('/_close_kept_session')
        connection = self.connect()
        request(connection, 'GET', '/_native_events')
        status, headers, _ = answer(connection)
        self.assertEqual((status, headers['connection']), (200, 'keep-alive'))
        request(connection, 'POST', '/api/native/remote-starts', START,
                'Content-Type: application/json\r\n')
        self.assertIsNone(answer(connection), 'The start is closed with no answer')
        self.assertEqual(self.drops(), [{'path': '/api/native/remote-starts', 'answeredOnConnection': 1}])
        # One start only: the client's second try, on another connection, is answered and closed.
        fresh = self.connect()
        request(fresh, 'POST', '/api/native/remote-starts', START, 'Content-Type: application/json\r\n')
        status, headers, _ = answer(fresh)
        self.assertEqual(headers['connection'], 'close')
        self.assertEqual(len(self.drops()), 1)

    def test_a_start_on_a_fresh_connection_is_answered(self):
        self.post('/_close_kept_session')
        connection = self.connect()
        request(connection, 'POST', '/api/native/sessions', START, 'Content-Type: application/json\r\n')
        self.assertIsNotNone(answer(connection))
        self.assertEqual(self.drops(), [])

    def test_other_requests_on_a_kept_connection_are_answered(self):
        self.post('/_close_kept_session')
        connection = self.connect()
        for _ in range(3):
            request(connection, 'GET', '/_native_events')
            self.assertEqual(answer(connection)[1]['connection'], 'keep-alive')
        self.assertEqual(self.drops(), [])

    def test_a_request_that_asks_to_close_is_closed_while_armed(self):
        self.post('/_close_kept_session')
        connection = self.connect()
        request(connection, 'GET', '/_native_events', headers='Connection: close\r\n')
        self.assertEqual(answer(connection)[1]['connection'], 'close')
        self.assertTrue(is_closed(connection))

    def test_an_error_answer_closes_while_armed(self):
        self.post('/_close_kept_session')
        connection = self.connect()
        request(connection, 'PATCH', '/')
        status, headers, _ = answer(connection)
        self.assertEqual((status, headers['connection']), (501, 'close'))
        self.assertTrue(is_closed(connection))

    def test_a_control_request_body_is_read_on_a_kept_connection(self):
        self.post('/_close_kept_session')
        connection = self.connect()
        request(connection, 'POST', '/_no_extras', b'GET /')
        self.assertEqual(answer(connection)[1]['connection'], 'keep-alive')
        request(connection, 'GET', '/_native_events')
        self.assertEqual(answer(connection)[0], 200)

    def test_online_disarms_and_reset_forgets(self):
        self.post('/_close_kept_session')
        self.post('/_online')
        connection = self.connect()
        request(connection, 'GET', '/_native_events')
        self.assertEqual(answer(connection)[1]['connection'], 'close')
        self.post('/_close_kept_session')
        kept = self.connect()
        request(kept, 'GET', '/_native_events')
        answer(kept)
        request(kept, 'POST', '/api/native/sessions', START, 'Content-Type: application/json\r\n')
        self.assertIsNone(answer(kept))
        self.assertEqual(len(self.drops()), 1)
        self.post('/_native_reset')
        self.assertEqual(self.drops(), [])


if __name__ == '__main__':
    unittest.main()
