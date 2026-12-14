#!/data/data/com.termux/files/usr/bin/bash
set -e

REPO_NAME="aion"
KEY_PASS="AionSecurePass2026!"
KEY_ALIAS="aion_release"

echo ">>> Initializing Git repository..."
git init -b main

echo ">>> Creating public GitHub repository: $REPO_NAME ..."
gh repo create "$REPO_NAME" --public --source=. --remote=origin || true

echo ">>> Generating release keystore..."
keytool -genkey -v -keystore release.jks \
  -alias "$KEY_ALIAS" \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass "$KEY_PASS" -keypass "$KEY_PASS" \
  -dname "CN=AION, OU=Mobile, O=AION, L=India, S=Bihar, C=IN"

echo ">>> Uploading keystore secrets to GitHub Actions..."
base64 -w 0 release.jks | gh secret set KEYSTORE_BASE64
printf "%s" "$KEY_PASS" | gh secret set KEYSTORE_PASSWORD
printf "%s" "$KEY_ALIAS" | gh secret set KEY_ALIAS
printf "%s" "$KEY_PASS" | gh secret set KEY_PASSWORD

echo ">>> Removing local release.jks for security..."
rm -f release.jks

echo ">>> Committing and pushing to GitHub..."
git add -A
git commit -m "feat: initial AION Android offline-first project foundation"
git push -u origin main

echo ">>> Done! Watching GitHub Actions build..."
sleep 6
gh run watch
