"""Crea update.json: lo que lee la app para saber si hay versión nueva y de dónde descargarla."""
import hashlib, json, os, re, subprocess

gradle = open("app/build.gradle.kts").read()
name = re.search(r'versionName = "([^"]+)"', gradle).group(1)
code = int(re.search(r"versionCode = (\d+)", gradle).group(1))
tag = f"v{name}"
apk = open("mr-white.apk", "rb").read()

# Novedades: los commits desde la versión anterior
def git(*args):
    return subprocess.run(["git", *args], check=True, capture_output=True, text=True).stdout
tags = [t for t in git("tag", "--merged", "HEAD", "--sort=-v:refname", "v*").split() if t != tag]
lines = []
if tags:
    for l in git("log", "--pretty=%s", f"{tags[0]}..HEAD").splitlines():
        l = l.replace("[skip ci]", "").strip()
        if l and not l.lower().startswith(("prueba", "ci:", "merge")):
            lines.append("• " + l)

info = {"versionCode": code, "versionName": name, "notes": "\n".join(lines[:12]),
        "apk": {"url": f"https://github.com/{os.environ['GITHUB_REPOSITORY']}/releases/download/{tag}/mr-white.apk",
                "size": len(apk), "sha256": hashlib.sha256(apk).hexdigest()}}
json.dump(info, open("update.json", "w"), ensure_ascii=False, indent=1)
print(json.dumps(info, ensure_ascii=False, indent=1))
