#!/usr/bin/env python3
"""Cliente mínimo de la API de Atresplayer (solo contenido en claro, sin DRM).

Ver docs/API.md. Sin dependencias fuera de la biblioteca estándar.
"""
import json
import subprocess
import sys
import urllib.parse
import urllib.request

API = "https://api.atresplayer.com/"
UA = "atresplayer-native-android-5.33.1"
HOME_CHANNEL = "5a6b32667ed1a834493ec03b"


def get(url, **params):
    if params:
        sep = "&" if "?" in url else "?"
        url = url + sep + urllib.parse.urlencode({k: v for k, v in params.items() if v is not None})
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=20) as r:
        return json.load(r)


def image(item, kind="HORIZONTAL", size="480x270"):
    path = (((item.get("image") or {}).get("images") or {}).get(kind) or {}).get("path")
    return f"{path}{size}.jpg" if path else None


def clear_sources(player):
    """Fuentes reproducibles sin DRM, HLS primero."""
    srcs = (player.get("sourcesLive") or player.get("sources") or [])
    ok = [s for s in srcs if not s.get("drm") and s.get("src")]
    ok.sort(key=lambda s: 0 if s["type"] == "application/vnd.apple.mpegurl" else 1)
    return ok


def cmd_search(text):
    row = get(API + "client/v1/row/search", entityType="ATPFormat", text=text, page=0, size=20)
    for it in row.get("itemRows", []):
        href = it["link"]["href"]
        print(f"{href.rsplit('/', 1)[-1]}  {it['title']}")


def cmd_format(format_id):
    page = get(API + f"client/v1/page/format/{format_id}")
    print(f"# {page['title']}\n{page.get('description', '')}\n")
    for s in page.get("seasons", []):
        print(f"- {s['title']}: {s['link']['href']}")
    episodes = next((r for r in page["rows"] if r["type"] == "EPISODE"), None)
    if episodes:
        row = get(episodes["href"], page=0, size=20)
        print(f"\n## {episodes['title']}")
        for it in row.get("itemRows", []):
            print(f"{it['contentId']}  {it['title']}")


def cmd_episode(episode_id):
    page = get(API + f"client/v1/page/episode/{episode_id}")
    player = get(page["urlVideo"], NODRM="true", device="mobile")
    print(f"# {player.get('titulo')}  ({player.get('maxQuality')})")
    for s in clear_sources(player):
        print(f"{s['type']:32} {s['src']}")
    return player


def cmd_live():
    row = get(API + "client/v1/row/live")
    for it in row.get("itemRows", []):
        print(f"{it['contentId']}  {it['title']}")


def cmd_epg(channel_id, date):
    row = get(API + f"client/v1/row/programming/{channel_id}", date=date)
    from datetime import datetime
    for it in row.get("itemRows", []):
        st = datetime.fromtimestamp(it["startTime"] / 1000).strftime("%H:%M")
        en = datetime.fromtimestamp(it["endTime"] / 1000).strftime("%H:%M")
        print(f"{st}-{en}  {it['title']}")


def cmd_play(content_id):
    try:
        page = get(API + f"client/v1/page/episode/{content_id}")
    except urllib.error.HTTPError:
        page = get(API + f"client/v1/page/live/{content_id}")
    player = get(page["urlVideo"], NODRM="true", device="mobile")
    srcs = clear_sources(player)
    if not srcs:
        sys.exit("Sin fuentes reproducibles (contenido con DRM o premium)")
    subprocess.run(["mpv", f"--user-agent={UA}", srcs[0]["src"]])


if __name__ == "__main__":
    cmds = {"search": cmd_search, "format": cmd_format, "episode": cmd_episode,
            "live": cmd_live, "epg": cmd_epg, "play": cmd_play}
    if len(sys.argv) < 2 or sys.argv[1] not in cmds:
        sys.exit(f"uso: {sys.argv[0]} {{{'|'.join(cmds)}}} [args]")
    cmds[sys.argv[1]](*sys.argv[2:])
