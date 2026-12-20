import os
import sys
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

ANDROID_DIR = Path(__file__).resolve().parent
ROOT_DIR = ANDROID_DIR.parent
sys.path.insert(0, str(ANDROID_DIR))

from render_android import render_android_page


class AndroidPreviewHandler(SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=str(ROOT_DIR), **kwargs)

    def do_GET(self):
        parsed = urlparse(self.path)
        if parsed.path in ("/", "/AndroidPreview.html"):
            target = ANDROID_DIR / "AndroidPreview.html"
            data = target.read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            return

        if parsed.path == "/api/render":
            qs = parse_qs(parsed.query)
            riwaya = qs.get("riwaya", ["warsh"])[0]
            if riwaya not in ("hafs", "warsh"):
                riwaya = "warsh"
            page = max(0, min(607, int(qs.get("page", ["4"])[0])))
            tajweed = qs.get("tajweed", ["1"])[0] == "1"
            dark = qs.get("dark", ["0"])[0] == "1"
            width = max(340, min(900, int(qs.get("width", ["520"])[0])))

            png = render_android_page(riwaya, page, tajweed=tajweed, dark_mode=dark, width=width)
            self.send_response(200)
            self.send_header("Content-Type", "image/png")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(png)))
            self.end_headers()
            self.wfile.write(png)
            return

        super().do_GET()

    def log_message(self, format, *args):
        pass


if __name__ == "__main__":
    port = int(os.environ.get("PORT", "8766"))
    server = ThreadingHTTPServer(("127.0.0.1", port), AndroidPreviewHandler)
    print(f"Android HarfBuzz Simulator running at http://127.0.0.1:{port}/AndroidPreview.html")
    server.serve_forever()
