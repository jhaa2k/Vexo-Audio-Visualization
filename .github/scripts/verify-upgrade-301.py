"""End-to-end acceptance for the actual signed public 3.0.0 -> 3.0.1 APKs.

Use Android's real document picker with test fixtures in Downloads. No app-data
injection, debug instrumentation, uninstall, or project reset. The runner is a
disposable emulator; the only files created are synthetic test data.
"""
from pathlib import Path
import hashlib
import json
import os
import re
import struct
import subprocess
import time
import wave
import xml.etree.ElementTree as ET
from PIL import Image, ImageDraw

PKG = "com.vexo.studio"
MAIN = PKG + "/.MainActivity"
OUT = Path("upgrade-evidence")
OUT.mkdir(exist_ok=True)
TEMP = Path(os.environ["RUNNER_TEMP"])
OLD = TEMP / "vexo-3.0.0-signed.apk"
NEW = Path("release-output/vexo-3.0.1-signed.apk")
NAME = "VexoUpgradeCheck"
PHOTO = "VexoUpgradePhoto.jpg"
AUDIO = "VexoUpgradeTone.wav"
COLORS = [(232,30,30),(30,220,35),(28,50,236),(235,220,30)]
STEP = "initial"


def adb(*args, check=True, timeout=45):
    return subprocess.run(["adb", *map(str,args)], check=check, stdout=subprocess.PIPE,
                          stderr=subprocess.STDOUT, timeout=timeout).stdout.decode(errors="replace").strip()


def shell(*args, **kwargs):
    return adb("shell", *args, **kwargs)


def shot(name):
    p=OUT/(name+".png")
    with p.open("wb") as f:
        subprocess.run(["adb","exec-out","screencap","-p"],stdout=f,check=True,timeout=20)
    assert p.stat().st_size > 10000
    return p


def tree():
    shell("rm","-f","/sdcard/vexo-upgrade-window.xml")
    shell("uiautomator","dump","/sdcard/vexo-upgrade-window.xml",timeout=25)
    raw=adb("exec-out","cat","/sdcard/vexo-upgrade-window.xml")
    (OUT/"last-window.xml").write_text(raw)
    return ET.fromstring(raw)


def node_info(root, labels, kind="any", partial=False, last=False):
    labels=[x.casefold() for x in labels]
    matches=[]
    for n in root.iter("node"):
        text=n.get("text","").casefold()
        desc=n.get("content-desc","").casefold()
        value=n.get("class","").casefold()
        fields=[text,desc] if kind=="any" else [desc] if kind=="desc" else [text] if kind=="text" else [value]
        if not any((needle in field if partial else needle==field) for needle in labels for field in fields): continue
        b=list(map(int,re.findall(r"\d+",n.get("bounds",""))))
        if len(b)==4 and b[2]>b[0] and b[3]>b[1]:
            matches.append((n.get("clickable")=="true",b,n))
    if not matches:return None
    if last:matches.sort(key=lambda x:(x[1][1],x[0]),reverse=True)
    else:matches.sort(key=lambda x:(x[0],(x[1][2]-x[1][0])*(x[1][3]-x[1][1])),reverse=True)
    return matches[0]


def locate(labels,kind="any",partial=False,last=False,timeout=30,required=True):
    if isinstance(labels,str):labels=[labels]
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        try:
            n=node_info(tree(),labels,kind,partial,last)
            if n:return n
        except (ET.ParseError,subprocess.SubprocessError):pass
        time.sleep(.6)
    if required:raise AssertionError(f"{STEP}: unable to find {labels!r} ({kind})")
    return None


def tap(labels,kind="any",partial=False,last=False,timeout=35,required=True):
    match=locate(labels,kind,partial,last,timeout,required)
    if match is None:return False
    _,b,_=match
    shell("input","tap",(b[0]+b[2])//2,(b[1]+b[3])//2)
    time.sleep(1)
    return True


def wait_studio():
    locate("Studio Layers",kind="desc",timeout=45)


def menu(label):
    tap("Studio menu",kind="desc")
    tap(label,kind="text")


def picker_active():
    try:
        return any("documentsui" in n.get("package", "") for n in tree().iter("node"))
    except (ET.ParseError, subprocess.SubprocessError):
        return True


def select_document_row(filename):
    # DocumentsUI's non-clickable filename is nested in a RecyclerView item.
    # Tap the item's center/image area, never the separately clickable preview icon.
    root = tree()
    title = node_info(root, [filename], "text")
    if title is None:
        return False
    node = title[2]
    parents = {child: parent for parent in root.iter() for child in parent}
    item = node
    while item in parents and not item.get("resource-id", "").endswith(":id/item_root"):
        item = parents[item]
    if item.get("resource-id", "").endswith(":id/item_root"):
        b = list(map(int, re.findall(r"\d+", item.get("bounds", ""))))
        assert len(b) == 4
        # Center of the actual item is away from the preview affordance in the top-right.
        x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    else:
        b = title[1]
        x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    print(f"Choosing document row {filename} at {x},{y}", flush=True)
    shell("input", "tap", x, y)
    time.sleep(2)
    return True


def file_picker(filename):
    # Explicitly use Downloads and list view for a stable file-selection surface.
    if tap(["Show roots", "Open navigation drawer", "Show root navigation"], kind="desc", timeout=12, required=False):
        tap(["Downloads", "Download"], kind="text", timeout=20)
    tap("List view", kind="desc", timeout=5, required=False)
    locate(filename, kind="text", timeout=35)
    for attempt in range(3):
        if not picker_active():
            return
        if tap(["Open", "Select"], kind="text", timeout=3, required=False):
            time.sleep(2)
            if not picker_active():
                return
        if select_document_row(filename):
            time.sleep(2)
        if not picker_active():
            return
        # Some emulator DocumentsUI layouts need keyboard activation after focus.
        shell("input", "keyevent", "KEYCODE_ENTER")
        time.sleep(2)
        if not picker_active():
            return
    raise AssertionError(f"DocumentsUI did not return the selected file {filename}")


def scroll_inspector():
    shell("input","swipe","670","2060","670","1450","450")
    time.sleep(1)


def inspect_photo(p, order, region=None):
    """Check cardinal placement of color clusters, robust to GL/codec/vignette.
    The input is a purely synthetic, asymmetrical 4-quadrant image.
    """
    im=Image.open(p).convert("RGB")
    if region: im=im.crop(region)
    W,H=im.size
    points=[[] for _ in range(4)]
    for y in range(0,H,3):
        for x in range(0,W,3):
            r,g,b=im.getpixel((x,y))
            if r>68 and r>1.6*g and r>1.6*b:c=0
            elif g>68 and g>1.6*r and g>1.6*b:c=1
            elif b>68 and b>1.6*r and b>1.6*g:c=2
            elif min(r,g)>68 and .65<r/max(g,1)<1.45 and min(r,g)>1.7*b:c=3
            else:continue
            points[c].append((x,y))
    assert all(len(p)>65 for p in points),f"Missing color patches {list(map(len,points))} in {p}"
    centers=[(sum(x for x,y in p)/len(p),sum(y for x,y in p)/len(p)) for p in points]
    a,b,c,d=[centers[i] for i in order]
    assert a[0]+W*.035<b[0] and c[0]+W*.035<d[0] and a[1]+H*.035<c[1] and b[1]+H*.035<d[1],f"Bad orientation: {centers}, expected {order} in {p}"
    print(f"{p}: correct quadrant positions {centers}",flush=True)
    return centers


def package_state():
    txt=shell("dumpsys","package",PKG)
    def field(k):
        m=re.search(r"\b"+k+r"=([^\r\n]+)",txt)
        assert m,f"Package metadata missing {k}"
        return m.group(1).strip().split(" ")[0] if k in ("userId","versionCode") else m.group(1).strip()
    return {k:field(k) for k in ["userId","firstInstallTime","versionCode","versionName"]}


def fixture():
    im=Image.new("RGB",(600,400))
    d=ImageDraw.Draw(im)
    for i,col in enumerate(COLORS):
        x,y=i%2*300,i//2*200
        d.rectangle((x,y,x+299,y+199),fill=col)
    exif=Image.Exif();exif[274]=5 # transpose: R B / G Y
    im.save(TEMP/PHOTO,quality=100,subsampling=0,exif=exif)
    assert Image.open(TEMP/PHOTO).getexif()[274]==5
    # A brief non-musical test signal, used only for exercising the export codec.
    with wave.open(str(TEMP/AUDIO),"wb") as w:
        w.setnchannels(1);w.setsampwidth(2);w.setframerate(44100)
        import math
        w.writeframes(b"".join(struct.pack("<h",int(7000*math.sin(2*math.pi*440*i/44100))) for i in range(44100)))
    shell("mkdir","-p","/sdcard/Download")
    for f in (PHOTO,AUDIO):
        adb("push",TEMP/f,"/sdcard/Download/"+f)
        shell("am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE",
              "-d","file:///sdcard/Download/"+f,check=False)
    return hashlib.sha256((TEMP/PHOTO).read_bytes()).hexdigest()


def main():
    global STEP
    STEP="install old signed release"
    print(STEP,flush=True)
    shell("wm","size","1080x2400")
    shell("wm","density","420")
    shell("settings","put","system","font_scale","1.0")
    shell("settings","put","system","accelerometer_rotation","0")
    shell("settings","put","system","user_rotation","0")
    shell("settings","put","secure","immersive_mode_confirmations","confirmed")
    shell("input","keyevent","KEYCODE_WAKEUP")
    shell("wm","dismiss-keyguard",check=False)
    photo_sha=fixture()
    print(adb("install","-g",OLD),flush=True)
    old=package_state();assert old["versionCode"]=="3" and old["versionName"]=="3.0.0",old
    shell("am","start","-W","-n",MAIN);time.sleep(6);wait_studio()
    shot("01-old-installed")
    STEP="make old project via actual editor and picker"
    print(STEP,flush=True)
    menu("Rename project")
    tap("android.widget.EditText",kind="class")
    shell("input","keyevent","KEYCODE_MOVE_END")
    shell("input","keyevent",*["KEYCODE_DEL"]*40)
    shell("input","text",NAME)
    tap("SAVE",kind="text");locate(NAME,partial=True)
    tap("Studio Layers",kind="desc")
    if not tap("Track Title",kind="text",timeout=8,required=False):
        scroll_inspector();tap("Track Title",kind="text")
    tap("Studio Assets",kind="desc")
    if not tap("IMPORT AS NEW LAYER",kind="text",timeout=7,required=False):
        scroll_inspector();tap("IMPORT AS NEW LAYER",kind="text")
    shot("02-old-photo-picker-open")
    file_picker(PHOTO)
    shot("02b-photo-selected")
    tap("APPLY",kind="text");time.sleep(3)
    tap("Studio Layers",kind="desc")
    if not locate("Imported Image",kind="text",timeout=7,required=False):
        scroll_inspector();locate("Imported Image",kind="text")
    shot("03-old-project-with-photo")
    # Audio is imported with the real OpenMultipleDocuments contract.
    tap("Import audio",kind="desc")
    file_picker(AUDIO)
    wait_studio()
    locate("VexoUpgradeTone",partial=True,timeout=45)
    tap("Save project",kind="desc")
    time.sleep(2)
    menu("Projects")
    locate("Saved projects",kind="text")
    locate(NAME,kind="text",last=True)
    shot("04-old-project-library")
    STEP="install update without uninstall"
    print(STEP,flush=True)
    shell("am","force-stop",PKG)
    print(adb("install","-r",NEW),flush=True)
    new=package_state()
    assert new["versionCode"]=="4" and new["versionName"]=="3.0.1",new
    assert old["userId"]==new["userId"] and old["firstInstallTime"]==new["firstInstallTime"],(old,new)
    (OUT/"install-over.json").write_text(json.dumps({"old":old,"new":new,"same_uid_and_first_install_time":True},indent=2))
    shell("am","start","-W","-n",MAIN);time.sleep(6);wait_studio()
    locate(NAME,partial=True)
    STEP="cold reopen saved project and verify preview"
    print(STEP,flush=True)
    menu("Projects")
    locate("Saved projects",kind="text")
    shot("05-upgraded-project-library")
    tap(NAME,kind="text",last=True)
    wait_studio()
    locate(NAME,partial=True)
    if not locate("Imported Image",kind="text",timeout=7,required=False):
        scroll_inspector();locate("Imported Image",kind="text")
    time.sleep(3)
    preview=shot("06-upgraded-photo-preview")
    # Restrict analysis to the central preview, excluding accent-colored controls.
    # Native portrait screen layout has the preview between y=315 and y=1090.
    inspect_photo(preview,[0,2,1,3],(140,340,940,1060))
    STEP="real MP4 export from preserved project"
    print(STEP,flush=True)
    locate("VexoUpgradeTone",partial=True,timeout=40)
    tap("Export video",kind="desc")
    tap("Start MP4 Export",kind="text",timeout=60)
    deadline=time.monotonic()+240
    output=None
    while time.monotonic()<deadline:
        names=shell("ls","-1","/sdcard/Movies/Vexo",check=False).splitlines()
        mp4=next((n.strip() for n in names if n.strip().endswith(".mp4")),None)
        if mp4:
            shot("07-export-progress")
            local=OUT/"upgraded-export.mp4"
            try:
                adb("pull","/sdcard/Movies/Vexo/"+mp4,local,timeout=45)
                probe=subprocess.run(["ffprobe","-v","error","-show_streams","-show_format","-of","json",str(local)],capture_output=True,text=True,timeout=25)
                if probe.returncode==0:
                    data=json.loads(probe.stdout)
                    types={s["codec_type"] for s in data["streams"]}
                    if {"video","audio"}<=types and float(data["format"]["duration"])>=.5:
                        output=local;(OUT/"mp4-probe.json").write_text(probe.stdout);break
            except (subprocess.SubprocessError,ValueError):pass
        time.sleep(4)
    assert output is not None,"No playable exported video with audio"
    frame=OUT/"08-exported-frame.png"
    subprocess.run(["ffmpeg","-v","error","-y","-ss","0.35","-i",str(output),"-frames:v","1",str(frame)],check=True,timeout=30)
    inspect_photo(frame,[0,2,1,3])
    original=adb("shell","sha256sum","/sdcard/Download/"+PHOTO).split()[0]
    assert original==photo_sha,"Original imported photo changed"
    (OUT/"PASS.txt").write_text("Signed v3.0.0 -> v3.0.1 install-over; same UID and firstInstallTime; real picker, project library, cold reopen, orientation 5 preview, MP4 with video/audio and correct pixels, unchanged source JPEG.\n")
    print((OUT/"PASS.txt").read_text(),flush=True)


try:
    main()
except Exception:
    print("FAILED AT:",STEP,flush=True)
    try:shot("failure")
    except Exception:pass
    try:tree()
    except Exception:pass
    raise
finally:
    try:(OUT/"logcat.txt").write_text(adb("logcat","-d","-t","3500",check=False,timeout=30))
    except Exception:pass
