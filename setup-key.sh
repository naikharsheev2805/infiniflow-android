#!/data/data/com.termux/files/usr/bin/sh
# One-time setup: creates the app's signing key and prints the four values for GitHub.
# Safe to run twice: it never overwrites an existing key.

KEY="$HOME/infiniflow.jks"
PASSFILE="$HOME/infiniflow-password.txt"
B64="$HOME/infiniflow.b64"

if [ -f "$KEY" ] && [ -f "$PASSFILE" ]; then
  echo "A key already exists. Nothing was changed."
else
  echo "Creating the signing key. This takes a minute..."
  pkg install -y openjdk-21 >/dev/null 2>&1 || pkg install -y openjdk-17 >/dev/null 2>&1
  PASS=$(head -c 64 /dev/urandom | tr -dc 'A-Za-z0-9' | head -c 24)
  keytool -genkeypair -keystore "$KEY" -storepass "$PASS" -keypass "$PASS" \
    -alias infiniflow -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=InfiniFlow, O=InfiniFlow, C=IN" >/dev/null 2>&1 || { echo "Key creation failed. Install Java with: pkg install openjdk-21"; exit 1; }
  echo "$PASS" > "$PASSFILE"
  mkdir -p "$HOME/storage/downloads" 2>/dev/null
  cp "$KEY" "$HOME/storage/downloads/infiniflow-KEY-BACKUP.jks" 2>/dev/null
  cp "$PASSFILE" "$HOME/storage/downloads/infiniflow-KEY-PASSWORD.txt" 2>/dev/null
fi

base64 -w 0 "$KEY" > "$B64"
termux-clipboard-set < "$B64" 2>/dev/null && CLIP="(KEYSTORE_BASE64 is also on your clipboard)" || CLIP=""

echo ""
echo "=== Paste these 4 secrets into GitHub ==="
echo "Repo > Settings > Secrets and variables > Actions > New repository secret"
echo ""
echo "Name: KEYSTORE_BASE64"
echo "Value: the long text in $B64 $CLIP"
echo ""
echo "Name: KEYSTORE_PASSWORD"
echo "Value: $(cat "$PASSFILE")"
echo ""
echo "Name: KEY_ALIAS"
echo "Value: infiniflow"
echo ""
echo "Name: KEY_PASSWORD"
echo "Value: $(cat "$PASSFILE")"
echo ""
echo "Backup copies are in your Downloads folder. Keep them safe."
