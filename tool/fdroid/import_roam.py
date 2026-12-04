"""Index Roam's signed GitHub release APKs in the lab F-Droid repo.

Run as the F-Droid repository's owner on the host that serves it (see tool/fdroid/README.md).
Each release `vX.Y.Z` of PetalNet/roam carries `roam-X.Y.Z.apk`, built and signed by
.github/workflows/android.yml. This script verifies the signer, package and version of each
release not yet indexed, links it into repo/ without overwriting, runs `fdroid update` and
checks that the index lists it with the same hash.
"""

import argparse
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

REPOSITORY = "PetalNet/roam"
PACKAGE = "dev.petalnet.roam"
CERT = "e9d6c0eefad65f1263035b13140d482de627421ef69f7cce32a13a5da80d42fa"
# Set by the host's timer unit: the F-Droid repo directory (with .venv/bin/fdroid and repo/),
# an Android build-tools directory, a JDK home, and the lock file every writer to that repo shares.
STORE = Path(os.environ["ROAM_FDROID_STORE"])
TOOLS = Path(os.environ["ROAM_BUILD_TOOLS"])
JDK = Path(os.environ["ROAM_JDK"])
LOCK = Path(os.environ["ROAM_FDROID_LOCK"])


def output(*args):
    return subprocess.check_output([str(a) for a in args], text=True)


def verify(apk, tools, version):
    """Returns the versionCode if [apk] is Roam [version] signed only by the release key."""
    certs = output("java", "-Xmx256m", "-jar", tools / "lib/apksigner.jar", "verify", "--print-certs", apk)
    digests = {line.split("certificate SHA-256 digest: ", 1)[1] for line in certs.splitlines()
               if "certificate SHA-256 digest: " in line and not line.startswith("Source Stamp")}
    if digests != {CERT}:
        raise ValueError(f"unexpected signer set {digests}")
    badging = output(tools / "aapt", "dump", "badging", apk)
    m = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
    if not m or m[1] != PACKAGE or m[3] != version:
        raise ValueError(f"unexpected package or version: {m and m.groups()}")
    return int(m[2])


def digest(path):
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def indexed(store):
    index = json.loads((store / "repo/index-v2.json").read_text())
    versions = index["packages"].get(PACKAGE, {}).get("versions", {}).values()
    return {v["manifest"]["versionCode"]: v["file"]["sha256"] for v in versions}


def run(store, tools, check):
    releases = json.loads(output("gh", "release", "list", "-R", REPOSITORY, "--exclude-drafts",
                                 "--exclude-pre-releases", "--json", "tagName", "--limit", "100"))
    active = indexed(store)
    pending = []
    for tag in sorted((r["tagName"] for r in releases), key=lambda t: [int(x) for x in t[1:].split(".")]):
        version = tag[1:]
        if not re.fullmatch(r"\d+\.\d+\.\d+", version):
            continue
        pending.append((tag, version))

    changed = False
    for tag, version in pending:
        name = f"roam-{version}.apk"
        with tempfile.TemporaryDirectory(dir=store, prefix=".roam-") as tmp:
            stage = Path(tmp)
            try:
                output("gh", "release", "download", tag, "-R", REPOSITORY, "-p", name, "-D", stage)
            except subprocess.CalledProcessError:
                print(f"{tag}: no {name} yet (CI still running?)")
                continue
            apk = stage / name
            code, sha = verify(apk, tools, version), digest(apk)
            if code in active:
                if active[code] != sha:
                    raise ValueError(f"{tag}: versionCode {code} is already indexed with different bytes")
                continue
            if active and code < max(active):
                raise ValueError(f"{tag}: versionCode {code} is older than indexed {max(active)}")
            target = store / "repo" / f"{PACKAGE}_{code}.apk"
            if target.exists() and digest(target) != sha:
                raise ValueError(f"conflicting APK at {target}")
            print(f"{tag}: verified {PACKAGE} {version} ({code}), SHA-256 {sha}", flush=True)
            if check:
                continue
            if not target.exists():
                apk.chmod(0o644)
                os.link(apk, target)  # same filesystem; never overwrites
            changed = True
            active[code] = sha

    if changed:
        subprocess.run([store / ".venv/bin/fdroid", "update"], cwd=store, stdin=subprocess.DEVNULL, check=True)
        now = indexed(store)
        for code, sha in active.items():
            if now.get(code) != sha:
                raise ValueError(f"fdroid update did not index {PACKAGE} {code}")


def main():
    cli = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    cli.add_argument("--check", action="store_true", help="download and verify only")
    args = cli.parse_args()
    os.environ["JAVA_HOME"] = str(JDK)
    os.environ["PATH"] = f"{JDK}/bin:{TOOLS}:{os.environ['PATH']}"
    with LOCK.open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        run(STORE, TOOLS, args.check)


if __name__ == "__main__":
    main()
