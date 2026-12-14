#!/data/data/com.termux/files/usr/bin/bash
set -e

REPO_NAME="aion"
KEY_PASS="AionSecurePass2026!"
KEY_ALIAS="aion_release"

if [ ! -d ".git" ]; then
  echo ">>> Initializing Git repository..."
  git init -b main
fi

if ! git remote get-url origin >/dev/null 2>&1; then
  echo ">>> Creating public GitHub repository: $REPO_NAME ..."
  gh repo create "$REPO_NAME" --public --source=. --remote=origin || true
fi

if ! gh secret list 2>/dev/null | grep -q "KEYSTORE_BASE64"; then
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

  rm -f release.jks
fi

echo ">>> Committing and pushing AION v2.0 Complete Build..."
git add -A
git commit -m "feat: complete AION v2.0 with native llama.cpp, resumable model manager, memory RAG, offline voice, commands, SAF backup & in-app updater" || true
git push -u origin main

echo ">>> Watching GitHub Actions build..."
sleep 6
gh run watch

echo ">>> Downloading Signed Release APK to /storage/emulated/0/AION ..."
mkdir -p /storage/emulated/0/AION
gh release download --pattern "*-release-signed.apk" -D /storage/emulated/0/AION --clobber
ls -lh /storage/emulated/0/AION
