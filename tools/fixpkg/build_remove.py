"""Build the one-shot NEMESIS package k8svm.remove: turns off and removes the ccNC Seogaemo modules, restarts once (offline)."""
import io, zipfile, hashlib
from pathlib import Path
H = Path(__file__).resolve().parent
T = (2026, 11, 19, 0, 0, 0)
desc = "\n".join(["[nemesis]", "version=1.1", "id=k8svm.remove", "name=K8 ccNC Remove", "type=service",
    "package-version=0.1.0", 'short-desc="One-shot: remove the ccNC Seogaemo modules, restart once"',
    "os=any", "models=any", "", "[service.0]", "name=remove", "kind=sh", "path=svc/remove.sh",
    "uid=root", "mode=restart", ""])
def e(n, m):
    i = zipfile.ZipInfo(n, T); i.compress_type = zipfile.ZIP_DEFLATED; i.external_attr = m << 16; return i
s = (H / "remove.sh").read_bytes()
assert s.startswith(b"#!/system/bin/sh\n") and b"\r" not in s
b = io.BytesIO()
with zipfile.ZipFile(b, "w") as z:
    z.writestr(e("NEMESIS.data", 0o644), desc); z.writestr(e("svc/remove.sh", 0o755), s)
out = H.parents[1] / "out" / "k8svm.remove-0.1.0.zip"; out.write_bytes(b.getvalue())
print(out, hashlib.sha256(b.getvalue()).hexdigest())
