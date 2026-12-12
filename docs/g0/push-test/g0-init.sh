#!/bin/sh
# Start script of the throwaway ntfy server. On the first start it creates the two users and the token with
# random credentials and stores them in the data volume; then it starts the server. Nothing is printed to the
# log: read the credentials with the commands of the README.
set -eu

case "${NTFY_BASE_URL:-}" in
  ""|*CHANGE_ME*) echo "g0-init: G0_BASE_URL is not set (still CHANGE_ME)" >&2; exit 1 ;;
esac
case "${G0_BIND_ADDRESS:-}" in
  ""|*CHANGE_ME*) echo "g0-init: G0_BIND_ADDRESS is not set (still CHANGE_ME)" >&2; exit 1 ;;
  0.0.0.0|::|"[::]") echo "g0-init: G0_BIND_ADDRESS must be one address of this host, not every address" >&2; exit 1 ;;
esac

DATA=/var/lib/ntfy
CRED="$DATA/g0-credentials.txt"

random() {
  head -c 64 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c "$1"
}

if [ ! -f "$CRED" ]; then
  PHONE_PASSWORD="$(random 24)"
  CORE_PASSWORD="$(random 24)"
  # The user commands need the auth database, and only a running server creates it. Start the server once for
  # that (default access is deny-all and no user exists yet, so nobody can use it), then stop it again.
  if [ ! -f "$NTFY_AUTH_FILE" ]; then
    ntfy serve >/dev/null 2>&1 &
    BOOT_PID=$!
    i=0
    while [ ! -f "$NTFY_AUTH_FILE" ] && [ "$i" -lt 30 ]; do i=$((i + 1)); sleep 1; done
    kill "$BOOT_PID" 2>/dev/null || true
    wait "$BOOT_PID" 2>/dev/null || true
    if [ ! -f "$NTFY_AUTH_FILE" ]; then
      echo "g0-init: the server did not create its auth database" >&2
      exit 1
    fi
  fi
  # A start that died half way (users created, file not written) must not block the next start: the users are
  # removed first, and the credential file is written only when everything worked.
  ntfy user del phone >/dev/null 2>&1 || true
  ntfy user del core >/dev/null 2>&1 || true
  NTFY_PASSWORD="$PHONE_PASSWORD" ntfy user add phone
  NTFY_PASSWORD="$CORE_PASSWORD" ntfy user add core
  # The phone's distributor may only read push topics; the core may only write them.
  ntfy access phone 'up*' read-only
  ntfy access core 'up*' write-only
  TOKEN="$(ntfy token add --label g0-test core | grep -o 'tk_[a-z0-9]*' | head -n 1)"
  if [ -z "$TOKEN" ]; then
    echo "g0-init: could not read the generated token" >&2
    exit 1
  fi
  umask 077
  {
    echo "phone_user=phone"
    echo "phone_password=$PHONE_PASSWORD"
    echo "core_token=$TOKEN"
  } > "$CRED.tmp"
  mv "$CRED.tmp" "$CRED"
fi

exec ntfy serve
