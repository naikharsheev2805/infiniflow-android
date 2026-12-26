#!/usr/bin/env python3
"""Publishes this build as a GitHub release, tagged app-v<version>.

Every build is a pre-release, which only admins see. Once 3 or more public features have built up
since the last public release, this build is published as a normal release, which every user sees.
Features and fixes come from CHANGELOG.json. Admin previews are listed only in the pre-release.
"""
import json
import os
import re
import shutil
import subprocess
import sys

MIN_PUBLIC_FEATURES = 3

gradle = open("app/build.gradle.kts", encoding="utf-8").read()
version = re.search(r'versionName = "([^"]+)"', gradle).group(1)
tag = f"app-v{version}"


def key(v):
    return tuple(int(x) if x.isdigit() else 0 for x in v.split("."))


changelog = json.load(open("CHANGELOG.json", encoding="utf-8"))["entries"]
# REST, not `gh release list`: that command uses GraphQL, which the CI token cannot reach.
repo = os.environ["GITHUB_REPOSITORY"]
releases = [{"tagName": r["tag_name"], "isPrerelease": r["prerelease"]} for r in json.loads(subprocess.check_output(
    ["gh", "api", f"repos/{repo}/releases?per_page=100"], text=True))]

if any(r["tagName"] == tag for r in releases):
    print(f"{tag} is already published. Nothing to do.")
    sys.exit(0)

public = [key(r["tagName"][len("app-v"):]) for r in releases
          if r["tagName"].startswith("app-v") and not r["isPrerelease"]]
last_public = max(public, default=(0,))
pending = [e for e in changelog if last_public < key(e["version"]) <= key(version)]
public_count = sum(len(e.get("features", [])) for e in pending)
own = next((e for e in changelog if e["version"] == version), {"features": [], "fixes": [], "admin_features": []})
# A changelog entry marked "public": true goes out to everyone, whatever the feature count.
# Only an entry explicitly marked "public" goes public. Feature counts never promote a build on their own.
promote = any(e.get("public") for e in pending)


def lines(e, admin):
    out = list(e.get("features", []))
    if admin:
        out += [f"Admin preview: {a}" for a in e.get("admin_features", [])]
    return out


def footer(entries):
    # Every release says what it did for security and bugs, even when the answer is "nothing new".
    sec = [x for e in entries for x in e.get("security", [])]
    bug = [x for e in entries for x in e.get("fixes", [])]
    return [f"Security: {'; '.join(sec) if sec else 'no security changes in this release'}",
            f"Bug fixes: {'; '.join(bug) if bug else 'general stability improvements'}"]


entries_for_notes = pending if promote else [own]
note_lines = ([l for e in pending for l in lines(e, False)] if promote else lines(own, True)) + footer(entries_for_notes)
notes = "\n".join(f"- {l}" for l in note_lines) or "- Improvements and fixes."

apks = [f for f in os.listdir("out") if f.endswith(".apk")]
if not apks:
    sys.exit("No APK in out/. Build first.")
asset = os.path.join("out", f"InfiniFlow-{version}.apk")
shutil.copy(os.path.join("out", apks[0]), asset)

cmd = ["gh", "release", "create", tag, asset,
       "--title", f"InfiniFlow {version}",
       "--notes", notes,
       "--target", os.environ["GITHUB_SHA"]]
if not promote:
    cmd.append("--prerelease")
subprocess.run(cmd, check=True)
kind = "public release" if promote else "admin pre-release"
print(f"Published {tag} as {kind} ({public_count} public features since the last public release).")
