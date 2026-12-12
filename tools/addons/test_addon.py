#!/usr/bin/env python3
"""A tiny Stremio add-on for testing the app's add-on client with legal content.

It lists Blender's open movies Big Buck Bunny, Sintel and Tears of Steel (CC BY) in a
catalogue and gives sources for them: direct links on the Internet Archive, and the WebTorrent
project's demo torrents (Tears of Steel has only a torrent). Titles and posters come from
the built-in Cinemeta add-on.

    python3 tools/addons/test_addon.py            # serves http://127.0.0.1:8765
    adb -s <device> reverse tcp:8765 tcp:8765     # the device reaches it as 127.0.0.1
    # then in the app: Add-ons -> add http://127.0.0.1:8765/manifest.json
"""
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import unquote

# Torrents: the WebTorrent project's demo torrents of the same films, which have live seeders.
# (The Internet Archive's own torrents rely on web seeds and can't hand out their metadata.)
OPEN_TRACKERS = ["tracker:udp://tracker.opentrackr.org:1337/announce",
                 "tracker:udp://tracker.openbittorrent.com:6969/announce"]

MOVIES = {
    "tt1254207": {
        "name": "Big Buck Bunny",
        "streams": [
            {
                "name": "Archive\n720p",
                "title": "Big Buck Bunny · 720p · MP4\nInternet Archive",
                "url": "https://archive.org/download/BigBuckBunny_124/Content/big_buck_bunny_720p_surround.mp4",
            },
            {
                "name": "Torrent\n1080p",
                "title": "Big Buck Bunny · MP4 · 263 MB\nWebTorrent demo torrent",
                "infoHash": "dd8255ecdc7ca55fb0bbf81323d87062db1f6d1c",
                "sources": OPEN_TRACKERS,
            },
        ],
    },
    "tt1727587": {
        "name": "Sintel",
        "streams": [
            {
                "name": "Archive\n1080p",
                "title": "Sintel · 2048px · MP4\nInternet Archive",
                "url": "https://archive.org/download/Sintel/sintel-2048-surround.mp4",
            },
            {
                "name": "Torrent\n720p",
                "title": "Sintel · MP4\nWebTorrent demo torrent",
                "infoHash": "08ada5a7a6183aae1e09d831df6748d566095a10",
                "sources": OPEN_TRACKERS,
            },
        ],
    },
    # torrent only, to test that path
    "tt2285752": {
        "name": "Tears of Steel",
        "streams": [{
            "name": "Torrent\n1080p",
            "title": "Tears of Steel · WebM · 545 MB\nWebTorrent demo torrent",
            "infoHash": "209c8226b299b308beaf2b9cd3fb49212dbd13ec",
            "sources": OPEN_TRACKERS,
        }],
    },
}

MANIFEST = {
    "id": "test.open-movies",
    "version": "1.0.0",
    "name": "Open Movies (test)",
    "description": "Blender's open movies, for testing: Big Buck Bunny, Sintel and Tears of Steel (CC BY).",
    "types": ["movie"],
    "idPrefixes": ["tt"],
    "resources": ["catalog", "stream"],
    "catalogs": [{"type": "movie", "id": "open", "name": "Open movies",
                  "extra": [{"name": "search"}]}],
}


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        path = self.path.split("?")[0]
        if path == "/manifest.json":
            body = MANIFEST
        elif path.startswith("/catalog/movie/open"):
            query = ""
            if "/search=" in path:
                query = unquote(path.split("/search=", 1)[1].removesuffix(".json")).lower()
            body = {"metas": [{"id": i, "type": "movie", "name": m["name"],
                               "poster": f"https://images.metahub.space/poster/small/{i}/img"}
                              for i, m in MOVIES.items() if query in m["name"].lower()]}
        elif path.startswith("/stream/movie/") and path.endswith(".json"):
            movie = MOVIES.get(path[len("/stream/movie/"):-len(".json")])
            body = {"streams": movie["streams"] if movie else []}
        else:
            self.send_error(404)
            return
        data = json.dumps(body).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


if __name__ == "__main__":
    ThreadingHTTPServer(("127.0.0.1", 8765), Handler).serve_forever()
