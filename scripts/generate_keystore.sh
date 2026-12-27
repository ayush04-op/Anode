#!/usr/bin/env bash
set -euo pipefail

KEYSTORE_PATH="${1:-anode-release.jks}"
ALIAS="${2:-anode}"

read -rsp "Enter keystore & key password: " PASS
echo

keytool -genkeypair \
  -v \
  -keystore "$KEYSTORE_PATH" \
  -storetype PKCS12 \
  -alias "$ALIAS" \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -storepass "$PASS" \
  -keypass "$PASS" \
  -dname "CN=Anode, OU=Mobile, O=Anode, L=Unknown, ST=Unknown, C=US"

echo
echo "Generated $KEYSTORE_PATH (alias: $ALIAS)"
echo "Base64 value for GitHub Secret KEYSTORE_BASE64:"
base64 -w 0 "$KEYSTORE_PATH" 2>/dev/null || base64 "$KEYSTORE_PATH"
echo
