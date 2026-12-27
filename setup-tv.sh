#!/bin/bash
# Run after installing TVLock.apk. Preserve the complete list of enabled services.
set -euo pipefail
serial=${1:?Usage: ./setup-tv.sh IP:port}
adb="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb"
tv(){ "$adb" -s "$serial" shell "$@" | tr -d '\r'; }
"$adb" -s "$serial" get-state
tv pm path cn.home.tvguard | grep '^package:'
case "${2:-enable}" in
enable)
  tv pm grant cn.home.tvguard android.permission.DUMP
  old=$(tv settings get secure enabled_accessibility_services)
  [ "$old" != null ] || old=""
  case ":$old:" in
    *:cn.home.tvguard/.Guard:*|*:cn.home.tvguard/cn.home.tvguard.Guard:*) ;;
    *) tv settings put secure enabled_accessibility_services "${old:+$old:}cn.home.tvguard/.Guard" ;;
  esac
  tv settings put secure accessibility_enabled 1
  tv am start -n cn.home.tvguard/.MainActivity
  ;;
remove)
  "$adb" -s "$serial" uninstall cn.home.tvguard
  ;;
*) echo 'Use enable or remove'; exit 2 ;;
esac
