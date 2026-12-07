#!/usr/bin/env bash
# Lintel for Facebook Portal, setup for macOS and Linux: connect to a Portal with adb, create settings,
# install the app, make it the home screen and, if you like, remove Facebook apps you don't use.
# Needs only bash and curl; it offers to fetch adb.
#
#   bash setup.sh [--apk my-build.apk] [--config config.json]
#
# With a Portal this computer already talks to, it can run without questions:
#
#   bash setup.sh --device <ip:port or serial> [--apk my-build.apk] [--config config.json]
#   bash setup.sh --device <ip:port or serial> --config config.json --pull-favourites
#                                                   only copy favourites from the Portal into the file
set -u

REPO=darksn0ww/lintel-portal
RELEASE=https://github.com/$REPO/releases/latest/download
PKG=io.github.darksn0ww.lintel
LISTENER=$PKG/$PKG.MediaListener
CACHE=${TVD_CACHE:-$HOME/.lintel-portal}
# SHA-256 of the certificate that signs published releases (also in the README).
SIGNER=968e4cb1a2a7f0c2831ac7c7f014c34a99d87559e0bc61ff30a6a5aad8943a39
AUTO="" # set by --device: ask nothing

# ---------- Looks ----------
# Colour only on a real terminal that wants it; symbols only where the locale can show them.
if [ -t 2 ] && [ -z "${NO_COLOR:-}" ] && [ "${TERM:-dumb}" != dumb ]; then
  BOLD=$'\033[1m' DIM=$'\033[2m' CYAN=$'\033[36m' GREEN=$'\033[32m' YELLOW=$'\033[33m' RED=$'\033[31m' OFF=$'\033[0m'
else
  BOLD="" DIM="" CYAN="" GREEN="" YELLOW="" RED="" OFF=""
fi
case ${LC_ALL:-${LC_CTYPE:-${LANG:-}}} in
  *[Uu][Tt][Ff]-8* | *[Uu][Tt][Ff]8*) TICK="✓" ARROW="›" DOT="•" RULE="────────────────────────────────────────────────" ;;
  *) TICK="OK" ARROW=">" DOT="-" RULE="------------------------------------------------" ;;
esac
STEP=0
STEPS=8

say() { echo "$*" >&2; }
ok() { say "  $GREEN$TICK$OFF $1"; }
warn() { say "  $YELLOW! $1$OFF"; }
die() { echo "$RED$*$OFF" >&2; exit 1; }
step() { # title
  if [ -n "$AUTO" ]; then printf '\n== %s\n' "$1" >&2; return; fi
  STEP=$((STEP + 1))
  printf '\n%s%s\n%s Step %s of %s%s  %s%s%s\n' "$DIM" "$RULE" "$OFF$CYAN" "$STEP" "$STEPS" "$OFF" "$BOLD" "$1" "$OFF" >&2
}
banner() {
  printf '\n%s  Lintel for Portal%s  setup\n%s%s%s\n' "$CYAN$BOLD" "$OFF" "$DIM" "$RULE" "$OFF" >&2
  say "  A calm, touch-friendly home screen for your Facebook Portal. You need this computer
  once: afterwards, settings and updates are handled on the Portal.
  Everything is backed up before it changes."
}

# ---------- Questions (read from the keyboard, even when the script is piped into bash) ----------

ask() { # question [default]
  local answer
  printf '%s%s%s%s: ' "$CYAN$ARROW$OFF " "$1" "${2:+ $DIM[$2]}" "$OFF" >&2
  IFS= read -r answer <&3 || die "
Stopped."
  printf '%s' "${answer:-${2:-}}"
}

secret() {
  local answer
  printf '%s%s %s(hidden)%s: ' "$CYAN$ARROW$OFF " "$1" "$DIM" "$OFF" >&2
  IFS= read -rs answer <&3 || die "
Stopped."
  echo >&2
  printf '%s' "$answer"
}

yes_no() { # question [y|n]
  local answer hint="(Y/n)"
  [ "${2:-y}" = n ] && hint="(y/N)"
  answer=$(ask "$1 $hint") || exit 1
  answer=${answer:-${2:-y}}
  case $answer in [Yy]*) return 0 ;; *) return 1 ;; esac
}

# ---------- adb ----------

find_adb() {
  local c
  for c in "${ADB:-}" "$(command -v adb || true)" "${ANDROID_HOME:-/nowhere}/platform-tools/adb" "$CACHE/platform-tools/adb"; do
    if [ -n "$c" ] && [ -x "$c" ]; then ADB=$c; return; fi
  done
  local os
  case $(uname -s) in
    Darwin) os=darwin ;;
    Linux) os=linux
      [ "$(uname -m)" = x86_64 ] || die "Install adb with your package manager (e.g. sudo apt install adb), then run this again." ;;
    *) die "On Windows use setup.ps1 instead." ;;
  esac
  [ -z "$AUTO" ] || die "adb wasn't found. Install it, or run without --device to be offered a download."
  say "adb (Google's Android tool) isn't installed."
  say "It can be downloaded from Google into $CACHE (licence: https://developer.android.com/studio/terms)."
  yes_no "Download it?" || die "Install adb, then run this again."
  command -v unzip >/dev/null || die "Please install unzip, then run this again."
  mkdir -p "$CACHE"
  curl -fL --progress-bar -o "$CACHE/platform-tools.zip" "https://dl.google.com/android/repository/platform-tools-latest-$os.zip" || die "Download failed."
  unzip -oq "$CACHE/platform-tools.zip" -d "$CACHE" && rm "$CACHE/platform-tools.zip"
  ADB=$CACHE/platform-tools/adb
}

adb_() { "$ADB" "$@" </dev/null 3<&- 2>&1; }
portal() { adb_ -s "$SERIAL" shell "$@" | tr -d '\r'; }

ask_port() { # question [default]
  local p
  while :; do
    p=$(ask "$1" "${2:-}") || exit 1
    case $p in
      '' | *[!0-9]*) say "  A port is a number, e.g. 37123." ;;
      *) printf '%s' "$p"; return ;;
    esac
  done
}



# The Portal itself has the last word on what it is. Nothing has been changed yet.
check_device() {
  local maker sdk model
  maker=$(portal getprop ro.product.manufacturer)
  model=$(portal getprop ro.product.model)
  sdk=$(portal getprop ro.build.version.sdk)
  case $sdk in
    '' | *[!0-9]*) ;;
    *) [ "$sdk" -ge 28 ] || die "This device's Android is too old (Lintel needs Android 9 or later). Nothing was changed." ;;
  esac
  if [ "$maker" != Facebook ] && [ "$maker" != Meta ]; then
    warn "This doesn't look like a Facebook Portal ($maker $model). This version is made for the
    Portal's touch screen; for a TV use Lintel itself: https://github.com/darksn0ww/lintel"
    yes_no "Carry on anyway?" n || die "Nothing was changed."
  fi
}


connect() {
  cat >&2 <<'TEXT'
  Plug the Portal into this computer with a USB cable and turn on USB debugging on the Portal
  (Settings > About: tap the build number seven times, then Developer options > USB debugging).
  Choose "Allow" on the Portal's screen when it asks about this computer.
  Already set up Wi-Fi debugging? Type the Portal's address instead, e.g. 192.168.1.50:5555
TEXT
  local pick state i devices
  while :; do
    devices=$(adb_ devices | sed 1d | awk '$2 == "device" {print $1}' | grep -v '^emulator' || true)
    if [ "$(printf '%s\n' "$devices" | grep -c .)" = 1 ]; then SERIAL=$devices; break; fi
    if [ -n "$devices" ]; then
      say "  More than one device is connected:"
      printf '%s\n' "$devices" | sed 's/^/    /' >&2
      SERIAL=$(ask "  Which one (copy its name)") || exit 1
      break
    fi
    pick=$(ask "  No device found. Plug it in and press Enter, or type an address to connect over Wi-Fi") || exit 1
    case $pick in
      '') ;;
      *[!A-Za-z0-9.:-]*) say "  That doesn't look like an address." ;;
      *) case $pick in *:*) ;; *) pick=$pick:5555 ;; esac
         adb_ connect "$pick" >/dev/null
         SERIAL=$pick
         break ;;
    esac
  done
  for i in 1 2 3 4 5 6 7 8 9 10 11 12; do
    state=$(adb_ -s "$SERIAL" get-state | tr -d '\r')
    if [ "$state" = device ]; then ok "Connected to $(portal getprop ro.product.model)."; return; fi
    case $state in *unauthorized*) say '  Choose "Allow" on the Portal (tick "Always allow from this computer")...' ;; esac
    sleep 2
  done
  die "Couldn't connect to $SERIAL. Check the cable and that USB debugging is on. Nothing was changed."
}

# Optional: lets this computer update the Portal later without a cable.
wifi_adb() {
  case $SERIAL in *:*) return 0 ;; esac # already over Wi-Fi
  say "
  Wi-Fi debugging lets this computer update the Portal later without a cable. Every restart of
  the Portal switches it off again, and while it is on anyone on your network could try to
  connect (the Portal asks you to allow each new computer). Skip it if you would rather not."
  yes_no "Turn on Wi-Fi debugging?" n || return 0
  local ip
  ip=$(portal ip -f inet addr show wlan0 | sed -n 's/.*inet \([0-9.]*\).*/\1/p' | head -1)
  adb_ -s "$SERIAL" tcpip 5555 >/dev/null
  sleep 2
  if [ -n "$ip" ]; then ok "On, until the Portal restarts: $ip:5555. Reserve that address for the Portal in your router."
  else warn "Switched on, but I couldn't read the Portal's address: it is in the Portal's Wi-Fi settings."; fi
}

# Facebook apps that run in the background and that most people never open. Each one is taken away for
# you only ("pm uninstall -k --user 0"), which keeps its data and is undone by restore.txt in the backup.
# Google's services, the setup app and system updates are never touched.
DEBLOAT="com.facebook.aloha.app.whatsapp:WhatsApp
com.facebook.aloha.app.messenger:Messenger
com.facebook.aloha.app.portalfeed:Portal feed (news and social)
com.facebook.aloha.app.storytime:Story Time
com.facebook.aloha.app.photobooth:Photo Booth
com.facebook.aloha.app.cameraeditor:Camera editor
com.facebook.alohaapps.contacts:Contacts (and so video calls)
com.facebook.portal.aiservice:AI service (Hey Portal and Smart Camera; the biggest saving)
com.android.quicksearchbox:Search box
com.android.traceur:System tracing
com.facebook.alohaapps.bugreporter:Bug reporter"

debloat() {
  step "Facebook apps"
  local line pkg label found="" removed=0
  say "  The Portal ships with Facebook apps that use memory and processor time all the time.
  These are on this Portal (nothing is deleted; $BOLD$BACKUP/restore.txt$OFF brings them back):
"
  while IFS= read -r line; do
    pkg=${line%%:*} label=${line#*:}
    if portal pm list packages "$pkg" | grep -q "^package:$pkg\$"; then
      say "    $DOT $label"
      found="$found $pkg"
    fi
  done <<EOF
$DEBLOAT
EOF
  if [ -z "$found" ]; then say "  None of them are installed."; return; fi
  say "
  1. Remove all of the above
  2. Choose one by one
  3. Keep them all"
  local choice
  choice=$(ask "Which?" 3) || exit 1
  [ "$choice" = 3 ] && return
  for pkg in $found; do
    label=$(printf '%s\n' "$DEBLOAT" | sed -n "s/^$pkg://p" | head -1)
    if [ "$choice" = 2 ] && ! yes_no "  Remove $label?" n; then continue; fi
    if portal pm uninstall -k --user 0 "$pkg" | grep -q Success; then
      echo "adb shell cmd package install-existing --user 0 $pkg" >>"$BACKUP/restore.txt"
      removed=$((removed + 1))
    else
      warn "Couldn't remove $label."
    fi
  done
  ok "Removed $removed. To bring one back: the lines in $BACKUP/restore.txt"
}

# ---------- Backup ----------

# Saves how the Portal (and this folder) were before anything changes, with commands to put it back.
backup() { # [settings file in use]
  local dir item ns name value path f
  dir=$PWD/lintel-backup-$(date +%Y%m%d-%H%M%S)
  BACKUP=$dir
  (umask 077 && mkdir "$dir") || die "Couldn't create $dir; nothing was changed."
  {
    echo "# To put the Portal back, connect with: adb connect $SERIAL (or plug it in)"
    echo "# then run the lines below. The first removes Lintel, its settings and sign-ins."
    echo "adb uninstall $PKG"
    for item in secure:enabled_notification_listeners secure:screensaver_enabled system:screen_off_timeout; do
      ns=${item%%:*} name=${item#*:}
      value=$(portal settings get "$ns" "$name")
      case $value in
        '') ;;
        null) echo "adb shell settings delete $ns $name" ;;
        *) echo "adb shell \"settings put $ns $name '$value'\"" ;;
      esac
    done
  } >"$dir/restore.txt" || die "Couldn't write the backup; nothing was changed."
  portal pm list packages >"$dir/packages.txt"
  path=$(portal pm path $PKG | sed -n 's/^package://p' | head -1)
  INSTALLED=$path
  if [ -n "$path" ]; then
    adb_ -s "$SERIAL" pull "$path" "$dir/previous-app.apk" >/dev/null || die "Couldn't back up the installed app; nothing was changed."
    echo "# The version you had is previous-app.apk: after uninstalling, adb install previous-app.apk" >>"$dir/restore.txt"
  fi
  for f in "$PWD/config.json" "$PWD/wallpaper.img" "${1:-}"; do
    [ -n "$f" ] && [ -f "$f" ] || continue
    name=$(basename "$f")
    # A second file of the same name, from somewhere else, gets its own.
    if [ -e "$dir/$name" ] && ! cmp -s "$f" "$dir/$name"; then name=settings-used-$name; fi
    cp "$f" "$dir/$name" || die "Couldn't copy $f; nothing was changed."
  done
  ok "Saved to $dir"
  warn "It can hold your tokens and private links. Don't share or sync it."
}

# ---------- App ----------

download_apk() { # folder
  say "  Downloading the latest release..."
  curl -fsSL -o "$1/lintel-portal.apk" "$RELEASE/lintel-portal.apk" &&
    curl -fsSL -o "$1/SHA256SUMS.txt" "$RELEASE/SHA256SUMS.txt" ||
    die "Download failed. Download the APK yourself and use --apk."
  grep -q "^$(sha256 <"$1/lintel-portal.apk") .*lintel-portal.apk" "$1/SHA256SUMS.txt" ||
    die "The download doesn't match its published checksum; nothing was installed."
  signed_by_us "$1/lintel-portal.apk" || die "The download isn't signed with this project's key; nothing was installed."
  ok "Checksum and signature are right."
}

# ---------- Signature ----------

sha256() { if command -v shasum >/dev/null; then shasum -a 256; else sha256sum; fi | cut -d' ' -f1; }
number() { od -An -j "$2" -N "$3" -tu"$3" "$1" | tr -d ' \n'; } # file offset bytes: a little-endian number

# Fails unless the APK has a v2 signature (which every supported Android checks) with the published
# certificate, and any v3 or v3.1 entry names the same one. It reads the APK Signing Block; Android
# itself checks, at install, that the signature matches that certificate.
signed_by_us() { # apk
  local f=$1 size eocd cd block pos end len id signer signers_end cert_at digests v2=0 sum
  size=$(($(wc -c <"$f")))
  eocd=$((size - 22))
  [ "$eocd" -gt 0 ] && [ "$(number "$f" $eocd 4)" = 101010256 ] && [ "$(number "$f" $((eocd + 20)) 2)" = 0 ] || return 1
  cd=$(number "$f" $((eocd + 16)) 4)
  [ "$(tail -c +$((cd - 15)) "$f" | head -c 16)" = "APK Sig Block 42" ] || return 1
  len=$(number "$f" $((cd - 24)) 8)
  block=$((cd - len - 8))
  [ "$block" -ge 0 ] && [ "$(number "$f" $block 8)" = "$len" ] || return 1
  pos=$((block + 8))
  end=$((cd - 24))
  while [ "$pos" -lt "$end" ]; do
    len=$(number "$f" $pos 8)
    [ "$len" -ge 4 ] && [ "$len" -le $((end - pos)) ] || return 1
    id=$(number "$f" $((pos + 8)) 4)
    case $id in
      1896449818 | 4031998144 | 462663009) # signature schemes v2, v3 and v3.1
        signer=$((pos + 16))
        signers_end=$((signer + $(number "$f" $((pos + 12)) 4)))
        [ "$signers_end" -le $((pos + 8 + len)) ] || return 1
        while [ "$signer" -lt "$signers_end" ]; do
          digests=$(number "$f" $((signer + 8)) 4)
          cert_at=$((signer + 12 + digests + 4)) # past the digests and the certificate list's length
          sum=$(tail -c +$((cert_at + 5)) "$f" | head -c "$(number "$f" $cert_at 4)" | sha256)
          [ "$sum" = "$SIGNER" ] || return 1
          [ "$id" != 1896449818 ] || v2=$((v2 + 1))
          signer=$((signer + 4 + $(number "$f" $signer 4)))
        done ;;
    esac
    pos=$((pos + 8 + len))
  done
  [ "$v2" -gt 0 ]
}

# ---------- Settings ----------

json() { printf '"%s"' "$(printf '%s' "$1" | tr -d '\000-\037' | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g')"; }
add() { # object-so-far key raw-json-value
  printf '%s%s%s:%s' "$1" "${1:+,}" "$(json "$2")" "$3"
}
field() { sed -n "s/.*\"$1\": *\"\\([^\"]*\\)\".*/\\1/p"; } # a string value from one line of JSON
urlencode() {
  local s=$1 i c out=""
  local LC_ALL=C
  for ((i = 0; i < ${#s}; i++)); do
    c=${s:i:1}
    case $c in [A-Za-z0-9._~-]) out+=$c ;; *) out+=$(printf '%%%02X' "'$c") ;; esac
  done
  printf '%s' "$out"
}

location() {
  local town results n choice line home_option=""
  if [ -n "${HOMEASSISTANT:-}" ]; then home_option="
  3. Home Assistant's home location (exact; Home Assistant is set up further down)"; fi
  say "
Weather location
  1. A town you choose
  2. Automatic, from your internet connection (the Portal's public IP address goes to geojs.io)$home_option"
  choice=$(ask "Which?" 1) || exit 1
  local home=""
  # Only offered with Home Assistant: without it there is no home location to read.
  if [ "$choice" = 3 ] && [ -n "${HOMEASSISTANT:-}" ]; then home=1; fi
  while :; do
    town=""
    if [ -n "$home" ]; then
      town=$(ask "  A town to use if Home Assistant can't be reached (blank for none)") || exit 1
    elif [ "$choice" != 2 ]; then
      town=$(ask "  Town (blank for automatic)") || exit 1
    fi
    if [ -z "$town" ]; then
      if [ -n "$home" ]; then C=$(add "$C" location '"home"'); else C=$(add "$C" location '"auto"'); fi
      return 0
    fi
    results=$(curl -fsS -m 10 "https://geocoding-api.open-meteo.com/v1/search?count=5&name=$(urlencode "$town")" |
      awk '{gsub(/\{"id":/, "\n"); print}' | grep '"latitude"')
    if [ -z "$results" ]; then say "  Nothing found; try a nearby town."; continue; fi
    n=0
    while IFS= read -r line; do
      n=$((n + 1))
      say "  $n. $(echo "$line" | field name), $(echo "$line" | field admin1), $(echo "$line" | field country)"
    done <<<"$results"
    choice=$(ask "  Which one?" 1) || exit 1
    case $choice in '' | *[!0-9]*) continue ;; esac
    line=$(sed -n "${choice}p" <<<"$results")
    [ -n "$line" ] || continue
    C=$(add "$C" place "$(json "$(echo "$line" | field name)")")
    C=$(add "$C" latitude "$(echo "$line" | sed -n 's/.*"latitude": *\([-0-9.]*\).*/\1/p')")
    C=$(add "$C" longitude "$(echo "$line" | sed -n 's/.*"longitude": *\([-0-9.]*\).*/\1/p')")
    if [ -n "$home" ]; then C=$(add "$C" location '"home"'); fi
    return 0
  done
}

wallpaper() { # folder the settings are saved in
  local choice v
  say "
Wallpaper
  1. Random photos from Unsplash (needs a free access key)
  2. Your own picture: a file on this computer, or a web link
  3. Plain background"
  choice=$(ask "Which?" 1) || exit 1
  case $choice in
    1) v=$(secret "  Unsplash access key (blank for a plain background)") || exit 1
       [ -n "$v" ] && C=$(add "$C" unsplashKey "$(json "$v")") ;;
    2) while :; do
         v=$(ask "  File path or https:// link (blank to skip)") || exit 1
         [ -n "$v" ] || return 0
         case $v in http://* | https://*) C=$(add "$C" wallpaper "$(json "$v")"); return 0 ;; esac
         # Dragging a file onto the terminal adds quotes or backslashes.
         v=${v%"${v##*[![:space:]]}"}
         v=${v#[\'\"]}; v=${v%[\'\"]}
         [ -f "$v" ] || v=$(printf '%s' "$v" | sed 's/\\\(.\)/\1/g')
         case $v in "~/"*) v=$HOME/${v#??} ;; esac
         case $v in
           *.[Jj][Pp][Gg] | *.[Jj][Pp][Ee][Gg] | *.[Pp][Nn][Gg] | *.[Ww][Ee][Bb][Pp]) ;;
           *) say "  Use a .jpg, .png or .webp picture."; continue ;;
         esac
         if [ -f "$v" ] && cp "$v" "$1/wallpaper.img"; then C=$(add "$C" wallpaper '"file"'); return 0; fi
         say "  Can't read that file."
       done ;;
  esac
  return 0
}

# Numbered menu of entity IDs; prints the chosen ones, one per line.
pick() { # title ids [several]
  local title=$1 ids=$2 answer n
  [ -n "$ids" ] || return 0
  say "
  $title"
  awk '{printf "   %2d. %s\n", NR, $0}' <<<"$ids" >&2
  if [ -n "${3:-}" ]; then answer=$(ask "  Numbers separated by commas, or blank for none") || exit 1
  else answer=$(ask "  Number, or blank for none") || exit 1; fi
  for n in $(printf '%s' "$answer" | tr -c '0-9' ' '); do
    sed -n "${n}p" <<<"$ids"
    [ -n "${3:-}" ] || break
  done
}

ha_get() { # url token; the token goes through stdin so it isn't visible in the process list
  printf 'header = "Authorization: Bearer %s"\n' "$2" | curl -fsS -m 10 -K - "$1"
}

home_assistant() {
  say "
  In Home Assistant, make a user for the Portal with Administrator off, sign in as it,
  and create a token under Security > Long-lived access tokens."
  local url token states all
  while :; do
    url=$(ask "  Home Assistant address, e.g. http://192.168.1.10:8123") || exit 1
    url=${url%/}
    token=$(secret "  Long-lived access token") || exit 1
    states=$(ha_get "$url/api/states" "$token") && break
    say "  Couldn't read Home Assistant. Check the address and token."
    yes_no "  Try again?" || return 0
  done
  all=$(echo "$states" | grep -o '"entity_id": *"[^"]*"' | sed 's/.*: *"//; s/"$//' | sort)
  of() { grep -E "^($1)\." <<<"$all" | grep -E "${2:-.}"; }

  local h="" v list d devices="" maps=""
  h=$(add "$h" url "$(json "$url")")
  h=$(add "$h" token "$(json "$token")")
  v=$(pick "Thermostat for the heating card" "$(of climate)")
  if [ -n "$v" ]; then
    h=$(add "$h" climate "$(json "$v")")
    v=$(pick "Room temperature sensor (optional)" "$(of sensor temperature)")
    [ -n "$v" ] && h=$(add "$h" temperature "$(json "$v")")
    v=$(pick "Humidity sensor (optional)" "$(of sensor humidity)")
    [ -n "$v" ] && h=$(add "$h" humidity "$(json "$v")")
  fi
  v=$(pick "Robot vacuum for the smart home panel" "$(of vacuum)")
  if [ -n "$v" ]; then
    h=$(add "$h" vacuum "$(json "$v")")
    v=$(pick "Its battery sensor (optional)" "$(of sensor battery)")
    [ -n "$v" ] && h=$(add "$h" battery "$(json "$v")")
    list=$(pick "Vacuum maps to show, one per floor (optional)" "$(of image)" several)
    for d in $list; do maps="$maps${maps:+,}$(json "$d")"; done
    if [ -n "$maps" ]; then
      h=$(add "$h" maps "[$maps]")
      v=$(pick "Which one names the floor in use? (optional)" "$(of select selected_map)")
      [ -n "$v" ] && h=$(add "$h" mapSelect "$(json "$v")")
      case $maps in *,*)
        v=$(pick "Only one dock? Pick its floor, shown while docked (blank if each floor has a dock)" "$list")
        [ -n "$v" ] && h=$(add "$h" dockMap "$(json "$v")") ;;
      esac
    fi
  fi
  list=$(pick "Cameras to show from Home Assistant (you can add RTSP links after)" "$(of camera)" several)
  for d in $list; do
    v=$(ask "  Name for $d" "$(echo "${d#*.}" | sed 's/_[a-z]*_resolution_channel.*//' | tr _ ' ')") || exit 1
    HA_CAMERAS="$HA_CAMERAS${HA_CAMERAS:+,}{$(add "$(add "" name "$(json "$v")")" entity "$(json "$d")")}"
  done
  list=$(pick "Plugs and lights the Portal may switch" "$(of 'light|switch|fan|input_boolean')" several)
  for d in $list; do
    v=$(ask "  Name for $d" "$(echo "${d#*.}" | tr _ ' ')") || exit 1
    devices="$devices${devices:+,}{$(add "$(add "" name "$(json "$v")")" entity "$(json "$d")")}"
  done
  [ -n "$devices" ] && h=$(add "$h" devices "[$devices]")
  C=$(add "$C" homeAssistant "{$h}")
}

nest() {
  say "
  Nest is experimental. You need your own Google Device Access project (see the README)."
  local project client key query pasted code tokens refresh access
  project=$(ask "  Device Access project ID") || exit 1
  client=$(ask "  OAuth client ID") || exit 1
  key=$(secret "  OAuth client secret") || exit 1
  query="redirect_uri=https%3A%2F%2Fwww.google.com&access_type=offline&prompt=consent&client_id=$(urlencode "$client")&response_type=code&scope=https%3A%2F%2Fwww.googleapis.com%2Fauth%2Fsdm.service"
  say "
  Open this, choose your home and thermostat, and allow access:

  https://nestservices.google.com/partnerconnections/$project/auth?$query
"
  pasted=$(ask "  Paste the address of the google.com page you end up on") || exit 1
  code=$(printf '%s' "$pasted" | sed -n 's/.*[?&]code=\([^&]*\).*/\1/p' | sed 's/%2F/\//g')
  [ -n "$code" ] || { say "  No code in that address; Nest not added."; return 0; }
  tokens=$(printf 'data-urlencode = "client_secret=%s"\n' "$key" | curl -fsS -m 15 -K - \
    --data-urlencode "client_id=$client" --data-urlencode "code=$code" \
    --data-urlencode "grant_type=authorization_code" --data-urlencode "redirect_uri=https://www.google.com" \
    https://www.googleapis.com/oauth2/v4/token | tr -d '\n') || { say "  Google refused the code; Nest not added."; return 0; }
  refresh=$(echo "$tokens" | field refresh_token)
  access=$(echo "$tokens" | field access_token)
  [ -n "$refresh" ] || { say "  Google sent no refresh token; Nest not added."; return 0; }
  # Google only finishes linking after the device list has been requested once.
  ha_get "https://smartdevicemanagement.googleapis.com/v1/enterprises/$project/devices" "$access" >/dev/null || true
  local n=""
  n=$(add "$n" projectId "$(json "$project")")
  n=$(add "$n" clientId "$(json "$client")")
  n=$(add "$n" clientSecret "$(json "$key")")
  n=$(add "$n" refreshToken "$(json "$refresh")")
  C=$(add "$C" nest "{$n}")
}

# What the Portal wants whatever it is asked: an All apps button, and the dimmed screensaver after five minutes.
portal_defaults() {
  C=$(add "$C" allAppsButton true)
  C=$(add "$C" ambientScreen true)
  C=$(add "$C" ambientMinutes 5)
}

create_config() { # path
  say "  Leave anything blank to skip it."
  C=""
  portal_defaults
  location
  local v name url hd calendars="" cameras="" camera
  HA_CAMERAS=""
  wallpaper "$(dirname "$1")"
  say "
Calendar widget
  1. A plain calendar showing this month
  2. Upcoming events from your web calendars"
  v=$(ask "Which?" 1) || exit 1
  while [ "$v" != 1 ]; do
    v=$(ask "  Calendar link, webcal:// or https:// .ics (blank when done)") || exit 1
    [ -n "$v" ] || break
    calendars="$calendars${calendars:+,}$(json "$v")"
    v=more
  done
  C=$(add "$C" calendars "[$calendars]")
  if [ -n "${HOMEASSISTANT:-}" ]; then
    home_assistant
  else
    say "
Heating (read-only without Home Assistant)
  1. None
  2. Straight from tado
  3. Straight from Google Nest (experimental)"
    case $(ask "Which?" 1) in
      2) C=$(add "$C" tado true)
         C=$(add "$C" tadoZone "$(json "$(ask "  Room name (blank for the first)")")")
         say "  After installing, tap the heating card on the Portal to sign in." ;;
      3) nest ;;
    esac
  fi
  cameras=$HA_CAMERAS
  say "
Cameras by RTSP link${HA_CAMERAS:+ (as well as those from Home Assistant)}"
  while :; do
    name=$(ask "Camera name (blank when done)") || exit 1
    [ -n "$name" ] || break
    url=$(ask "  Low quality RTSP link (for the tile)") || exit 1
    hd=$(ask "  High quality link for full screen (optional)") || exit 1
    [ -n "$url" ] || continue
    camera=$(add "$(add "" name "$(json "$name")")" url "$(json "$url")")
    [ -n "$hd" ] && camera=$(add "$camera" hd "$(json "$hd")")
    cameras="$cameras${cameras:+,}{$camera}"
  done
  C=$(add "$C" cameras "[$cameras]")
  save_config "$1"
  ok "Saved to $1. It holds private links and keys: don't share it."
}

save_config() { # path: writes the answers gathered in C
  (umask 077 && printf '{%s}\n' "$C" >"$1") || die "Couldn't write $1"
  chmod 600 "$1"
}

# Sets HOMEASSISTANT, after saying what each choice gives and costs.
choose_home_assistant() {
  say "
  Home Assistant is a free smart home server. Lintel works with or without it:

                                        With         Without
  Weather, calendar, apps, now playing  yes          yes
  Camera pictures and full screen       yes          yes
  Heating on the home screen            yes          tado or Nest only
  Changing the temperature              yes          no
  Next scheduled temperature (tado)     yes          no
  Vacuum, lights and plugs              yes          no
  Doorbell and motion pop-ups           yes          no
  Quicker, lighter camera thumbnails    yes          no
  Cameras picked from a list, no links  yes          no

  With it: you need a Home Assistant server that the Portal can reach, and a token for it.
  Without it: tado allows about 100 requests a day, so readings are less frequent;
  Google Nest is experimental and needs your own Google developer project.

  1. Set up with Home Assistant
  2. Set up without it"
  case $(ask "Which?" 2) in 1) HOMEASSISTANT=1 ;; *) HOMEASSISTANT="" ;; esac
}

# Where the settings come from. Sets config (a file to send, or empty) and GENERATED (made by us).
choose_settings() {
  step "Settings"
  GENERATED=""
  if [ -n "$config" ]; then ok "Using $config"; return; fi
  if [ -f config.json ] && yes_no "Use the config.json in this folder?"; then config=config.json; return; fi
  local choice
  if [ -n "$INSTALLED" ]; then
    say "
  1. Keep the settings on the Portal, and change them from your phone (recommended)
  2. Answer the questions again here, which replaces them"
  else
    say "
  1. Set up from your phone once it's installed: a short guide asks there (recommended)
  2. Answer the questions here instead (needed for Google Nest, or tado without Home Assistant)"
  fi
  choice=$(ask "Which?" 1) || exit 1
  # Keeping what's on the Portal: nothing to decide.
  if [ "$choice" != 2 ] && [ -n "$INSTALLED" ]; then return; fi
  if [ "$choice" = 2 ]; then
    choose_home_assistant
    if [ -e config.json ]; then yes_no "Overwrite the existing config.json?" n || die "Nothing changed."; fi
    create_config "$PWD/config.json"
    config=$PWD/config.json GENERATED=1
  else
    say "
  Nothing else to answer about settings here: on the Portal, choose Settings from phone and a short
  guide asks for the rest."
    C=""
    portal_defaults
    SCRATCH=$(mktemp -d) || die "Couldn't make a temporary folder."
    config=$SCRATCH/config.json GENERATED=1
    save_config "$config"
  fi
}

# How new releases arrive: sets UPDATES to auto, manual or off.
choose_updates() {
  step "Updates"
  if [ -n "$config" ] && [ -z "$GENERATED" ]; then # your own file decides
    if wants_auto_update "$config"; then UPDATES=auto; else UPDATES=manual; fi
    ok "Your settings file says: $([ $UPDATES = auto ] && echo "install automatically" || echo "just tell me")."
    return
  fi
  say "
  1. Install them automatically while the screensaver is on
  2. Tell me, and I'll choose Update on the Portal
  3. Don't check"
  case $(ask "Which?" 2) in 1) UPDATES=auto ;; 3) UPDATES=off ;; *) UPDATES=manual ;; esac
  if [ -z "$config" ]; then
    say "  Your settings on the Portal are being kept: change this from Settings from phone."
    return
  fi
  local flag=""
  case $UPDATES in auto) flag='"autoUpdate":true' ;; off) flag='"updateCheck":false' ;; esac
  [ -z "$flag" ] && return
  # Our own freshly written file: add the answer to it.
  local rest
  rest=$(sed '1s/^{//' "$config")
  [ "$rest" = "}" ] || flag="$flag,"
  printf '{%s%s\n' "$flag" "$rest" >"$config"
}


# ---------- Updates ----------

wants_auto_update() { [ -n "${1:-}" ] && grep -Eq '"autoUpdate"[[:space:]]*:[[:space:]]*true' "$1"; }
may_install() { portal cmd appops get $PKG REQUEST_INSTALL_PACKAGES | grep -q 'REQUEST_INSTALL_PACKAGES: allow'; }
ALLOW_HINT="cmd appops set $PKG REQUEST_INSTALL_PACKAGES allow"

# Only ever with a typed yes: it lets the app install software on the Portal.
allow_updates() { # settings file
  wants_auto_update "${1:-}" || [ "${UPDATES:-off}" != off ] || return 0
  if wants_auto_update "${1:-}" && [ "$(portal getprop ro.build.version.sdk)" -lt 31 ] 2>/dev/null; then
    warn "This Portal's Android is too old to update by itself. Choose Update on the Portal instead."
    UPDATES=manual
  fi
  may_install && return 0
  say "
  ${BOLD}Install its own updates$OFF
  Android's permission to install apps. Android only accepts an update signed with the same
  key as the installed app."
  if yes_no "Allow it on this Portal?" n; then
    portal cmd appops set $PKG REQUEST_INSTALL_PACKAGES allow >/dev/null
    if may_install; then ok "Allowed."; else warn "That didn't work. The Portal will ask when you update."; fi
  else
    say "  Not allowed. The Portal will ask when you first choose Update."
  fi
}


may_listen() { portal settings get secure enabled_notification_listeners | grep -q "$LISTENER"; }

# Allows notification access. The TV can take a moment to say so, so wait before judging.
allow_listener() {
  portal cmd notification allow_listener $LISTENER >/dev/null
  local i
  for i in 1 2 3 4 5; do
    may_listen && return 0
    sleep 1
  done
  return 1
}

# Makes Lintel the Portal's home screen, then asks about the two things it can be allowed to do.
grant_access() { # settings file
  step "Home screen and access"
  portal cmd package set-home-activity $PKG/.MainActivity >/dev/null
  if home_is_lintel; then ok "Lintel is the home screen."
  else warn "Couldn't set it. Press the Portal's Home button and, if asked, choose Lintel and Always."; fi

  say "
  ${BOLD}Notification access$OFF
  For Continue watching, Now playing and the screensaver's music controls: it shows what's
  playing. Lintel doesn't read your notifications."
  if restart_listener; then ok "Already allowed."
  elif yes_no "Allow it?"; then
    if allow_listener; then ok "Allowed."; else warn "That didn't work. Run this again, or do without those features."; fi
  fi

  allow_updates "${1:-}"
}

home_is_lintel() {
  portal cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1 | grep -q "^$PKG/"
}

# What happens from now on, so this computer can be put away.
finished() {
  local how
  case ${UPDATES:-manual} in
    auto) how="install themselves during the screensaver" ;;
    off) how="not checked" ;;
    *) how="a notice appears; choose Update in the Apps row" ;;
  esac
  printf '\n%s%s%s\n  %s%s Done.%s You shouldn\x27t need this computer again.\n\n' "$DIM" "$RULE" "$OFF" "$GREEN$BOLD" "$TICK" "$OFF" >&2
  say "  $DOT Settings    All apps > Settings from phone (the first time, it guides you)
  $DOT Favourites  press and hold an app, then use the arrows
  $DOT Screensaver tap the clock to start it; tap the weather, calendar or music on it to open them
  $DOT Updates     $how"
  say "
  Now turn USB debugging off on the Portal if you won't use it again (Developer options).
  $DIM(Leave it on if you set up Wi-Fi debugging.)$OFF"
}

# ---------- Install ----------

start_app() { portal am start -n $PKG/.MainActivity >/dev/null; }

# The part between the brackets of "key": [ ... ] in JSON with its spaces removed.
array_of() { printf '%s' "$1" | sed -n "s/.*\"$2\":\[\([^]]*\)\].*/\1/p"; }

# Writes favourites rearranged on the Portal back into a settings file, unless the file's own list
# has been changed since: then the file wins, as it does on the Portal.
pull_favourites() { # config file
  local saved base list mine updated
  saved=$(portal cat /sdcard/Android/data/$PKG/files/favourites.json | tr -d '\n\r') # written without spaces
  case $saved in *'"list":['*) ;; *) return 0 ;; esac
  base=$(array_of "$saved" config)
  list=$(array_of "$saved" list)
  mine=$(array_of "$(tr -d ' \n\r\t' <"$1")" favourites)
  [ "$mine" = "$base" ] && [ "$list" != "$base" ] || return 0
  # It comes from the Portal, so accept package names and nothing else.
  printf '%s\n' "$list" | grep -Eq '^("[A-Za-z0-9_.]+"(,"[A-Za-z0-9_.]+")*)?$' || return 0
  updated=$(awk -v list="$list" '
    { text = text $0 "\n" }
    END {
      if (match(text, /"favourites"[ \t\n]*:[ \t\n]*\[[^]]*\]/))
        text = substr(text, 1, RSTART - 1) "\"favourites\": [" list "]" substr(text, RSTART + RLENGTH)
      else if (match(text, /\{/))
        text = substr(text, 1, RSTART) "\n  \"favourites\": [" list "]," substr(text, RSTART + 1)
      printf "%s", text
    }' "$1")
  printf '%s\n' "$updated" >"$1" && say "  Copied your favourites from the Portal into $1"
}

push_config() {
  pull_favourites "$1"
  local dest=/sdcard/Android/data/$PKG/files
  portal mkdir -p $dest >/dev/null
  if grep -q '"wallpaper": *"file"' "$1"; then
    local picture
    picture=$(dirname "$1")/wallpaper.img
    if [ -f "$picture" ]; then adb_ -s "$SERIAL" push "$picture" $dest/wallpaper >/dev/null || say "  Couldn't copy the wallpaper."
    else say "  No wallpaper.img next to the settings; keeping what's on the Portal."; fi
  fi
  adb_ -s "$SERIAL" push "$1" $dest/config.json >/dev/null || die "Couldn't copy the settings to the Portal."
  portal am force-stop $PKG >/dev/null # the app moves the file into private storage when it starts
  sleep 1
  start_app
  sleep 4
  if portal ls $dest | grep -q config.json; then say "  Settings NOT imported: check config.json for mistakes. The Portal keeps its old ones."
  else say "  Settings imported."; fi
}


fetch_apk() { # sets apk to a checked download
  WORK=$(mktemp -d) || die "Couldn't make a temporary folder."
  trap 'rm -rf "$WORK"' EXIT
  download_apk "$WORK"
  apk=$WORK/lintel-portal.apk
}

install_app() { # apk
  [ -z "$AUTO" ] || step "Installing"
  local result
  result=$(adb_ -s "$SERIAL" install -r "$1")
  case $result in
    *Success*) ;;
    *INSTALL_FAILED_VERSION_DOWNGRADE*) die "$result
A newer version is already installed. To go back, uninstall it first (this removes its
settings and sign-ins): adb uninstall $PKG" ;;
    *UPDATE_INCOMPATIBLE*) die "$result
The installed copy was signed with a different key. Uninstall it first (this removes its
settings and sign-ins): adb uninstall $PKG" ;;
    *) die "Install failed: $result" ;;
  esac
  portal cmd package compile -m speed -f $PKG >/dev/null
  start_app # a freshly installed app's services won't bind until it has run once
  sleep 3
}

# Restarts "Continue watching" if it was already allowed; fails if it never was.
restart_listener() {
  portal settings get secure enabled_notification_listeners | grep -q $LISTENER || return 1
  portal cmd notification disallow_listener $LISTENER >/dev/null
  sleep 1
  allow_listener
}

unattended() { # apk config pull-only
  local apk=$1
  find_adb
  case $SERIAL in *:*) adb_ connect "$SERIAL" >/dev/null ;; esac
  [ "$(adb_ -s "$SERIAL" get-state | tr -d '\r')" = device ] || die "Can't connect to $SERIAL. Run without --device to be guided."
  if [ -n "$3" ]; then
    pull_favourites "$2"
    return
  fi
  [ -n "$apk" ] || fetch_apk
  install_app "$apk"
  [ -z "$2" ] || push_config "$2"
  portal cmd package set-home-activity $PKG/.MainActivity >/dev/null
  restart_listener || true
  start_app
  home_is_lintel && say "home screen: Lintel" || say "home screen: NOT set. Press Home on the Portal and choose Lintel."
  may_listen || say "Notification access isn't allowed, so Continue watching and Now playing are off. Run without --device to allow it."
  if wants_auto_update "$2" && ! may_install; then
    say "autoUpdate is on but installing isn't allowed. Allow it on the Portal, or run: adb -s $SERIAL shell $ALLOW_HINT"
  fi
}

main() {
  local apk="" config="" device="" pull_only=""
  local usage="usage: setup.sh [--apk file.apk] [--config config.json] [--device ip:port|serial [--pull-favourites]]"
  while [ $# -gt 0 ]; do
    case $1 in
      --apk | --config | --device)
        [ $# -ge 2 ] && [ -n "$2" ] || die "$1 needs a value. $usage"
        case $1 in --apk) apk=$2 ;; --config) config=$2 ;; --device) device=$2 ;; esac
        shift 2 ;;
      --pull-favourites) pull_only=1; shift ;;
      *) die "$usage" ;;
    esac
  done
  [ -z "$apk" ] || [ -f "$apk" ] || die "No such file: $apk"
  [ -z "$config" ] || [ -f "$config" ] || die "No such file: $config"
  [ -z "$pull_only" ] || { [ -n "$device" ] && [ -n "$config" ]; } || die "$usage"
  command -v curl >/dev/null || die "Please install curl first."

  if [ -n "$device" ]; then
    AUTO=1
    SERIAL=$device
    unattended "$apk" "$config" "$pull_only"
    return
  fi

  { exec 3<"${TVD_INPUT:-/dev/tty}"; } 2>/dev/null || die "Run this in a terminal: it needs to ask you questions."
  INSTALLED="" SCRATCH="" HOMEASSISTANT=""
  banner
  find_adb
  step "Connect the Portal"
  connect
  check_device
  step "Back up"
  backup "$config"
  [ -n "$apk" ] || fetch_apk
  choose_settings
  choose_updates

  step "Install"
  install_app "$apk"
  ok "Installed."
  [ -z "$config" ] || push_config "$config"
  [ -z "$SCRATCH" ] || rm -rf "$SCRATCH"
  grant_access "$config"
  debloat
  wifi_adb

  start_app
  finished
}

main "$@" # last line, so a half-downloaded script does nothing
