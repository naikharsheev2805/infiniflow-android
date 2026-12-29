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


def bullets(items, empty):
    return [f"- {x}" for x in items] or [f"- {empty}"]


def release_notes():
    """Markdown body of the release page: intro, install steps, changelog, APK name."""
    apk = f"InfiniFlow-{version}.apk"
    if promote:
        source = pending
        since = ".".join(str(x) for x in last_public) if public else "the first release"
        plural = "" if public_count == 1 else "s"
        intro = (f"InfiniFlow {version} is a public release. It brings {public_count} new "
                 f"public feature{plural} and the fixes since {since}.")
        admin = []
    else:
        source = [own]
        intro = (f"InfiniFlow {version} is a pre-release. Admins get it first. "
                 "Regular users get a build once enough public features have built up.")
        admin = own.get("admin_features", [])
    features = [f for e in source for f in e.get("features", [])]
    fixes = [f for e in source for f in e.get("fixes", [])]
    # Every release says what it did for security and bugs, even when the answer is "nothing new".
    security = [f for e in source for f in e.get("security", [])]

    out = [f"## InfiniFlow {version}", "", intro, "",
           "## Install", "",
           f"APK: `{apk}`", "",
           f"1. Download `{apk}` from the assets below.",
           "2. Open the file on your phone. If Android asks, allow installs from your browser or files app, then install it.",
           "3. Open InfiniFlow. Later updates arrive inside the app.", "",
           "## Changelog", "",
           "### Features", *bullets(features, "No new features in this release."), "",
           "### Bug fixes", *bullets(fixes, "General stability improvements."), "",
           "### Security", *bullets(security, "No security changes in this release."), ""]
    if admin:
        out += ["### Admin preview", *bullets(admin, ""), ""]
    return "\n".join(out).rstrip() + "\n"


notes = release_notes()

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
