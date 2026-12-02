#!/usr/bin/env python3
"""Writes update.json, the manifest the app reads to find an update (docs/update-channels.md).

    python3 scripts/update-manifest.py alpha|release APK OUT [MARKDOWN_OUT]

The version and versionCode come from the APK itself (aapt2 from the newest build tools under $ANDROID_HOME), so the
manifest always describes the file published next to it. "apk" is the APK's file name, which is its name in the
GitHub release. The checkout must be the commit the APK was built from.

Notes, each with the versionCode (build number) it came with, so the app can show only those newer than the
installed build:
- release: the lines of the version's section at the top of hipda/src/main/assets/release-notes.txt;
- alpha: the subjects of the commits since the latest release tag, newest first, at most 50.

For an alpha build, MARKDOWN_OUT gets the same commits as Markdown, for the alpha release's page.
"""
import glob
import hashlib
import json
import os
import re
import subprocess
import sys

PACKAGE = "com.lichader.hipdanext"
NOTES_FILE = "hipda/src/main/assets/release-notes.txt"
MAX_ALPHA_NOTES = 50


def fail(message):
    print(f"::error::{message}", file=sys.stderr)
    sys.exit(1)


def git(*args):
    return subprocess.run(["git", *args], capture_output=True, text=True, check=True).stdout.strip()


def badging(apk):
    """(package, versionCode, versionName) of the APK."""
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or fail("ANDROID_HOME isn't set")
    tools = glob.glob(os.path.join(sdk, "build-tools", "*", "aapt2"))
    if not tools:
        fail(f"no aapt2 under {sdk}/build-tools")
    aapt2 = max(tools, key=lambda path: [int(n) for n in re.findall(r"\d+", os.path.basename(os.path.dirname(path)))])
    first = subprocess.run([aapt2, "dump", "badging", apk], capture_output=True, text=True, check=True).stdout
    first = first.splitlines()[0]
    fields = dict(re.findall(r"(\w+)='([^']*)'", first))
    return fields.get("name"), int(fields.get("versionCode", "0")), fields.get("versionName", "")


def release_notes(version, version_code):
    lines = open(NOTES_FILE, encoding="utf-8").read().splitlines()
    while lines and not lines[0].strip():
        lines = lines[1:]
    if not lines or lines[0].strip() != f"v{version}":
        fail(f"{NOTES_FILE} doesn't start with a 'v{version}' section")
    section = []
    for line in lines[1:]:
        if re.match(r"^v\d", line):
            break
        if line.strip():
            section.append({"versionCode": version_code, "text": line.strip()})
    return section


def alpha_notes():
    described = subprocess.run(["git", "describe", "--tags", "--abbrev=0", "--match", "v[0-9]*", "HEAD"],
                               capture_output=True, text=True)
    tag = described.stdout.strip() if described.returncode == 0 else ""
    log = git("log", f"-n{MAX_ALPHA_NOTES}", "--format=%H%x00%s", f"{tag}..HEAD" if tag else "HEAD")
    notes = []
    for entry in log.splitlines():
        sha, subject = entry.split("\0", 1)
        notes.append({"versionCode": int(git("rev-list", "--count", sha)), "text": subject})
    return tag, notes


def main():
    if len(sys.argv) not in (4, 5) or sys.argv[1] not in ("alpha", "release"):
        fail("usage: update-manifest.py alpha|release APK OUT [MARKDOWN_OUT]")
    channel, apk, out = sys.argv[1:4]
    markdown_out = sys.argv[4] if len(sys.argv) == 5 else None

    package, version_code, version_name = badging(apk)
    if package != PACKAGE:
        fail(f"{apk} is {package}, not {PACKAGE}")
    version, _, commit = version_name.partition("+")
    head = git("rev-parse", "--short=7", "HEAD")
    if commit != head:
        fail(f"{apk} was built from {commit or 'an unknown commit'}, but the checkout is {head}")
    if channel == "release" and not re.fullmatch(r"\d+", version):
        fail(f"{apk} has version {version}, which isn't a release")
    if channel == "alpha" and not re.fullmatch(r"\d+-alpha\.\d+", version):
        fail(f"{apk} has version {version}, which isn't an alpha build")

    if channel == "release":
        tag, notes = "", release_notes(version, version_code)
    else:
        tag, notes = alpha_notes()
    data = open(apk, "rb").read()
    manifest = {
        "channel": channel,
        "version": version,
        "versionCode": version_code,
        "commit": commit,
        "date": git("show", "-s", "--format=%cs", "HEAD"),
        "apk": os.path.basename(apk),
        "size": len(data),
        "sha256": hashlib.sha256(data).hexdigest(),
        "notes": notes,
    }
    with open(out, "w", encoding="utf-8") as file:
        json.dump(manifest, file, ensure_ascii=False, indent=2)
        file.write("\n")

    if markdown_out and channel == "alpha":
        since = f"{tag} 之后" if tag else "全部"
        lines = [f"测试版 {version}（构建 {version_code}，提交 {commit}）。{since}的改动：", ""]
        lines += [f"- `{note['versionCode']}` {note['text']}" for note in notes]
        with open(markdown_out, "w", encoding="utf-8") as file:
            file.write("\n".join(lines) + "\n")


if __name__ == "__main__":
    main()
