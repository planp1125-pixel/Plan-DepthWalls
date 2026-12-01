"""Move wallpapers to their correct category. Usage: remap.py old_cat/old_id=new_cat/new_id ..."""
import os, shutil, sys
R = "wallpapers"
pairs = [a.split("=") for a in sys.argv[1:]]
os.makedirs("/tmp/remap", exist_ok=True)
for old, new in pairs:
    oc, oi = old.split("/")
    shutil.move(f"{R}/{oc}/{oi}.jpg", f"/tmp/remap/{oi}__hd.jpg")
    shutil.move(f"{R}/{oc}/thumbs/{oi}.jpg", f"/tmp/remap/{oi}__th.jpg")
for old, new in pairs:
    oc, oi = old.split("/"); nc, ni = new.split("/")
    os.makedirs(f"{R}/{nc}/thumbs", exist_ok=True)
    shutil.move(f"/tmp/remap/{oi}__hd.jpg", f"{R}/{nc}/{ni}.jpg")
    shutil.move(f"/tmp/remap/{oi}__th.jpg", f"{R}/{nc}/thumbs/{ni}.jpg")
lines = open(f"{R}/sources.txt").read().splitlines()
m = {tuple(o.split("/")): tuple(n.split("/")) for o, n in pairs}
out = []
for l in lines:
    if l and not l.startswith("#"):
        c, i, u = l.split("|", 2)
        if (c, i) in m:
            c, i = m[(c, i)]
        l = f"{c}|{i}|{u}"
    out.append(l)
open(f"{R}/sources.txt", "w").write("\n".join(out) + "\n")
print("moved", len(pairs))
