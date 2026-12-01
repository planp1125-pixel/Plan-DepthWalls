"""Downloads new wallpapers listed in wallpapers/sources.txt, makes HD + thumbnail JPGs, rebuilds catalog.json."""
import json, os, subprocess, sys, urllib.request

ROOT = "wallpapers"
cats = json.load(open(f"{ROOT}/categories.json"))
failed = []
for line in open(f"{ROOT}/sources.txt"):
    line = line.strip()
    if not line or line.startswith("#"):
        continue
    cat, wid, url = line.split("|", 2)
    if wid.endswith("@motion"):
        base = wid[:-7]
        out = f"{ROOT}/{cat}/motion/{base}.mp4"
        if os.path.exists(out):
            continue
        os.makedirs(f"{ROOT}/{cat}/motion", exist_ok=True)
        try:
            urllib.request.urlretrieve(url, "/tmp/clip_src")
            subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", "/tmp/clip_src", "-t", "3", "-an",
                            "-vf", "scale=720:-2", "-c:v", "libx264", "-crf", "24", "-pix_fmt", "yuv420p",
                            "-movflags", "+faststart", out], check=True)
            print("added motion", out)
        except Exception as e:
            print("FAILED motion", cat, base, e)
        continue
    hd = f"{ROOT}/{cat}/{wid}.jpg"
    th = f"{ROOT}/{cat}/thumbs/{wid}.jpg"
    if os.path.exists(hd):
        continue
    os.makedirs(f"{ROOT}/{cat}/thumbs", exist_ok=True)
    tmp = f"/tmp/{cat}_{wid}"
    try:
        urllib.request.urlretrieve(url, tmp)
        subprocess.run(["convert", tmp, "-auto-orient", "-resize", "1440x>", "-strip", "-quality", "88", hd], check=True)
        subprocess.run(["convert", hd, "-resize", "360x", "-strip", "-quality", "78", th], check=True)
        print("added", hd)
    except Exception as e:
        print("FAILED", cat, wid, e)
        failed.append(wid)

catalog = {"version": 1, "categories": []}
for c in cats:
    folder = f"{ROOT}/{c['id']}"
    items = sorted(f[:-4] for f in os.listdir(folder) if f.endswith(".jpg")) if os.path.isdir(folder) else []
    catalog["categories"].append({
        "id": c["id"], "name": c["name"],
        "items": [dict({"id": i, "hd": f"{c['id']}/{i}.jpg", "thumb": f"{c['id']}/thumbs/{i}.jpg"},
                       **({"motion": f"{c['id']}/motion/{i}.mp4"} if os.path.exists(f"{folder}/motion/{i}.mp4") else {}))
                  for i in items],
    })
json.dump(catalog, open(f"{ROOT}/catalog.json", "w"), indent=1)
print("catalog:", {c["id"]: len(c["items"]) for c in catalog["categories"]})
if failed:
    print("failed:", failed)
