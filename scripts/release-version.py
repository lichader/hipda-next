#!/usr/bin/env python3
"""Works out the version a release publishes, for .github/workflows/release.yml (docs/versioning.md).

    python3 scripts/release-version.py minor|major NOTES_OUT [--dry-run]

If version.properties holds a version that has no vMAJOR.MINOR tag yet, the release publishes it as it is: that is how
the first release, 0.1, goes out. Otherwise it raises MINOR (0.1 -> 0.2) or MAJOR (0.4 -> 1.0) and writes the new
version back to version.properties.

hipda/src/main/assets/release-notes.txt, which the app shows, must start with a section for the new version: a line
"vMAJOR.MINOR", then the notes. That section is written to NOTES_OUT as Markdown for the GitHub release. A dry run only
warns when the section is missing, so the build can be tried before the notes are written.

Prints, for $GITHUB_OUTPUT: version, bumped (true when version.properties changed) and previous_tag (the newest
vMAJOR.MINOR tag, empty before the first release).
"""
import re
import subprocess
import sys

VERSION_FILE = "version.properties"
NOTES_FILE = "hipda/src/main/assets/release-notes.txt"
VERSION = re.compile(r"^(\d+)\.(\d+)$")


def fail(message):
    print(f"::error::{message}", file=sys.stderr)
    sys.exit(1)


def parse(text):
    match = VERSION.match(text)
    if not match:
        fail(f"{VERSION_FILE}: version must be MAJOR.MINOR, not '{text}'")
    return int(match.group(1)), int(match.group(2))


def released_versions():
    tags = subprocess.run(["git", "tag", "--list", "v*"], capture_output=True, text=True, check=True).stdout.split()
    return sorted(parse(tag[1:]) for tag in tags if VERSION.match(tag[1:]))


def notes_section(version):
    """The lines after the notes file's first line, which must be "v<version>", up to the next version's section."""
    lines = open(NOTES_FILE, encoding="utf-8").read().splitlines()
    while lines and not lines[0].strip():
        lines.pop(0)
    if not lines or lines[0].strip() != f"v{version}":
        return None
    section = []
    for line in lines[1:]:
        if re.match(r"^v\d", line):
            break
        section.append(line.rstrip())
    while section and not section[-1]:
        section.pop()
    return section


def main():
    if len(sys.argv) not in (3, 4) or sys.argv[1] not in ("minor", "major") or sys.argv[3:] not in ([], ["--dry-run"]):
        fail("usage: release-version.py minor|major NOTES_OUT [--dry-run]")
    bump, notes_out, dry_run = sys.argv[1], sys.argv[2], len(sys.argv) == 4

    text = open(VERSION_FILE, encoding="utf-8").read()
    line = re.search(r"^version=(.*)$", text, re.MULTILINE)
    if not line:
        fail(f"{VERSION_FILE} has no version= line")
    current = parse(line.group(1).strip())
    released = released_versions()
    latest = released[-1] if released else None

    if current not in released:
        new = current  # Not released yet: publish it as it is.
    elif bump == "minor":
        new = (current[0], current[1] + 1)
        if new[1] > 999:
            fail(f"MINOR can't go above 999; release {current[0] + 1}.0 with a major release instead")
    else:
        new = (current[0] + 1, 0)
    if latest and new <= latest:
        fail(f"{new[0]}.{new[1]} isn't newer than the latest release, v{latest[0]}.{latest[1]}")

    version = f"{new[0]}.{new[1]}"
    section = notes_section(version)
    if section is None:
        message = f"{NOTES_FILE} must start with a 'v{version}' section: add the notes in a pull request first"
        if not dry_run:
            fail(message)
        print(f"::warning::{message}", file=sys.stderr)
        section = ["(no release notes yet)"]
    with open(notes_out, "w", encoding="utf-8") as out:
        # One list item per line. Escaping the first character keeps the file's own markers ("+ ", "- ") as text.
        items = ["- " + re.sub(r"^([-+*#>])", r"\\\1", line.strip()) for line in section if line.strip()]
        out.write("## 更新记录\n\n" + "\n".join(items) + "\n")

    bumped = new != current
    if bumped:
        with open(VERSION_FILE, "w", encoding="utf-8") as out:
            out.write(text[:line.start()] + f"version={version}" + text[line.end():])

    print(f"version={version}")
    print(f"bumped={'true' if bumped else 'false'}")
    print(f"previous_tag={f'v{latest[0]}.{latest[1]}' if latest else ''}")


if __name__ == "__main__":
    main()
