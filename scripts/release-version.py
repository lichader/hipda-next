#!/usr/bin/env python3
"""Works out the version a release publishes and its notes, for .github/workflows/release.yml (docs/versioning.md).

    python3 scripts/release-version.py minor|major NOTES_OUT [--dry-run]

Version: if version.properties holds a version that has no vMAJOR.MINOR tag yet, the release publishes it as it is,
as the first release, 0.1, did. Otherwise it raises MINOR (0.1 -> 0.2) or MAJOR (0.4 -> 1.0) and writes the new
version back to version.properties.

Notes: hipda/src/main/assets/release-notes.txt, which the app shows, gets a section for the new version: a line
"vMAJOR.MINOR", then one line per user-visible change. The lines come from the commits since the previous release
whose subjects, the pull request titles, have the Conventional Commits type feat ("+ ...") or fix ("X ..."). If the
file already starts with the new version's section, that hand-written section is used instead. NOTES_OUT gets the
notes as Markdown for the GitHub release, where each generated line links its pull request and the issues it closes.
With no notes at all the release stops; a dry run only warns.

Prints, for $GITHUB_OUTPUT: version, changed (true when version.properties or the notes file changed) and previous_tag
(the newest vMAJOR.MINOR tag, empty before the first release).
"""
import json
import re
import subprocess
import sys

VERSION_FILE = "version.properties"
NOTES_FILE = "hipda/src/main/assets/release-notes.txt"
VERSION = re.compile(r"^(\d+)\.(\d+)$")
# A squash-merged pull request's subject is its title and number: "type(scope)!: 描述 (#12)".
SUBJECT = re.compile(r"^(feat|fix)(?:\([^)]*\))?!?: (.+?)(?: \(#(\d+)\))?$")
MARKERS = {"feat": "+", "fix": "X"}


def fail(message):
    print(f"::error::{message}", file=sys.stderr)
    sys.exit(1)


def parse(text):
    match = VERSION.match(text)
    if not match:
        fail(f"{VERSION_FILE}: version must be MAJOR.MINOR, not '{text}'")
    return int(match.group(1)), int(match.group(2))


def git(*args):
    return subprocess.run(["git", *args], capture_output=True, text=True, check=True).stdout


def released_versions():
    return sorted(parse(tag[1:]) for tag in git("tag", "--list", "v*").split() if VERSION.match(tag[1:]))


def hand_written(version, lines):
    """The notes file's first section, without its "v<version>" line, if it is that version's; else None."""
    while lines and not lines[0].strip():
        lines = lines[1:]
    if not lines or lines[0].strip() != f"v{version}":
        return None
    section = []
    for line in lines[1:]:
        if re.match(r"^v\d", line):
            break
        section.append(line.rstrip())
    return [line for line in section if line.strip()]


def changes_since(previous_tag):
    """(marker, description, pull request number or None) per feat or fix commit: features, then fixes, oldest first."""
    subjects = git("log", "--reverse", "--format=%s", f"{previous_tag}..HEAD" if previous_tag else "HEAD")
    changes = []
    for subject in subjects.splitlines():
        match = SUBJECT.match(subject.strip())
        if match:
            changes.append((MARKERS[match.group(1)], match.group(2).strip(), match.group(3)))
    return sorted(changes, key=lambda change: change[0] != "+")


def closed_issues(pull_request):
    result = subprocess.run(["gh", "pr", "view", pull_request, "--json", "closingIssuesReferences",
                             "--jq", "[.closingIssuesReferences[].number]"], capture_output=True, text=True)
    if result.returncode != 0:
        fail(f"couldn't read pull request #{pull_request}: {result.stderr.strip()}")
    return json.loads(result.stdout)


def markdown(text):
    """Text for a Markdown list item, its first character escaped so the file's own markers ("+ ", "- ") stay text."""
    return re.sub(r"^([-+*#>])", r"\\\1", text.strip())


def generated_markdown(changes):
    out = ["## 更新记录"]
    for marker, heading in (("+", "新增和改进"), ("X", "修复")):
        items = []
        for _, description, pull_request in (change for change in changes if change[0] == marker):
            refs = []
            if pull_request:
                refs.append(f"#{pull_request}")
                issues = closed_issues(pull_request)
                if issues:
                    refs.append("关闭 " + ", ".join(f"#{number}" for number in issues))
            items.append(f"- {markdown(description)}" + (f" ({', '.join(refs)})" if refs else ""))
        if items:
            out += ["", f"### {heading}", "", *items]
    return "\n".join(out) + "\n"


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
    previous_tag = f"v{latest[0]}.{latest[1]}" if latest else ""

    if current not in released:
        new = current  # Not released yet: publish it as it is.
    elif bump == "minor":
        new = (current[0], current[1] + 1)
        if new[1] > 999:
            fail(f"MINOR can't go above 999; release {current[0] + 1}.0 with a major release instead")
    else:
        new = (current[0] + 1, 0)
    if latest and new <= latest:
        fail(f"{new[0]}.{new[1]} isn't newer than the latest release, {previous_tag}")
    version = f"{new[0]}.{new[1]}"

    notes_text = open(NOTES_FILE, encoding="utf-8").read()
    section = hand_written(version, notes_text.splitlines())
    notes_changed = False
    if section is not None:
        print(f"::notice::Using the hand-written v{version} section of {NOTES_FILE}", file=sys.stderr)
        release_markdown = "## 更新记录\n\n" + "\n".join("- " + markdown(item) for item in section) + "\n"
    else:
        changes = changes_since(previous_tag)
        if changes:
            release_markdown = generated_markdown(changes)  # first, so a failed lookup leaves the file alone
            lines = [f"{marker} {description}" for marker, description, _ in changes]
            with open(NOTES_FILE, "w", encoding="utf-8") as out:
                out.write("\n".join([f"v{version}", *lines]) + "\n\n" + notes_text.lstrip("\n"))
            notes_changed = True
        else:
            message = (f"No feat: or fix: commits since {previous_tag or 'the start'}, and {NOTES_FILE} doesn't start "
                       f"with a 'v{version}' section: there is nothing user-visible to release")
            if not dry_run:
                fail(message)
            print(f"::warning::{message}", file=sys.stderr)
            release_markdown = "## 更新记录\n\n- (no release notes yet)\n"
    with open(notes_out, "w", encoding="utf-8") as out:
        out.write(release_markdown)

    if new != current:
        with open(VERSION_FILE, "w", encoding="utf-8") as out:
            out.write(text[:line.start()] + f"version={version}" + text[line.end():])

    print(f"version={version}")
    print(f"changed={'true' if new != current or notes_changed else 'false'}")
    print(f"previous_tag={previous_tag}")


if __name__ == "__main__":
    main()
