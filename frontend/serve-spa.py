import http.server
import socketserver
import os
import sys

PORT = 4200
DIRECTORY = "/Users/vishnureddy/Documents/Ai/smarthire/frontend/dist/smarthire-frontend/browser"

class SPAHandler(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=DIRECTORY, **kwargs)

    def do_GET(self):
        path = self.translate_path(self.path)
        # If the requested path does not exist on disk, fallback to index.html for Angular SPA routing
        if not os.path.exists(path) and not self.path.startswith("/api"):
            self.path = "/index.html"
        return super().do_GET()

if __name__ == "__main__":
    socketserver.TCPServer.allow_reuse_address = True
    with socketserver.TCPServer(("", PORT), SPAHandler) as httpd:
        print(f"SmartHire AI frontend running on http://localhost:{PORT}")
        sys.stdout.flush()
        httpd.serve_forever()
