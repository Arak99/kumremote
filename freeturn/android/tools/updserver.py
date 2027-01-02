#!/usr/bin/env python3
"""เซิร์ฟเวอร์ทดสอบอัปเดต (ใช้ในเครื่องทดสอบเท่านั้น): /good /missing /bad ส่งปกติ · /slow = ไฟล์เดียวกับ /good แต่ส่งช้าราว 30 วินาที
รองรับโหลดต่อ (Range + If-Range) แบบเดียวกับเว็บจริง และจดทุกคำขอไว้ใน log.txt"""
import re, sys, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

ROOT = Path(sys.argv[2]).resolve(); LOG = ROOT / "log.txt"; SECONDS = 30


class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass

    def note(self, code):
        with LOG.open("a", encoding="utf-8") as f:
            f.write(f"{time.strftime('%H:%M:%S')} path={self.path.split('?')[0]} Range={self.headers.get('Range', '-')} status={code}\n")

    def do_GET(self):
        path = self.path.split("?")[0].lstrip("/"); slow = path.startswith("slow/")
        f = (ROOT / (("good/" + path[5:]) if slow else path)).resolve()
        if ROOT not in f.parents or not f.is_file():
            self.note(404); self.send_error(404); return
        data = f.read_bytes(); size = len(data); tag = f'"{size}-{int(f.stat().st_mtime)}"'; start = 0
        m = re.fullmatch(r"bytes=(\d+)-", self.headers.get("Range", ""))
        if m and self.headers.get("If-Range", tag) == tag: start = int(m[1])
        if start and start >= size:
            self.note(416); self.send_response(416); self.send_header("Content-Range", f"bytes */{size}"); self.send_header("Content-Length", "0"); self.end_headers(); return
        code = 206 if start else 200; self.note(code); self.send_response(code)
        self.send_header("Content-Length", str(size - start)); self.send_header("ETag", tag); self.send_header("Accept-Ranges", "bytes")
        if start: self.send_header("Content-Range", f"bytes {start}-{size - 1}/{size}")
        self.end_headers(); step = max(1, size // (SECONDS * 10)) if slow and size > 100_000 else size
        try:
            for i in range(start, size, step):
                self.wfile.write(data[i:i + step])
                if step < size: time.sleep(.1)
        except OSError: pass


ThreadingHTTPServer(("", int(sys.argv[1])), H).serve_forever()
