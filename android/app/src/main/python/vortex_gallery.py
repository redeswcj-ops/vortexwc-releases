"""List the photos and videos of a post. Runs on the phone: vortex_gallery.py URL

Reads the user's session from stdin, if there is one: {"extractor", "domain", "cookies"}.
Prints one JSON object on stdout: {"title", "uploader", "platform", "items", "truncated",
"account"} or {"error"}. Never print cookies: stderr can end up in an error message.
"""

import json
import logging
import re
import sys
import time
from urllib.parse import urlsplit

IMAGE_EXTS = {"jpg", "jpeg", "png", "webp", "gif", "avif", "heic", "bmp", "jfif"}
VIDEO_EXTS = {"mp4", "webm", "mov", "m4v", "mkv"}
MAX_ITEMS = 100
TIME_LIMIT_SECONDS = 60
ACCOUNT_TIME_LIMIT_SECONDS = 180
# Links to one Instagram post; everything else there (profiles, stories) needs an account.
INSTAGRAM_POST = re.compile(r"/(?:p|reel|reels|tv|share)/[^/?#]+")


def host_matches(url, domain):
    host = (urlsplit(url).hostname or "").lower()
    return host == domain or host.endswith("." + domain)


def preview_url(url):
    """Prefer a smaller rendition on sites with predictable addresses."""
    host = urlsplit(url).hostname or ""
    if host == "pbs.twimg.com":
        return re.sub(r"([?&]name=)\w+", r"\1small", url)
    if host == "i.pinimg.com":
        return url.replace("/originals/", "/564x/", 1)
    return url


def first_text(meta, *keys):
    for key in keys:
        value = meta.get(key)
        if isinstance(value, dict):
            value = value.get("name") or value.get("username") or value.get("nick")
        if isinstance(value, str) and value.strip():
            return value.strip()
    return None


def clean_headers(headers):
    # A null value means "do not send this header".
    return {str(k): str(v) for k, v in (headers or {}).items() if v is not None}


def from_instagram(url):
    """yt-dlp reads public posts without an account; photos are entries without formats."""
    import yt_dlp

    options = {
        "quiet": True,
        "no_warnings": True,
        "noprogress": True,
        "cachedir": False,
        "socket_timeout": 20,
        "skip_download": True,
        "extract_flat": "in_playlist",
        "playlistend": MAX_ITEMS,
        "ignore_no_formats_error": True,
        "logger": Silent(),
    }
    with yt_dlp.YoutubeDL(options) as ydl:
        info = ydl.extract_info(url, download=False) or {}
        entries = list(info["entries"]) if "entries" in info else [info]

    items = []
    for entry in entries:
        if not entry:
            continue
        covers = [t for t in entry.get("thumbnails") or [] if t.get("url")]
        cover = covers[-1]["url"] if covers else entry.get("thumbnail")
        # Files outside the DASH manifest are complete; silent videos say acodec "none".
        complete = [
            f
            for f in entry.get("formats") or []
            if f.get("url") and f.get("vcodec") != "none" and not f.get("manifest_url")
        ]
        if complete:
            # yt-dlp sorts from worst to best; on a tie keep the last one.
            best = max(reversed(complete), key=lambda f: (f.get("height") or 0, f.get("tbr") or 0))
            items.append(item("video", best["url"], "mp4", cover, best.get("http_headers")))
        elif cover and not entry.get("formats"):
            items.append(item("image", cover, "jpg", cover, {}))
    return {
        "platform": "Instagram",
        "title": info.get("description") or info.get("title"),
        "uploader": info.get("uploader") or info.get("channel"),
        "items": items,
    }


class Silent:
    def debug(self, msg):
        pass

    info = warning = error = debug


def item(kind, url, ext, preview, headers, fallbacks=()):
    return {
        "type": kind,
        "url": url,
        "ext": ext,
        "preview": preview,
        "headers": clean_headers(headers),
        "fallbacks": list(fallbacks),
    }


def use_account(account):
    """Give the session only to its own network, only for its own domain and only over HTTPS."""
    from gallery_dl import config
    from gallery_dl.extractor.common import Extractor

    category = account["extractor"]
    section = ("extractor", category)
    if category == "pinterest":
        config.set(section, "domain", "www.pinterest.com")  # regional sites do not share the session
    elif category == "reddit":
        config.set(section, "api", "rest")  # the default API ignores the user's session
    elif category == "twitter":
        config.set(section, "ratelimit", "abort")
    if category != "instagram":  # it already waits longer than this
        config.set(section, "sleep-request", [1.0, 2.5])

    def init_cookies(self):
        if self.category != category:
            return
        for name, value in account["cookies"].items():
            if category == "pinterest" and name == "csrftoken":
                continue  # gallery-dl makes its own
            self.cookies.set(name, value, domain="." + account["domain"], secure=True)

    Extractor._init_cookies = init_cookies


def from_gallery_dl(url, account=None):
    from gallery_dl import config, extractor
    from gallery_dl.extractor.message import Message
    from requests import Request

    # Extractors call this when they skip a broken post; only gallery-dl's own jobs provide it.
    logging.Logger.traceback = lambda self, exc: None
    config.set(("cache",), "file", None)  # keep the cache in memory
    config.set(("extractor",), "timeout", 20)
    config.set(("extractor",), "retries", 1)
    if account:
        use_account(account)

    root = extractor.find(url)
    if root is None:
        return None

    deadline = time.monotonic() + (ACCOUNT_TIME_LIMIT_SECONDS if account else TIME_LIMIT_SECONDS)
    truncated = False
    items, seen, meta = [], set(), {}

    def walk(ex, depth):
        nonlocal truncated
        ex.initialize()
        for message in ex:
            if len(items) >= MAX_ITEMS or time.monotonic() > deadline:
                truncated = True
                return
            kind, target, info = message[0], message[1], message[-1]
            if kind == Message.Directory:
                if not meta and isinstance(info, dict):
                    meta.update(info)
            elif kind == Message.Url:
                ext = str(info.get("extension") or "").lower()
                if not target.startswith(("http://", "https://")) or target in seen:
                    continue
                if ext in IMAGE_EXTS:
                    media_type = "image"
                elif ext in VIDEO_EXTS:
                    media_type = "video"
                else:
                    continue
                seen.add(target)
                fallbacks = info.get("_fallback")
                headers = {"User-Agent": ex.session.headers.get("User-Agent")}
                if getattr(ex, "root", ""):
                    headers["Referer"] = ex.root + "/"
                headers.update(info.get("_http_headers") or {})
                # Guest cookies, only those that belong to the file's own domain.
                prepared = ex.session.prepare_request(Request("GET", target))
                if prepared.headers.get("Cookie"):
                    headers["Cookie"] = prepared.headers["Cookie"]
                items.append(
                    item(
                        media_type,
                        target,
                        ext,
                        preview_url(target) if media_type == "image" else None,
                        headers,
                        [f for f in fallbacks if isinstance(f, str)][:3]
                        if isinstance(fallbacks, (list, tuple))
                        else (),
                    )
                )
            elif kind == Message.Queue and depth < 2:
                try:
                    child_cls = info.get("_extractor")
                    child = child_cls.from_url(target) if child_cls else extractor.find(target)
                    if child:
                        walk(child, depth + 1)
                except Exception as exc:
                    print(f"{type(exc).__name__}: {exc}", file=sys.stderr)
                    errors.append(exc)  # one broken post must not hide the rest

    errors = []
    try:
        walk(root, 0)
    except Exception:
        if not items:
            raise
        truncated = True
    if not items and errors:
        raise errors[0]
    return {
        "platform": root.category.capitalize(),
        "title": first_text(meta, "title", "content", "description", "desc", "album"),
        "uploader": first_text(meta, "author", "user", "username", "uploader", "owner"),
        "items": items,
        "truncated": truncated,
        "account": bool(account),
    }


def friendly_error(exc, account):
    text = f"{type(exc).__name__}: {exc}"
    low = text.lower()
    if "drm" in low:
        return "Este contenido está protegido por DRM y no se puede descargar."
    if any(k in low for k in ("challenge", "checkpoint", "captcha")):
        return "La red pide una comprobación de seguridad. Complétala en su app o web oficial y vuelve a probar."
    if any(k in low for k in ("login", "log in", "authrequired", "authentication", "cookies", "private", "authorizationerror")):
        if account:
            return "Tu cuenta no puede ver este contenido o la sesión ha caducado. Vuelve a conectarla en «Mis cuentas»."
        return "Este contenido es privado o la red exige iniciar sesión. Si tu cuenta puede verlo, conéctala en «Mis cuentas»."
    if any(k in low for k in ("429", "rate limit", "rate-limit", "too many")):
        return "La red ha limitado las peticiones. Espera unos minutos y vuelve a intentarlo."
    if any(k in low for k in ("notfound", "404", "not found", "could not be found")):
        return "La publicación no existe o se ha borrado."
    if any(k in low for k in ("connectionerror", "timed out", "resolve", "network is unreachable")):
        return "No se pudo conectar. Comprueba tu conexión a Internet."
    return f"No se pudieron leer las imágenes: {text[:180]}"


def read(url, account):
    """Public posts need no account: the session is used only when that is not enough."""
    instagram = host_matches(url, "instagram.com")
    if instagram and not INSTAGRAM_POST.search(urlsplit(url).path):
        if not account:
            raise PermissionError("login required")
        return from_gallery_dl(url, account)
    try:
        result = from_instagram(url) if instagram else from_gallery_dl(url)
        if result is None or result["items"] or not account:
            return result
    except Exception:
        if not account:
            raise
    return from_gallery_dl(url, account)


def main(url, account=None):
    try:
        result = read(url, account)
    except Exception as exc:
        print(f"{type(exc).__name__}: {exc}", file=sys.stderr)
        return {"error": friendly_error(exc, account)}
    if result is None:
        return {"error": "Esta web no está entre las compatibles para descargar imágenes."}
    if not result["items"]:
        return {"error": "No encontramos imágenes ni vídeos en este enlace."}
    return result


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    session = sys.stdin.buffer.read()
    print(json.dumps(main(sys.argv[1], json.loads(session) if session.strip() else None), ensure_ascii=False))
