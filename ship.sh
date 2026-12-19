#!/data/data/com.termux/files/usr/bin/sh
# Usage: sh ship.sh ~/storage/downloads/infiniflow-2.1.1.zip
# Replaces the repo contents with this zip and pushes. The push triggers GitHub to build the APK.
# First run: clone your repo once, e.g.  git clone https://github.com/YOU/infiniflow-android ~/infiniflow-android

ZIP="$1"
REPO="$HOME/infiniflow-android"
TMP="$HOME/.infiniflow-unzip"

[ -f "$ZIP" ] || { echo "Zip not found: $ZIP"; exit 1; }
[ -d "$REPO/.git" ] || { echo "No repo at $REPO. Clone it first (see the comment at the top)."; exit 1; }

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
VER=$(grep -m1 "versionName" app/build.gradle.kts | sed 's/.*"\(.*\)".*/\1/')
git commit -m "InfiniFlow $VER: $(date '+%Y-%m-%d %H:%M')" || exit 1
git push || { echo "Push failed. Check your login or network."; exit 1; }
echo ""
echo "Pushed. Open the repo on GitHub > Actions and wait for 'Build APK' (about 5 min)."
echo "Then download the infiniflow-apk artifact and install it."
