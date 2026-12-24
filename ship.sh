#!/data/data/com.termux/files/usr/bin/sh
# Usage: sh ship.sh ~/storage/downloads/infiniflow-10_1_45.zip
# Replaces the repo contents with this zip and pushes. The push triggers GitHub to build the APK.
# Every push gets a new version, one more than the last push:
#   10.1.45 -> 10.1.46 ... 10.1.99 -> 10.2.0 -> 10.2.1 ... 10.2.99 -> 10.3.0 and so on.
# The version in the zip is used only if it is higher than the last push. Otherwise the script
# bumps the last pushed version. versionCode goes up by one on every push.
# First run: clone your repo once, e.g.  git clone https://github.com/YOU/infiniflow-android ~/infiniflow-android

ZIP="$1"
REPO="$HOME/infiniflow-android"
TMP="$HOME/.infiniflow-unzip"
GRADLE="app/build.gradle.kts"

[ -f "$ZIP" ] || { echo "Zip not found: $ZIP"; exit 1; }
[ -d "$REPO/.git" ] || { echo "No repo at $REPO. Clone it first (see the comment at the top)."; exit 1; }

# Get the latest from GitHub first. The offline model workflow writes its links into the manifest there.
(cd "$REPO" && git pull --rebase --autostash -q) || { echo "Could not update from GitHub. Check your network."; exit 1; }
MANIFEST="app/src/main/assets/models/manifest.json"
SAVED_MANIFEST="$HOME/.infiniflow-manifest.json"
(cd "$REPO" && git show "HEAD:$MANIFEST" > "$SAVED_MANIFEST" 2>/dev/null) || rm -f "$SAVED_MANIFEST"

version_of() { grep -m1 'versionName' "$1" | sed 's/.*"\(.*\)".*/\1/'; }
code_of() { grep -m1 'versionCode' "$1" | sed 's/[^0-9]//g'; }

# Turns "10.1.99" into "10.2.0" and "10.1.45" into "10.1.46".
bump() {
  MAJ=$(echo "$1" | cut -d. -f1)
  MIN=$(echo "$1" | cut -d. -f2)
  PAT=$(echo "$1" | cut -d. -f3)
  PAT=$((PAT + 1))
  if [ "$PAT" -gt 99 ]; then PAT=0; MIN=$((MIN + 1)); fi
  echo "$MAJ.$MIN.$PAT"
}

# Compares two versions like 10.1.45 and 10.2.0. Succeeds if the first is higher.
newer() {
  [ "$(printf '%s\n%s\n' "$1" "$2" | sort -t. -k1,1n -k2,2n -k3,3n | tail -1)" = "$1" ] && [ "$1" != "$2" ]
}

# The version and build number the repo was last pushed with.
OLD=$(cd "$REPO" && git show "@{u}:$GRADLE" 2>/dev/null | grep -m1 'versionName' | sed 's/.*"\(.*\)".*/\1/')
OLD_CODE=$(cd "$REPO" && git show "@{u}:$GRADLE" 2>/dev/null | grep -m1 'versionCode' | sed 's/[^0-9]//g')

rm -rf "$TMP" && mkdir -p "$TMP"
unzip -q -o "$ZIP" -d "$TMP" || { echo "Unzip failed"; exit 1; }
# Clear the old project first, so no files from the previous version are left behind. Keep .git.
find "$REPO" -mindepth 1 -maxdepth 1 ! -name .git -exec rm -rf {} +
cp -r "$TMP"/. "$REPO"/ || { echo "Copy failed"; exit 1; }
# Keep the model links the workflow wrote, so a push never erases them.
if [ -s "$SAVED_MANIFEST" ]; then cp "$SAVED_MANIFEST" "$REPO/$MANIFEST"; fi
rm -f "$SAVED_MANIFEST"
rm -rf "$TMP"

cd "$REPO" || exit 1
git add -A
if git diff --cached --quiet; then
  echo "No changes to push."
  exit 0
fi

ZIP_VER=$(version_of "$GRADLE")
if [ -n "$OLD" ]; then BASE="$OLD"; else BASE="$ZIP_VER"; fi
if [ -z "$OLD" ] || [ "$ZIP_VER" != "$OLD" ]; then
  NEW="$ZIP_VER"
else
  NEW=$(bump "$BASE")
fi
CODE=$(code_of "$GRADLE")
FILE_CODE=$CODE
[ -n "$OLD_CODE" ] && [ "$CODE" -le "$OLD_CODE" ] && CODE=$OLD_CODE
NCODE=$((CODE + 1))
[ -n "$OLD_CODE" ] && [ "$NCODE" -le "$OLD_CODE" ] && NCODE=$((OLD_CODE + 1))
sed -i "s/versionName = \"$ZIP_VER\"/versionName = \"$NEW\"/; s/versionCode = $FILE_CODE\$/versionCode = $NCODE/" "$GRADLE"
echo "Version: $OLD -> $NEW (build $NCODE)."

git add -A
git commit -m "InfiniFlow $NEW: $(date '+%Y-%m-%d %H:%M')" || exit 1
git push || { echo "Push failed. Check your login or network."; exit 1; }
echo ""
echo "Pushed. Open the repo on GitHub > Actions and wait for 'Build APK' (about 5 min)."
echo "Then download the infiniflow-apk artifact and install it."
