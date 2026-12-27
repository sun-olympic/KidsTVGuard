#!/bin/bash
# Update an existing, paired TV. Never uninstall or clear preferences on failure.
set -euo pipefail
cd "$(dirname "$0")"
serial=${1:?Usage: ./update-tv.sh IP:port}
adb="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb"
tv(){ "$adb" -s "$serial" shell "$@" | tr -d '\r'; }
"$adb" connect "$serial"
if ! "$adb" -s "$serial" get-state | grep -qx device; then
    echo '电视未授权或离线。请确认电视上的调试提示。' >&2
    exit 1
fi
if [ "$(tv getprop ro.product.model)" != MiTV4A ]; then
    echo '设备型号不匹配，未安装。' >&2
    exit 1
fi
tv pm path cn.home.tvguard | grep -q '^package:'
echo '请在电视上只确认本次家长锁安装，不要勾选应用到全部。'
"$adb" -s "$serial" install -r TVLock.apk
installed=$(tv pm path cn.home.tvguard | sed -n 's/^package://p')
case "$installed" in
  /data/app/cn.home.tvguard-*/base.apk) ;;
  *) echo '无法核对安装路径。' >&2; exit 1;;
esac
a=$(shasum -a 256 TVLock.apk | cut -d ' ' -f1)
b=$("$adb" -s "$serial" exec-out cat "$installed" | shasum -a 256 | cut -d ' ' -f1)
[ "$a" = "$b" ] || { echo '安装包与本机不一致，请检查电视端是否确认。' >&2; exit 1; }
sleep 3
if tv dumpsys package cn.home.tvguard | grep -F 'android.permission.DUMP: granted=true' >/dev/null &&
   tv dumpsys accessibility | grep -F '电视家长锁' >/dev/null; then
    echo '已核对正式包、诊断权限和无障碍服务。'
else
    echo 'APK 已更新，需再检查服务及诊断权限。'
    exit 2
fi
