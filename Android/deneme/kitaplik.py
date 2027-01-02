"""APK'daki kitaplıkların istediği C++ simgeleri pakettekinde var mı. Sanal cihazlar x86 olduğu için ARM eksiklerini göstermez.

Kullanım: python3 kitaplik.py uygulama.apk
"""
import re, subprocess, sys, tempfile, zipfile
from pathlib import Path

missing = []
with tempfile.TemporaryDirectory() as folder:
    zipfile.ZipFile(sys.argv[1]).extractall(folder, [n for n in zipfile.ZipFile(sys.argv[1]).namelist() if n.startswith("lib/")])
    for cpu in sorted(Path(folder, "lib").iterdir()):
        def symbols(file, defined):
            lines = subprocess.run(["readelf", "-W", "--dyn-syms", file], capture_output=True, text=True).stdout.splitlines()
            rows = [line.split() for line in lines if re.match(r"\s*\d+:", line)]
            return {row[7].split("@")[0] for row in rows if len(row) > 7 and (row[6] != "UND") == defined and (defined or row[4] == "GLOBAL")}
        cxx = symbols(cpu / "libc++_shared.so", True)
        for file in sorted(cpu.glob("*.so")):
            needs = subprocess.run(["readelf", "-d", file], capture_output=True, text=True).stdout
            if "libc++_shared.so" in needs:
                lost = {s for s in symbols(file, False) if "__ndk1" in s} - cxx
                print(cpu.name, file.name, "eksik:" if lost else "tamam", *sorted(lost)[:3])
                missing += lost
sys.exit(1 if missing else 0)
