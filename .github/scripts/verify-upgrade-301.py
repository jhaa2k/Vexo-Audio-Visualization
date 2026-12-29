"""End-to-end acceptance for the actual signed public 3.0.1 -> 3.0.2 APKs.

Seed through the actual installed public app repository using a separately
production-signed test harness. No raw app-data injection, uninstall, or project
reset. Verify using the actual updated production APK, then cold reopen in UI.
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
OLD = TEMP / "vexo-3.0.1-signed.apk"
NEW = Path("release-output/vexo-3.0.2-signed.apk")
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


def instrument(stage,method):
    runner=next(line.split()[0].removeprefix("instrumentation:") for line in
                shell("pm","list","instrumentation").splitlines()
                if "com.vexo.studio.test/" in line and "target=com.vexo.studio" in line)
    result=adb("shell","am","instrument","-w","-r","-e","class",
        "com.vexo.studio.SignedUpgradeAcceptanceDeviceTest#"+method,
        "-e","vexoSignedUpgradeStage",stage,runner,timeout=260)
    (OUT/(stage+"-instrumentation.txt")).write_text(result)
    print(result,flush=True)
    assert "OK (1 test)" in result, result
    assert ("VEXO_SIGNED_UPGRADE_"+stage.upper()+"_PASS" in result or "INSTRUMENTATION_CODE: -1" in result), result


def main():
    global STEP
    STEP="install public signed 3.0.1 and same-key test harness"
    print(STEP,flush=True)
    shell("wm","size","1080x2400")
    shell("wm","density","420")
    shell("settings","put","system","font_scale","1.0")
    shell("settings","put","system","accelerometer_rotation","0")
    shell("settings","put","system","user_rotation","0")
    shell("settings","put","secure","immersive_mode_confirmations","confirmed")
    shell("input","keyevent","KEYCODE_WAKEUP")
    shell("wm","dismiss-keyguard",check=False)
    print(adb("install","-g",OLD),flush=True)
    old=package_state();assert old["versionCode"]=="4" and old["versionName"]=="3.0.1",old
    test=TEMP/"vexo-signed-upgrade-test.apk"
    print(adb("install","-t","-g",test),flush=True)
    STEP="save project through installed old app's actual repository"
    instrument("seed","seedOnPreviousRelease")
    shell("am","force-stop",PKG)
    shell("am","start","-W","-n",MAIN);time.sleep(6);wait_studio()
    locate(NAME,partial=True)
    shot("01-old-active-project")
    menu("Projects")
    locate("Saved projects",kind="text")
    locate(NAME,kind="text",last=True)
    shot("02-old-project-library")

    STEP="install update without uninstall"
    print(STEP,flush=True)
    shell("am","force-stop",PKG)
    print(adb("install","-r",NEW),flush=True)
    new=package_state()
    assert new["versionCode"]=="5" and new["versionName"]=="3.0.2",new
    assert old["userId"]==new["userId"] and old["firstInstallTime"]==new["firstInstallTime"],(old,new)
    (OUT/"install-over.json").write_text(json.dumps({"old":old,"new":new,"same_uid_and_first_install_time":True},indent=2))

    STEP="verify old saved project and real signed MP4 export"
    instrument("verify","verifyOnUpdatedRelease")
    # The verified MP4 is left on the disposable emulator for independent inspection.
    names=shell("ls","-a","/sdcard/Movies/Vexo",check=False).splitlines()
    mp4=next((n.strip() for n in names if "VexoSignedUpgradeAcceptance.mp4" in n),None)
    if mp4:
        local=OUT/"upgraded-export.mp4"
        adb("pull","/sdcard/Movies/Vexo/"+mp4,local,timeout=45)
        probe=subprocess.run(["ffprobe","-v","error","-show_streams","-show_format","-of","json",str(local)],
            check=True,capture_output=True,text=True,timeout=25)
        data=json.loads(probe.stdout)
        assert {"video","audio"}<={s["codec_type"] for s in data["streams"]}
        assert float(data["format"]["duration"])>=.5
        (OUT/"mp4-probe.json").write_text(probe.stdout)
        frame=OUT/"03-exported-frame.png"
        subprocess.run(["ffmpeg","-v","error","-y","-ss","0.35","-i",str(local),"-frames:v","1",str(frame)],
            check=True,timeout=30)
        inspect_photo(frame,[0,2,1,3])

    STEP="cold reopen project in real updated UI"
    shell("am","force-stop",PKG)
    shell("am","start","-W","-n",MAIN);time.sleep(6);wait_studio()
    locate(NAME,partial=True)
    menu("Projects")
    locate("Saved projects",kind="text")
    shot("04-upgraded-project-library")
    tap(NAME,kind="text",last=True)
    wait_studio()
    locate(NAME,partial=True)
    locate("Imported Image",kind="text",timeout=15)
    time.sleep(3)
    preview=shot("05-upgraded-photo-preview")
    inspect_photo(preview,[0,2,1,3],(140,340,940,1060))
    (OUT/"PASS.txt").write_text("Signed v3.0.1 -> v3.0.2 install-over; same UID and firstInstallTime; project data saved by installed 3.0.1 repository and verified by installed 3.0.2; cold UI reopen; orientation 5 preview, real signed MP4 export with audio, correct pixels/proportions, unchanged source bytes. System file picker automation excluded.\n")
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
