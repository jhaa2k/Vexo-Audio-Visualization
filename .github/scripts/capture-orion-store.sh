#!/usr/bin/env bash
set -euo pipefail
dir=docs/orion-android-20x9
mkdir -p "$dir"
adb shell wm size 1080x2400
adb shell wm density 420
adb shell settings put system font_scale 1.0
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
adb install -g "$RUNNER_TEMP/vexo-3.0.0-signed.apk"
adb shell am start -W -n com.vexo.studio/.MainActivity
sleep 8
tap() {
  local label="$1" kind="${2:-any}"
  local xy
  for _ in {1..5}; do
    adb shell uiautomator dump /sdcard/vexo-window.xml >/dev/null || true
    adb exec-out cat /sdcard/vexo-window.xml > "$RUNNER_TEMP/vexo-window.xml"
    if xy=$(python3 - "$label" "$kind" "$RUNNER_TEMP/vexo-window.xml" <<'PY'
import re,sys,xml.etree.ElementTree as ET
label,kind,path=sys.argv[1:]
root=ET.parse(path)
matches=[]
for n in root.iter("node"):
    t=(n.get("text") or "").casefold()
    d=(n.get("content-desc") or "").casefold()
    if label.casefold() not in (t,d):continue
    if kind=="desc" and d!=label.casefold():continue
    if kind=="text" and t!=label.casefold():continue
    b=list(map(int,re.findall(r"\d+",n.get("bounds",""))))
    if len(b)==4 and b[2]>b[0] and b[3]>b[1]:
        matches.append((b,n.get("clickable")=="true"))
if not matches:sys.exit(1)
b,_=sorted(matches,key=lambda x:(not x[1],-(x[0][2]-x[0][0])*(x[0][3]-x[0][1])))[0]
print((b[0]+b[2])//2,(b[1]+b[3])//2)
PY
    ); then adb shell input tap $xy; sleep 2; return 0; fi
    sleep 1
  done
  echo "Missing UI target: $label ($kind)" >&2
  cat "$RUNNER_TEMP/vexo-window.xml" >&2
  return 1
}
shot() {
  adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' | grep -F com.vexo.studio
  adb exec-out screencap -p > "$dir/$1.png"
  test "$(wc -c < "$dir/$1.png")" -gt 10000
}
destination() { tap "Studio menu" desc; tap "$1" text; }
tap 'Studio Layers' desc
shot 01-studio-layers
tap 'Studio Properties' desc
shot 02-properties
tap 'Studio Assets' desc
shot 03-assets
tap 'Studio Presets' desc
shot 04-presets
tap "Export video" desc
shot 05-export
destination "Audio"
shot 06-audio
destination "Settings"
shot 07-settings
# Verify screenshots are distinct, portrait, and valid PNGs.
python3 - <<'PY'
from pathlib import Path
from PIL import Image
import hashlib
files=sorted(Path('docs/orion-android-20x9').glob('[0-9]*.png'))
assert len(files)==7
assert len({hashlib.sha256(p.read_bytes()).hexdigest() for p in files})==7
for p in files:
    with Image.open(p) as im: assert im.size==(1080,2400), (p,im.size); im.verify()
print("Verified 7 real Android screenshots")
PY
