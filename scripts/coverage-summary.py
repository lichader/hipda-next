#!/usr/bin/env python3
"""Prints the unit tests' line and branch coverage as a Markdown table, read from the JaCoCo XML reports.

Run the reports first:
    ./gradlew :forum:jacocoTestReport :hipda:createDebugUnitTestCoverageReport
    python3 scripts/coverage-summary.py

CI appends the table to the job summary. The figures are JaCoCo's own totals, so they match the HTML reports; the app's
include the code that Hilt and Glide generate.
"""
import xml.etree.ElementTree as ET

REPORTS = {
    ":forum": "forum/build/reports/jacoco/test/jacocoTestReport.xml",
    ":hipda": "hipda/build/reports/coverage/test/debug/report.xml",
}


def percent(counters, kind):
    missed, covered = counters[kind]
    total = missed + covered
    return f"{100 * covered / total:.1f}% ({covered:,} of {total:,})"


print("### Unit test coverage\n")
print("| Module | Lines | Branches |")
print("|---|---|---|")
for module, path in REPORTS.items():
    root = ET.parse(path).getroot()
    counters = {c.get("type"): (int(c.get("missed")), int(c.get("covered"))) for c in root.findall("counter")}
    print(f"| `{module}` | {percent(counters, 'LINE')} | {percent(counters, 'BRANCH')} |")
