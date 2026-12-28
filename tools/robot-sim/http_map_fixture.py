"""Bounded loopback HTTP map fixture for Android MQTT mission acceptance.

Serves a synthetic map and update-dialog metadata (no APK) on loopback. It does not
proxy requests, accept uploads or read production credentials.
"""
import argparse
import hashlib
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
from pathlib import Path
import time


MAP_FILE = Path(__file__).resolve().parents[2] / "app/src/test/resources/maps/example_map_complex.json"
DEVICE = "crawler_sim_mission"
PREFIX = "/api/devices/crawler/" + DEVICE + "/maps/"


def handler(map_bytes):
    value = json.loads(map_bytes)
    content_path = PREFIX + str(value["map_id"]) + "/versions/" + str(value["version"]) + "/content"
    metadata = dict(productType="crawler", deviceId=DEVICE, activeRevision=1,
                    activeMap=dict(mapId=value["map_id"], mapVersion=value["version"],
                                   mapName="Synthetic mission acceptance map",
                                   checksum="sha256:" + hashlib.sha256(map_bytes).hexdigest(),
                                   fileSizeBytes=len(map_bytes), contentUrl=content_path),
                    activatedAt="2026-12-26T00:00:00.000Z", lastReportedAt="2026-12-26T00:00:00.000Z")

    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            if self.path == PREFIX + "current":
                code, body = 200, json.dumps(metadata).encode()
            elif self.path == content_path:
                code, body = 200, map_bytes
            elif self.path in ("/api/app-releases/debug/latest", "/api/app-releases/test/latest"):
                channel = self.path.split("/")[-2]
                code, body = 200, json.dumps(dict(
                    channel=channel, versionCode=900000, versionName="UI-acceptance-" + channel,
                    minSupportedVersionCode=1, mandatory=False, sha256="0" * 64,
                    fileSizeBytes=1, releaseNotes="Isolated update dialog test; no installable APK.",
                    gitCommit="simulation", publishedAt="2026-12-27T00:00:00Z",
                    contentUrl="/isolated-no-apk")).encode()
            else:
                code, body = 404, b'{"detail":"Isolated map fixture route only"}'
            self.send_response(code)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *_):
            pass

    return Handler


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=18080)
    parser.add_argument("--seconds", type=int, default=600)
    args = parser.parse_args()
    if not 1 <= args.seconds <= 3600:
        parser.error("duration must be 1..3600 seconds")
    with HTTPServer(("127.0.0.1", args.port), handler(MAP_FILE.read_bytes())) as server:
        server.timeout = 1
        print("Synthetic HTTP map fixture ready on loopback port", args.port, flush=True)
        deadline = time.monotonic() + args.seconds
        while time.monotonic() < deadline:
            server.handle_request()
