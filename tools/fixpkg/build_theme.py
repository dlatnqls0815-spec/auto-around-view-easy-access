"""Build the one-shot NEMESIS package k8svm.theme: installs ccnc-theme-5w from the user's USB zip at boot (offline)."""
import io, zipfile, hashlib
from pathlib import Path
H = Path(__file__).resolve().parent
SRC = H.parents[2] / "k8-ccnc-theme-seogaemo-public" / "releases" / "ccnc-theme-5w-0.1.31-usb.zip"
data = zipfile.ZipFile(SRC).read("HSM/ccnc-theme-5w-0.1.31.hsm"); sha = hashlib.sha256(data).hexdigest()
T = (2026, 11, 20, 0, 0, 0)
desc = "\n".join(["[nemesis]", "version=1.1", "id=k8svm.theme", "name=K8 ccNC Theme Install", "type=service",
    "package-version=0.1.0", 'short-desc="One-shot: install ccnc-theme-5w 0.1.31 at boot"',
    "os=any", "models=any", "", "[service.0]", "name=fix", "kind=sh", "path=svc/theme.sh",
    "uid=root", "mode=restart", ""])
def e(n, m):
    i = zipfile.ZipInfo(n, T); i.compress_type = zipfile.ZIP_DEFLATED; i.external_attr = m << 16; return i
s = (H / "theme.sh").read_bytes().replace(b"@SHA@", sha.encode())
assert s.startswith(b"#!/system/bin/sh\n") and b"\r" not in s
b = io.BytesIO()
with zipfile.ZipFile(b, "w") as z:
    z.writestr(e("NEMESIS.data", 0o644), desc); z.writestr(e("svc/theme.sh", 0o755), s)
    z.writestr(e("hsm/" + sha + ".hsm", 0o644), data)
out = H.parents[1] / "out" / "k8svm.theme-0.1.0.zip"; out.write_bytes(b.getvalue())
print(out.name, sha)
