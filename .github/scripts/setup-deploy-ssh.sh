#!/usr/bin/env bash
# Writes the SSH client files for the deploy host into <ssh-dir>, so that "ssh meetjyou-deploy" and
# "scp ... meetjyou-deploy:..." reach only the server whose public host key is DEPLOY_HOST_KEY.
#
# An empty host key must stop the deploy here: without a known key there is nothing to compare the
# server with. The key is stored under a fixed alias, so its secret holds only "<type> <base64>"
# (the server's /etc/ssh/ssh_host_ed25519_key.pub) and stays valid when DEPLOY_HOST is renamed.
set -euo pipefail

readonly HOST_ALIAS="meetjyou-deploy"

if [ "$#" -ne 1 ]; then
  echo "usage: $0 <ssh-dir>" >&2
  exit 2
fi
ssh_dir=$1

missing=0
for name in DEPLOY_HOST DEPLOY_USER SSH_PRIVATE_KEY DEPLOY_HOST_KEY; do
  value=${!name:-}
  if [ -z "${value//[[:space:]]/}" ]; then
    echo "Missing required secret: $name" >&2
    missing=1
  fi
done
if [ "$missing" -ne 0 ]; then
  exit 1
fi

read -r key_type key_body _ <<< "${DEPLOY_HOST_KEY//$'\r'/}"
if [ -z "$key_type" ] || [ -z "$key_body" ]; then
  echo "DEPLOY_HOST_KEY must be \"<key type> <base64 key>\"" >&2
  exit 1
fi

umask 077
mkdir -p "$ssh_dir"

# OpenSSH rejects a private key with CRLF line ends or without a final newline, and pasting a key
# into a secret can cause both.
private_key=$(printf '%s' "$SSH_PRIVATE_KEY" | tr -d '\r')
printf '%s\n' "$private_key" > "$ssh_dir/deploy_key"
printf '%s %s %s\n' "$HOST_ALIAS" "$key_type" "$key_body" > "$ssh_dir/deploy_known_hosts"

cat > "$ssh_dir/config" <<CONFIG
Host $HOST_ALIAS
  HostName $DEPLOY_HOST
  User $DEPLOY_USER
  IdentityFile "$ssh_dir/deploy_key"
  IdentitiesOnly yes
  BatchMode yes
  HostKeyAlias $HOST_ALIAS
  StrictHostKeyChecking yes
  UserKnownHostsFile "$ssh_dir/deploy_known_hosts"
  GlobalKnownHostsFile /dev/null
  ConnectTimeout 30
  ServerAliveInterval 30
  ServerAliveCountMax 4
CONFIG
