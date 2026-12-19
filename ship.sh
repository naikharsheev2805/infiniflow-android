#!/data/data/com.termux/files/usr/bin/sh
# Usage: sh ship.sh ~/storage/downloads/infiniflow-10.1.25.zip
# Replaces the repo contents with this zip and pushes. The push triggers GitHub to build the APK.
# The version comes from the build file in the zip. If it matches the last push, the version is bumped
# automatically: 10.1.25, 10.1.26 ... 10.1.99, then 10.2.1, 10.2.2 and so on.
# First run: clone your repo once, e.g.  git clone https://github.com/YOU/infiniflow-android ~/infiniflow-android

ZIP="$1"
REPO="$HOME/infiniflow-android"
TMP="$HOME/.infiniflow-unzip"
GRADLE="app/build.gradle.kts"

[ -f "$ZIP" ] || { echo "Zip not found: $ZIP"; exit 1; }
[ -d "$REPO/.git" ] || { echo "No repo at $REPO. Clone it first (see the comment at the top)."; exit 1; }

version_of() { grep -m1 'versionName' "$1" | sed 's/.*"\(.*\)".*/\1/'; }
code_of() { grep -m1 'versionCode' "$1" | sed 's/[^0-9]//g'; }

# The version the repo was last pushed with.
OLD=$(cd "$REPO" && git show HEAD:$GRADLE 2>/dev/null | grep -m1 'versionName' | sed 's/.*"\(.*\)".*/\1/')

rm -rf "$TMP" && mkdir -p "$TMP"
unzip -q -o "$ZIP" -d "$TMP" || { echo "Unzip failed"; exit 1; }
# Clear the old project first, so no files from the previous version are left behind. Keep .git.
find "$REPO" -mindepth 1 -maxdepth 1 ! -name .git -exec rm -rf {} +
cp -r "$TMP"/. "$REPO"/ || { echo "Copy failed"; exit 1; }
rm -rf "$TMP"

cd "$REPO" || exit 1
git add -A
if git diff --cached --quiet; then
  echo "No changes to push."
  exit 0
fi

VER=$(version_of "$GRADLE")
CODE=$(code_of "$GRADLE")
if [ -n "$OLD" ] && [ "$VER" = "$OLD" ]; then
  # Same version as the last push, so bump it. The patch number runs 1 to 99, then the middle
  # number goes up and the patch restarts at 1: 10.1.24 -> 10.1.25, 10.1.99 -> 10.2.1.
  MAJ=$(echo "$VER" | cut -d. -f1)
  MIN=$(echo "$VER" | cut -d. -f2)
  PAT=$(echo "$VER" | cut -d. -f3)
  PAT=$((PAT + 1))
  if [ "$PAT" -gt 99 ]; then PAT=1; MIN=$((MIN + 1)); fi
  NEW="$MAJ.$MIN.$PAT"
  NCODE=$((CODE + 1))
  sed -i "s/versionName = \"$VER\"/versionName = \"$NEW\"/; s/versionCode = $CODE\$/versionCode = $NCODE/" "$GRADLE"
  VER="$NEW"
  echo "Version bumped automatically to $VER (build $NCODE)."
else
  echo "Shipping version $VER as it is in the zip (build $CODE)."
fi

git add -A
git commit -m "InfiniFlow $VER: $(date '+%Y-%m-%d %H:%M')" || exit 1
git push || { echo "Push failed. Check your login or network."; exit 1; }
echo ""
echo "Pushed. Open the repo on GitHub > Actions and wait for 'Build APK' (about 5 min)."
echo "Then download the infiniflow-apk artifact and install it."
