"""Tap the on-screen element whose text (or description) matches argv[1..]. Used by the emulator test."""
import re, subprocess, sys, time

once = "--once" in sys.argv
wanted = [a.lower() for a in sys.argv[1:] if a != "--once"]
node_re = re.compile(r'<node [^>]*>')

def attr(node, name):
    m = re.search(name + r'="([^"]*)"', node)
    return m.group(1) if m else ""

for attempt in range(1 if once else 4):
    subprocess.run(["adb", "shell", "uiautomator", "dump", "/sdcard/ui.xml"], capture_output=True)
    xml = subprocess.run(["adb", "shell", "cat", "/sdcard/ui.xml"], capture_output=True, text=True).stdout
    with open("test-out/ui_dump_last.xml", "w") as f:
        f.write(xml)
    best = None
    for node in node_re.findall(xml):
        label = (attr(node, "text") + " | " + attr(node, "content-desc")).lower()
        for w in wanted:
            if w in label:
                b = re.findall(r"\d+", attr(node, "bounds"))
                if len(b) == 4:
                    exact = attr(node, "text").strip().lower() == w
                    if best is None or exact:
                        best = (w, (int(b[0]) + int(b[2])) // 2, (int(b[1]) + int(b[3])) // 2)
    if best:
        subprocess.run(["adb", "shell", "input", "tap", str(best[1]), str(best[2])])
        print("tapped", best)
        sys.exit(0)
    if not once: time.sleep(2)
print("NOT FOUND:", wanted)
sys.exit(1)
