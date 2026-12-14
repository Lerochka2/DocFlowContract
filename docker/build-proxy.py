"""Temporary HTTP CONNECT proxy for Docker builds on VPN-only connections."""

import select
import socket
from socketserver import BaseRequestHandler, ThreadingTCPServer


class ProxyHandler(BaseRequestHandler):
    def handle(self):
        self.request.settimeout(30)
        header = bytearray()
        while b"\r\n\r\n" not in header and len(header) < 65536:
            chunk = self.request.recv(4096)
            if not chunk:
                return
            header.extend(chunk)
        first_line, _, _ = bytes(header).partition(b"\r\n")
        method, target, _ = first_line.decode("ascii", "replace").split(" ", 2)

        if method.upper() == "CONNECT":
            host, port = target.rsplit(":", 1)
            with socket.create_connection((host, int(port)), timeout=30) as remote:
                self.request.sendall(b"HTTP/1.1 200 Connection Established\r\n\r\n")
                self.relay(remote)
        else:
            from urllib.parse import urlsplit

            url = urlsplit(target)
            if url.scheme != "http" or not url.hostname:
                self.request.sendall(b"HTTP/1.1 400 Bad Request\r\n\r\n")
                return
            path = (url.path or "/") + (("?" + url.query) if url.query else "")
            forwarded = bytes(header).replace(first_line, f"{method} {path} HTTP/1.1".encode(), 1)
            with socket.create_connection((url.hostname, url.port or 80), timeout=30) as remote:
                remote.sendall(forwarded)
                self.relay(remote)

    def relay(self, remote):
        self.request.settimeout(None)
        remote.settimeout(None)
        sockets = (self.request, remote)
        while True:
            ready, _, _ = select.select(sockets, [], [], 60)
            if not ready:
                return
            for source in ready:
                data = source.recv(65536)
                if not data:
                    return
                (remote if source is self.request else self.request).sendall(data)


class Server(ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


if __name__ == "__main__":
    import sys

    with Server(("127.0.0.1", int(sys.argv[1])), ProxyHandler) as server:
        server.serve_forever()
