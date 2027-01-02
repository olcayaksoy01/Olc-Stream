"""Deneme için sahte Xtream sunucusu. Görüntüleri ffmpeg anında üretir, gerçek bir yayın içermez.

Her hesabın tek bağlantı hakkı vardır: eski yayın kapanmadan yenisi istenirse 403 döner.
"""
import json
import struct
import subprocess
import sys
import threading
import time
import zlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

folder = Path(sys.argv[1])
folder.mkdir(parents=True, exist_ok=True)
busy, lock = {}, threading.Lock()

CATEGORIES = [{"category_id": "1", "category_name": "TR | ULUSAL"}, {"category_id": "2", "category_name": "TR: Spor"}]
CHANNELS = {
    "ali": [(1, "Deneme 1 HD", "1"), (2, "Deneme MPEG2", "1"), (3, "Deneme Bozuk HD", "1"), (4, "Deneme Spor", "2"), (6, "Deneme Duyuru", "2"), (7, "Deneme Kapali HD", "2"),
            # Spor sayfasındaki maçların yayıncıları.
            (11, "beIN Sports 1", "2"), (12, "A Spor", "2"), (13, "S Sport", "2"), (14, "TRT Spor", "2")],
    "veli": [(3, "TR: Deneme Bozuk FHD", "1"), (5, "Deneme 1 FHD", "1"), (8, "Deneme Kapali FHD", "1")],
}
SOUND = ["-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000"]


def picture(text, size="1280x720"):
    return ["-f", "lavfi", "-i", f"testsrc2=size={size}:rate=25"]


def make(name, *options):
    target = folder / name
    if not target.exists():
        subprocess.run(["ffmpeg", "-v", "error", "-y", *picture(name), *SOUND, "-t", "90", *options, str(target)], check=True)


H264 = ["-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-g", "50"]
make("film.mp4", *H264, "-c:a", "aac", "-movflags", "+faststart")
make("ac3.mkv", *H264, "-c:a", "ac3")


PLATFORMS = ["Netflix", "Disney", "Exxen", "BluTV", "Tabii", "Hulu"]


# Listeler her istekte değişmesin, yeni film ancak /yeni istenince eklenir.
began, arrived = int(time.time()), []

class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, form, *values):
        print(time.strftime("%H:%M:%S"), self.command, urlparse(self.path).path, parse_qs(urlparse(self.path).query).get("action", ""), *values[1:2], flush=True)

    def answer(self, value):
        body = json.dumps(value).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def refuse(self, code):
        self.send_response(code)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_GET(self):
        try:
            self.route()
        except (BrokenPipeError, ConnectionResetError):
            self.close_connection = True

    def route(self):
        address = urlparse(self.path)
        if address.path == "/player_api.php":
            return self.answer(self.api({key: value[0] for key, value in parse_qs(address.query).items()}))
        if address.path == "/yeni":
            arrived.append(int(time.time()))
            return self.answer([])
        if address.path.startswith("/afis/"):
            return self.poster(int(address.path.split("/")[2].split(".")[0]))
        parts = address.path.strip("/").split("/")
        if len(parts) != 4:
            return self.refuse(404)
        kind, user, _, name = parts
        if kind == "live":
            return self.live(user, *name.split("."))
        return self.file(folder / ("ac3.mkv" if name.endswith("mkv") else "film.mp4"))

    def api(self, query):
        user, now = query.get("username"), int(time.time())
        if query.get("password") != "gizli" or user not in CHANNELS:
            return {"user_info": {"auth": 0}}
        match query.get("action"):
            case None:
                return {"user_info": {"auth": 1, "status": "Active", "exp_date": str(now + 86400 * 90), "max_connections": "1", "active_cons": "0"}}
            case "get_live_categories":
                return CATEGORIES
            case "get_live_streams":
                return [{"stream_id": number, "name": name, "stream_icon": "", "category_id": category} for number, name, category in CHANNELS[user]]
            case "get_vod_categories":
                return [{"category_id": "7", "category_name": "Bilim Kurgu Filmleri"}]
            case "get_vod_streams":
                films = [(1, "Deneme Filmi (2021)", "mp4"), (2, "Dolby Filmi (2022) 4K", "mkv")] + [(100 + i, f"Film {i} (20{i % 20 + 10:02})", "mp4") for i in range(40)]
                return [{"stream_id": i, "name": name, "category_id": "7", "container_extension": ext, "rating": str(i % 10), "added": str(added or began - i * 1000), "stream_icon": f"http://{self.headers['Host']}/afis/{i}.png"} for i, name, ext, added in [(*film, 0) for film in films] + [(900 + n, "Yepyeni Film (2026)", "mp4", at) for n, at in enumerate(arrived[:1])]]
            case "get_series_categories":
                return [{"category_id": "9", "category_name": "Yerli Diziler"}] + [{"category_id": str(20 + i), "category_name": f"{name} Dizileri"} for i, name in enumerate(PLATFORMS)]
            case "get_series":
                return [{"series_id": 1, "name": "Deneme Dizisi", "category_id": "9", "genre": "Dram", "last_modified": str(began), "cover": f"http://{self.headers['Host']}/afis/77.png"}, *({"series_id": 20 + i, "name": f"{name} Dizisi", "category_id": str(20 + i), "last_modified": str(now - 86400 * 9), "cover": ""} for i, name in enumerate(PLATFORMS))]
            case "get_vod_info":
                return {"info": {"plot": "Deneme için üretilmiş bir video.", "genre": "Bilim Kurgu", "duration": "00:01:30", "cast": "Renkli Çubuklar"}}
            case "get_series_info":
                episodes = lambda season: [{"id": str(season * 10 + i), "episode_num": i, "title": f"Bölüm {i}", "container_extension": "mp4", "info": {"duration": "00:01:30"}} for i in (1, 2, 3)]
                return {"info": {"plot": "Üç bölümlük deneme."}, "episodes": {"1": episodes(1), "2": episodes(2)}}
            case "get_short_epg":
                return {"epg_listings": [
                    {"title": "RGVuZW1lIHByb2dyYW3EsQ==", "start_timestamp": str(now - 600), "stop_timestamp": str(now + 1200)},
                    {"title": "U29ucmFraSBwcm9ncmFt", "start_timestamp": str(now + 1200), "stop_timestamp": str(now + 3600)}]}
        return []

    def live(self, user, number, extension):
        # Üçüncü kanal yalnızca ikinci hesapta açılır. HLS bu sunucuda kapalıdır.
        if extension != "ts" or (user, number) == ("ali", "3"):
            return self.refuse(404)
        with lock:
            if busy.get(user):
                return self.refuse(403)
            busy[user] = True
        video = ["-c:v", "mpeg2video", "-b:v", "3M", "-c:a", "mp2"] if number == "2" else [*H264, "-tune", "zerolatency", "-c:a", "aac"]
        size = "1920x1080" if user == "veli" else "1280x720"
        process = subprocess.Popen(["ffmpeg", "-v", "error", "-re", *(["-f", "lavfi", "-i", f"smptebars=size={size}:rate=25"] if number in ("6", "7") else picture("", size)), *SOUND, *video, "-f", "mpegts", "-"], stdout=subprocess.PIPE)
        try:
            self.send_response(200)
            self.send_header("Content-Type", "video/mp2t")
            self.send_header("Connection", "close")
            self.end_headers()
            self.close_connection = True
            while data := process.stdout.read(188 * 50):
                self.wfile.write(data)
        finally:
            process.kill()
            process.wait()
            busy[user] = False

    def poster(self, number):
        """Numaraya göre renkli, 200x300 bir PNG."""
        color = [(number * step) % 200 + 30 for step in (67, 131, 29)]
        rows = b"".join(b"\0" + bytes(part * (400 - y) // 400 for part in color) * 200 for y in range(300))
        chunk = lambda name, data: struct.pack(">I", len(data)) + name + data + struct.pack(">I", zlib.crc32(name + data))
        data = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 200, 300, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")
        self.send_response(200)
        self.send_header("Content-Type", "image/png")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def file(self, path):
        size = path.stat().st_size
        start, end = 0, size - 1
        wanted = self.headers.get("Range", "")
        if wanted.startswith("bytes="):
            first, _, last = wanted[6:].partition("-")
            start, end = int(first or 0), min(int(last or end), end)
        self.send_response(206 if wanted else 200)
        self.send_header("Content-Length", str(end - start + 1))
        self.send_header("Accept-Ranges", "bytes")
        if wanted:
            self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
        self.end_headers()
        with path.open("rb") as stream:
            stream.seek(start)
            left = end - start + 1
            while left > 0 and (data := stream.read(min(65536, left))):
                self.wfile.write(data)
                left -= len(data)


print("Hazır", flush=True)
ThreadingHTTPServer(("0.0.0.0", 8080), Handler).serve_forever()
