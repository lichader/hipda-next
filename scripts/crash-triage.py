#!/usr/bin/env python3
"""Triages a crash issue (docs/feedback.md#on-github).

    python3 scripts/crash-triage.py

The crash triage workflow runs it when an issue labelled crash is opened or edited. It reads the issue from the event
($GITHUB_EVENT_PATH) and works on $GITHUB_REPOSITORY through gh, which uses $GH_TOKEN. It:
- reads the build from the form's 版本 field, such as 2-alpha.1360+abc1234 or 2+abc1234; dev builds are skipped;
- fetches that build's R8 mapping: an alpha build's mapping-<commit> artifact, or a release's
  hipda-next-<N>-mapping.txt, and reads the stack trace back with retrace from the R8 version that wrote the
  mapping (its compiler_version), fetched from Google's Maven repository;
- works out the crash's signature: the innermost exception's type and the first three app frames, from the
  innermost exception outwards, without line numbers;
- comments with the readable trace and the signature, and edits that comment, rather than adding another, when the
  issue is edited;
- labels the issue alpha or release, and duplicate when an older open crash issue has the same signature.

The issue's text is untrusted: it is read from the event file and never reaches a shell, and the comment quotes it
only inside code blocks. Signatures are read only from the first line of github-actions[bot]'s comments, so text in an
issue or another comment can't pose as one.
"""
import hashlib
import json
import os
import re
import subprocess
import sys
import tempfile
import urllib.request
import zipfile

BOT = "github-actions[bot]"
APP_FRAME = "com.lichader.hipdanext."
# The form's field labels (.github/ISSUE_TEMPLATE/crash.yml).
VERSION_FIELD = "版本"
TRACE_FIELD = "异常堆栈"
# versionName (hipda/build.gradle): N+commit for a release, N-alpha.B+commit or N-dev.B+commit otherwise.
VERSION = re.compile(r"^(?P<number>\d+)(?:-(?P<channel>alpha|dev)\.\d+)?\+(?P<commit>[0-9a-f]{7,40})$")
CHANNEL_NAMES = {"alpha": "测试版", "release": "正式版"}
MARKER = re.compile(r"^<!-- crash-triage signature=([0-9a-f]{12}|none) -->$")
FRAME = re.compile(r"^\s+at ([^\s(]+)\(")
EXCEPTION = re.compile(r"^(?:Caused by: )?([\w$.]+)(?::|$)")
MAX_TRACE = 60000  # a comment holds at most 65,536 characters
# The SDK's retrace can be older than the R8 that wrote a mapping, and miss what newer R8 records, so use the same R8.
R8_VERSION = re.compile(r"^# compiler_version: ([0-9][\w.-]*)$", re.M)
R8_JAR = "https://dl.google.com/android/maven2/com/android/tools/r8/{0}/r8-{0}.jar"


def fail(message):
    print(f"::error::{message}", file=sys.stderr)
    sys.exit(1)


def gh(*args, stdin=None, binary=False, check=True):
    result = subprocess.run(["gh", *args], input=stdin, capture_output=True, text=not binary)
    if check and result.returncode != 0:
        fail(f"gh {args[0]} {args[1] if len(args) > 1 else ''} failed: {result.stderr!s}")
    return result


def form_fields(body):
    """The issue form's fields, by label. A field rendered as a code block is unwrapped; an empty one is ''."""
    fields, label, lines, fence = {}, None, [], False

    def close():
        if label is not None:
            value = "\n".join(lines).strip()
            if value.startswith("```"):
                value = "\n".join(value.splitlines()[1:])
                value = value[:value.rfind("```")] if value.rstrip().endswith("```") else value
            fields.setdefault(label, "" if value.strip() == "_No response_" else value.strip("\n"))

    for line in body.replace("\r\n", "\n").split("\n"):
        if line.startswith("```"):
            fence = not fence
        if not fence and line.startswith("### "):
            close()
            label, lines = line[4:].strip(), []
        elif label is not None:
            lines.append(line)
    close()
    return fields


def signature(trace):
    """(hash, parts) of the crash, or (None, []) when the trace has no app frame."""
    blocks = []  # [type, frames] for the exception and each cause, outermost first
    in_suppressed = False
    for line in trace.splitlines():
        frame = FRAME.match(line)
        if frame:
            if blocks and not in_suppressed:
                blocks[-1][1].append(frame.group(1))
        elif line.startswith("Caused by: ") or (not blocks and line.strip()):
            match = EXCEPTION.match(line.strip())
            blocks.append([match.group(1) if match else line.strip(), []])
            in_suppressed = False
        elif line.lstrip().startswith("Suppressed: "):
            in_suppressed = True
    frames = [frame for _, block in reversed(blocks) for frame in block if frame.startswith(APP_FRAME)][:3]
    if not frames:
        return None, []
    parts = [blocks[-1][0], *frames]
    return hashlib.sha256("\n".join(parts).encode()).hexdigest()[:12], parts


def fenced(text):
    longest = max((len(run) for run in re.findall(r"`+", text)), default=0)
    fence = "`" * max(3, longest + 1)
    return f"{fence}text\n{text}\n{fence}"


def mapping(repo, build, directory):
    """The path of the build's R8 mapping, or None if there is none."""
    if build["channel"] == "release":
        name = f"hipda-next-{build['number']}-mapping.txt"
        result = gh("release", "download", f"v{build['number']}", "--repo", repo, "--pattern", name,
                    "--dir", directory, check=False)
        return os.path.join(directory, name) if result.returncode == 0 else None
    found = gh("api", f"repos/{repo}/actions/artifacts?name=mapping-{build['commit']}&per_page=100",
               "--jq", "[.artifacts[] | select(.expired | not) | .id] | first // empty").stdout.strip()
    if not found:
        return None
    archive = os.path.join(directory, "mapping.zip")
    with open(archive, "wb") as out:
        out.write(gh("api", f"repos/{repo}/actions/artifacts/{found}/zip", binary=True).stdout)
    with zipfile.ZipFile(archive) as zipped:
        zipped.extract("mapping.txt", directory)
    return os.path.join(directory, "mapping.txt")


def retrace(mapping_file, trace, directory):
    with open(mapping_file, encoding="utf-8") as mapping:
        header = "".join(line for line, _ in zip(mapping, range(20)))
    version = R8_VERSION.search(header) or fail(f"{os.path.basename(mapping_file)} doesn't name its R8 version")
    jar = os.path.join(directory, "r8.jar")
    urllib.request.urlretrieve(R8_JAR.format(version.group(1)), jar)
    trace_file = os.path.join(directory, "trace.txt")
    with open(trace_file, "w", encoding="utf-8") as out:
        out.write(trace + "\n")
    result = subprocess.run(["java", "-cp", jar, "com.android.tools.r8.retrace.Retrace", mapping_file, trace_file],
                            capture_output=True, text=True)
    if result.returncode != 0:
        fail(f"retrace failed: {result.stderr}")
    return result.stdout.rstrip("\n")


def comments(repo, number):
    """github-actions[bot]'s comments on the issue that start with a signature: [(id, signature)], oldest first."""
    lines = gh("api", "--paginate", f"repos/{repo}/issues/{number}/comments?per_page=100", "--jq",
               f'.[] | select(.user.login == "{BOT}") | [.id, (.body | split("\\n") | first)] | @json').stdout
    found = []
    for line in lines.splitlines():
        comment_id, first = json.loads(line)
        match = MARKER.match(first.strip())
        if match:
            found.append((comment_id, match.group(1)))
    return found


def original(repo, number, sig):
    """The oldest open crash issue, older than this one, with the same signature."""
    numbers = gh("api", "--paginate", f"repos/{repo}/issues?labels=crash&state=open&per_page=100", "--jq",
                 ".[] | select(.pull_request == null) | .number").stdout.split()
    for other in sorted(int(n) for n in numbers):
        if other < number and any(found == sig for _, found in comments(repo, other)):
            return other
    return None


def body(build, readable, trace, sig, parts, duplicate):
    lines = [f"<!-- crash-triage signature={sig or 'none'} -->"]
    if build is None:
        lines.append("看不出这是哪个构建：「版本」应当像 `2-alpha.1360+abc1234` 或 `2+abc1234`，所以堆栈没有还原。")
    elif readable:
        name = CHANNEL_NAMES[build["channel"]]
        lines += [f"用{name} `{build['version']}` 的 R8 mapping 还原的堆栈：", "", fenced(trace)]
    elif build["channel"] == "alpha":
        lines.append(f"找不到测试版 `{build['version']}` 的 R8 mapping（只保留 90 天），所以堆栈没有还原。")
    else:
        lines.append(f"找不到正式版 v{build['number']} 的 R8 mapping（v1 及更早的版本没有保存），所以堆栈没有还原。")
    lines.append("")
    if sig:
        lines += [f"签名 `{sig}`，由最内层异常的类型和离它最近的应用帧（最多三个）算出：", "", fenced("\n".join(parts))]
    else:
        lines.append("堆栈中没有应用自己的帧，所以没有算签名，也没有查找重复的崩溃。")
    if duplicate:
        lines += ["", f"与 #{duplicate} 是同一个崩溃。"]
    return "\n".join(lines) + "\n"


def main():
    repo = os.environ.get("GITHUB_REPOSITORY") or fail("GITHUB_REPOSITORY isn't set")
    with open(os.environ.get("GITHUB_EVENT_PATH") or fail("GITHUB_EVENT_PATH isn't set"), encoding="utf-8") as event:
        issue = json.load(event)["issue"]
    number = int(issue["number"])
    fields = form_fields(issue.get("body") or "")
    trace = fields.get(TRACE_FIELD, "")

    match = VERSION.match(fields.get(VERSION_FIELD, "").strip())
    build = None
    if match:
        build = {"version": match.group(0), "number": match.group("number"), "commit": match.group("commit"),
                 "channel": match.group("channel") or "release"}
        if build["channel"] == "dev":
            print(f"#{number} is from a dev build, which has no published mapping: skipped")
            return

    readable = None
    if build:
        with tempfile.TemporaryDirectory(dir=os.environ.get("RUNNER_TEMP")) as directory:
            mapping_file = mapping(repo, build, directory)
            if mapping_file:
                readable = retrace(mapping_file, trace, directory)
    if readable and len(readable) > MAX_TRACE:
        readable = readable[:MAX_TRACE] + "\n…（太长，后面的部分略去）"

    sig, parts = signature(readable or trace)
    duplicate = original(repo, number, sig) if sig else None
    text = body(build, readable is not None, readable, sig, parts, duplicate)

    existing = comments(repo, number)
    payload = json.dumps({"body": text})
    if existing:
        gh("api", "-X", "PATCH", f"repos/{repo}/issues/comments/{existing[0][0]}", "--input", "-", stdin=payload)
    else:
        gh("api", "-X", "POST", f"repos/{repo}/issues/{number}/comments", "--input", "-", stdin=payload)
    labels = ([build["channel"]] if build else []) + (["duplicate"] if duplicate else [])
    if labels:
        gh("api", "-X", "POST", f"repos/{repo}/issues/{number}/labels", "--input", "-",
           stdin=json.dumps({"labels": labels}))
    print(f"#{number}: build {build['version'] if build else 'unknown'}, "
          f"{'retraced' if readable is not None else 'not retraced'}, signature {sig or 'none'}, "
          f"duplicate of {f'#{duplicate}' if duplicate else 'nothing'}")


if __name__ == "__main__":
    main()
