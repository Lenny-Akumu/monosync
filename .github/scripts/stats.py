#!/usr/bin/env python3
"""Малює картку зі скачуваннями для README і кладе її в гілку badges.
Лічильники зберігаються по файлах, тож видалені релізи теж рахуються."""
import json, os, subprocess, sys, tempfile

REPO = os.environ.get("GITHUB_REPOSITORY", "Lenny-Akumu/monosync")
FONT = "-apple-system,BlinkMacSystemFont,'Segoe UI',Helvetica,Arial,sans-serif"
TEXT = {
    "uk": dict(down=("скачування", "скачування", "скачувань"), version="остання версія", releases=("випуск", "випуски", "випусків"), stars=("зірка", "зірки", "зірок"), free="відкритий код"),
    "en": dict(down=("download", "downloads", "downloads"), version="latest version", releases=("release", "releases", "releases"), stars=("star", "stars", "stars"), free="open source"),
}


def run(*cmd, cwd=None, check=True):
    r = subprocess.run(cmd, cwd=cwd, capture_output=True, text=True)
    if check and r.returncode:
        raise SystemExit(f"{' '.join(cmd[:2])}: {r.stderr.strip()[-300:]}")
    return r


def api(path, *more):
    return json.loads(run("gh", "api", *more, path).stdout)


def platform(name):
    n = name.lower()
    if n.endswith(".apk"):
        return "Android"
    if n.endswith((".exe", ".msi")) or "windows" in n:
        return "Windows"
    if n.endswith((".deb", ".rpm", ".zst", ".tar.gz", ".appimage")):
        return "Linux"
    return None


def short(n):
    for size, mark in ((1_000_000, "M"), (1000, "K")):
        if n >= size * 10:
            return f"{n // size}{mark}"
        if n >= size:
            return f"{n / size:.1f}{mark}".replace(".0", "")
    return str(n)


def word(n, forms, lang):
    if lang == "en":
        return forms[0 if n == 1 else 2]
    if n % 10 == 1 and n % 100 != 11:
        return forms[0]
    return forms[1 if n % 10 in (2, 3, 4) and n % 100 not in (12, 13, 14) else 2]


def draw(lang, by, version, releases, stars):
    t = TEXT[lang]
    total = sum(by.values())
    down = word(total, t["down"], lang)

    def text(x, y, s, size, color, weight=400, anchor="start"):
        return f'<text x="{x}" y="{y}" font-family="{FONT}" font-size="{size}" font-weight="{weight}" fill="{color}" text-anchor="{anchor}">{s}</text>'

    def tile(x, y, bg, ink, value, label):
        size = min(46, 330 // max(len(value), 1))
        return f'<rect x="{x}" y="{y}" width="200" height="110" fill="{bg}"/>' + text(x + 20, y + 58, value, size, ink, 800) + text(x + 20, y + 86, label, 15, ink)

    out = '<rect width="560" height="220" fill="#FF6B4A"/><path d="M560 0v220H340A220 220 0 0 1 560 0Z" fill="#2B0A05"/>'
    out += text(30, 92, short(total), 80, "#2B0A05", 800) + text(32, 122, down, 20, "#2B0A05", 600)
    x, width = 30, 500
    out += f'<rect x="{x}" y="150" width="{width}" height="16" fill="#FFEFBF"/>'
    label = x
    for name, color in (("Android", "#00D950"), ("Windows", "#8BE7FF"), ("Linux", "#FFD84D")):
        w = width * by.get(name, 0) / max(total, 1)
        out += f'<rect x="{x:.1f}" y="150" width="{w:.1f}" height="16" fill="{color}"/>'
        x += w
        out += f'<rect x="{label}" y="182" width="12" height="12" fill="{color}"/>'
        ink = "#FFFFFF" if label > 330 else "#2B0A05"
        out += text(label + 19, 193, f"{name} {short(by.get(name, 0))}", 14, ink, 600)
        label += 170
    out += tile(560, 0, "#FFEFBF", "#2B0A05", version, t["version"])
    out += tile(760, 0, "#5BF2A5", "#0E3B2A", short(releases), word(releases, t["releases"], lang))
    out += tile(560, 110, "#3A1D8F", "#8BE7FF", *((short(stars), word(stars, t["stars"], lang)) if stars else ("GPL-3.0", t["free"])))
    out += '<rect x="760" y="110" width="200" height="110" fill="#FFD84D"/><path d="M860 119q8.300 37.700 46 46q-37.700 8.300-46 46q-8.300-37.700-46-46q37.700-8.300 46-46Z" fill="#D9480F"/>'
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="960" height="220" viewBox="0 0 960 220" role="img" aria-label="{total} {down}">'
            f'<clipPath id="a"><rect width="960" height="220" rx="28"/></clipPath><g clip-path="url(#a)">{out}</g></svg>\n')


def main(preview=None):
    work = preview or tempfile.mkdtemp()

    def git(*a, check=True):
        me = ["-c", "user.name=github-actions[bot]", "-c", "user.email=41898282+github-actions[bot]@users.noreply.github.com"]
        return run("git", *me, *a, cwd=work, check=check)

    if not preview:
        git("init", "-q")
        git("remote", "add", "origin", f"https://x-access-token:{os.environ['GH_TOKEN']}@github.com/{REPO}.git")
        if git("ls-remote", "--heads", "origin", "badges").stdout.strip():
            git("fetch", "-q", "--depth", "1", "origin", "badges")
            git("checkout", "-q", "FETCH_HEAD")

    path = os.path.join(work, "counts.json")
    counts = json.load(open(path)) if os.path.exists(path) else {}
    replaced = []
    releases = [r for page in api(f"repos/{REPO}/releases?per_page=100", "--paginate", "--slurp") for r in page if not r["draft"]]
    for r in releases:
        for a in r["assets"]:
            if r["tag_name"] == "download" and a["name"].startswith("old-"):
                replaced.append(a["id"])
            if platform(a["name"]):
                old = counts.get(str(a["id"]), [platform(a["name"]), 0])
                counts[str(a["id"])] = [old[0], max(old[1], a["download_count"])]
    releases = [r for r in releases if r["tag_name"] != "download"]
    by = {}
    for name, n in counts.values():
        by[name] = by.get(name, 0) + n
    version = api(f"repos/{REPO}/releases/latest")["tag_name"].lstrip("v")
    stars = api(f"repos/{REPO}")["stargazers_count"]

    json.dump(counts, open(path, "w"), indent=0, sort_keys=True)
    for lang in TEXT:
        with open(os.path.join(work, f"stats-{lang}.svg"), "w") as f:
            f.write(draw(lang, by, version, len(releases), stars))
    print(by, version, len(releases), stars)
    if preview:
        return
    git("add", "-A")
    if git("status", "--porcelain").stdout.strip():
        git("commit", "-q", "-m", f"Скачувань: {sum(by.values())}")
        git("push", "-q", "origin", "HEAD:refs/heads/badges")
    for i in replaced:
        run("gh", "api", "-X", "DELETE", f"repos/{REPO}/releases/assets/{i}", check=False)


main(sys.argv[1] if len(sys.argv) > 1 else None)
