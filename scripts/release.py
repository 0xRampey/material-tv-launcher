#!/usr/bin/env python3
"""Version, package and check release inputs without accessing signing keys."""
import argparse
import hashlib
from pathlib import Path
import re
import shutil
import subprocess
import sys
import zipfile


ROOT = Path(__file__).resolve().parent.parent
BASELINE_TAG = "v0.1.5"
BASELINE_CODE = 219
RELEASE_CERTIFICATE = "3a98c868555813ab09c4ef25fd86b1a53fb573242f738f34dab0037d8e50cea9"
SETUP_FILES = (
    "install.sh", "uninstall.sh", "install-voice.sh", "assistant.sh",
    "scripts/assistant-settings.py", "LICENSE",
)
ASSETS = ("material-tv-launcher.apk", "install.sh", "uninstall.sh", "material-tv-setup.zip", "SHA256SUMS")
VERSION_PATTERN = re.compile(r"v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)")


def next_version(tag, commit_count):
    match = VERSION_PATTERN.fullmatch(tag)
    if not match:
        raise ValueError("Expected a stable vMAJOR.MINOR.PATCH tag: " + repr(tag))
    code = BASELINE_CODE + commit_count
    if commit_count < 1 or code > 2100000000:
        raise ValueError("Commit count must increase the Android version code within its supported range")
    major, minor, patch = map(int, match.groups())
    return f"v{major}.{minor}.{patch + 1}", code


def git(*arguments):
    return subprocess.check_output(["git", *arguments], cwd=ROOT, text=True).strip()


def version(sha):
    commit = git("rev-parse", "--verify", sha + "^{commit}")
    if commit != git("rev-parse", "HEAD"):
        raise ValueError("Only version the checked-out commit")
    subprocess.run(["git", "merge-base", "--is-ancestor", BASELINE_TAG, commit], cwd=ROOT, check=True)
    tags = git("tag", "--merged", commit).splitlines()
    stable = []
    for tag in tags:
        match = VERSION_PATTERN.fullmatch(tag)
        if match:
            stable.append((tuple(map(int, match.groups())), tag))
        else:
            print("Ignoring non-stable release tag: " + repr(tag), file=sys.stderr)
    if not stable:
        raise ValueError("No stable release tag found; checkout must fetch full history and tags")
    count = int(git("rev-list", "--count", BASELINE_TAG + ".." + commit))
    tag, code = next_version(max(stable)[1], count)
    current = git("tag", "--points-at", commit).splitlines()
    current_stable = [item for item in current if VERSION_PATTERN.fullmatch(item)]
    if current_stable:
        tag = max(current_stable, key=lambda item: tuple(map(int, VERSION_PATTERN.fullmatch(item).groups())))
    return {"tag": tag, "name": tag[1:], "code": str(code)}


def package(root, apk, output):
    for source in (apk, *(root / name for name in SETUP_FILES)):
        if not source.is_file():
            raise FileNotFoundError(source)
    output.mkdir(parents=True, exist_ok=False)
    shutil.copyfile(apk, output / ASSETS[0])
    for name in ("install.sh", "uninstall.sh"):
        shutil.copyfile(root / name, output / name)
    with zipfile.ZipFile(output / "material-tv-setup.zip", "w", zipfile.ZIP_DEFLATED) as archive:
        for name in SETUP_FILES:
            archive.write(root / name, "material-tv-setup/" + name)
        archive.write(apk, "material-tv-setup/material-tv-launcher.apk")
    checksums = []
    for name in ASSETS[:-1]:
        digest = hashlib.sha256((output / name).read_bytes()).hexdigest()
        checksums.append(f"{digest}  {name}\n")
    (output / "SHA256SUMS").write_text("".join(checksums))
    print("Packaged five release assets in " + str(output))


def check_certificate(output):
    certificates = re.findall(r"Signer #[0-9]+ certificate SHA-256 digest: ([0-9a-f]{64})", output)
    if certificates != [RELEASE_CERTIFICATE]:
        raise ValueError("Release requires the original v0.1.5 signing key; refusing an incompatible APK")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="command", required=True)
    version_parser = commands.add_parser("version")
    version_parser.add_argument("--sha", required=True)
    version_parser.add_argument("--output", type=Path)
    package_parser = commands.add_parser("package")
    package_parser.add_argument("--apk", type=Path, default=ROOT / "build/material-tv-launcher.apk")
    package_parser.add_argument("--out", type=Path, default=ROOT / "build/release")
    commands.add_parser("check-certificate")
    args = parser.parse_args()
    if args.command == "version":
        values = version(args.sha)
        text = "".join(f"{name}={value}\n" for name, value in values.items())
        if args.output:
            with args.output.open("a") as output:
                output.write(text)
        print(text, end="")
    elif args.command == "package":
        package(ROOT, args.apk, args.out)
    else:
        check_certificate(sys.stdin.read())
        print("Verified v0.1.5 release signing certificate.")


if __name__ == "__main__":
    main()
