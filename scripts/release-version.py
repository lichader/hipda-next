#!/usr/bin/env python3
"""Works out the version a release publishes and its notes, for .github/workflows/release.yml (docs/versioning.md).

    python3 scripts/release-version.py NOTES_OUT [--dry-run]

Version: releases are whole numbers. version.properties holds the latest (0 before release 1); the new release is
the next number, written back to version.properties. Its tag, vN, must not exist yet.

Notes: hipda/src/main/assets/release-notes.txt, which the app shows, gets a section for the new version: a line
"vN", then one line per user-visible change. The lines come from the commits since the previous release
whose subjects, the pull request titles, have the Conventional Commits type feat ("+ ...") or fix ("X ..."). If the
file already starts with the new version's section, that hand-written section is used instead. NOTES_OUT gets the
notes as Markdown for the GitHub release, where each generated line links its pull request and the issues it closes.
With no notes at all the release stops; a dry run only warns.

Prints, for $GITHUB_OUTPUT: version and previous_tag, the release tag nearest in history (v0.1 for release 1, from
the old MAJOR.MINOR numbering), or empty if there is none.
"""
import json
import re
import subprocess
import sys

VERSION_FILE = "version.properties"
NOTES_FILE = "hipda/src/main/assets/release-notes.txt"
# A squash-merged pull request's subject is its title and number: "type(scope)!: 描述 (#12)".
SUBJECT = re.compile(r"^(feat|fix)(?:\([^)]*\))?!?: (.+?)(?: \(#(\d+)\))?$")
MARKERS = {"feat": "+", "fix": "X"}


def fail(message):
    print(f"::error::{message}", file=sys.stderr)
    sys.exit(1)


def git(*args):
    return subprocess.run(["git", *args], capture_output=True, text=True, check=True).stdout


def released_numbers():
    return sorted(int(tag[1:]) for tag in git("tag", "--list", "v*").split() if re.fullmatch(r"v\d+", tag))


def nearest_release_tag():
    result = subprocess.run(["git", "describe", "--tags", "--abbrev=0", "--match", "v[0-9]*", "HEAD"],
                            capture_output=True, text=True)
    return result.stdout.strip() if result.returncode == 0 else ""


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
    if len(sys.argv) not in (2, 3) or sys.argv[2:] not in ([], ["--dry-run"]):
        fail("usage: release-version.py NOTES_OUT [--dry-run]")
    notes_out, dry_run = sys.argv[1], len(sys.argv) == 3

    text = open(VERSION_FILE, encoding="utf-8").read()
    line = re.search(r"^version=(.*)$", text, re.MULTILINE)
    if not line or not re.fullmatch(r"\d+", line.group(1).strip()):
        fail(f"{VERSION_FILE} needs a version= line with a whole number")
    version = str(int(line.group(1).strip()) + 1)
    released = released_numbers()
    if released and released[-1] >= int(version):
        fail(f"{version} isn't newer than the latest release, v{released[-1]}")
    previous_tag = nearest_release_tag()

    notes_text = open(NOTES_FILE, encoding="utf-8").read()
    section = hand_written(version, notes_text.splitlines())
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
        else:
            message = (f"No feat: or fix: commits since {previous_tag or 'the start'}, and {NOTES_FILE} doesn't start "
                       f"with a 'v{version}' section: there is nothing user-visible to release")
            if not dry_run:
                fail(message)
            print(f"::warning::{message}", file=sys.stderr)
            release_markdown = "## 更新记录\n\n- (no release notes yet)\n"
    with open(notes_out, "w", encoding="utf-8") as out:
        out.write(release_markdown)

    with open(VERSION_FILE, "w", encoding="utf-8") as out:
        out.write(text[:line.start()] + f"version={version}" + text[line.end():])

    print(f"version={version}")
    print(f"previous_tag={previous_tag}")


if __name__ == "__main__":
    main()
