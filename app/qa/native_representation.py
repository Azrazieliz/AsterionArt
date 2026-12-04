"""Exercise the shared AAR's native view using Android file grants and real touch events."""
from pathlib import Path
import hashlib,json,re
from studio_smoke import ACTIVITY,adb,shell,screen,shown,tap,screenshot,EVIDENCE,scroll_to

PKGS=Path("vendor/asterion-format/samples")
def push(file):
    adb("push",str(file),"/sdcard/Download/"+file.name)
    shell("am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d","file:///sdcard/Download/"+file.name)
def choose(file):
    tap("native-open","Open Asterion package")
    if not any(n.get("text")==file.name for n in screen("native-documents")):
        tap("document-roots","Show roots",contains=True)
        tap("document-downloads","Downloads")
    scroll_to("native-find",file.name);tap("native-selected",file.name)
    tap("native-inspect","Inspect package")
def capture_plot(bounds):
    # screencap -p captures the real display across recent Android versions.
    import io
    from PIL import Image
    image=Image.open(io.BytesIO(adb("exec-out","screencap","-p"))).convert("RGB")
    l,t,r,b=bounds
    region=image.crop((l+(r-l)*4//9,t+(b-t)*2//5,r-12,t+(b-t)*2//3))
    return hashlib.sha256(region.tobytes()).hexdigest()
def main():
    EVIDENCE.mkdir(exist_ok=True,parents=True)
    wave=PKGS/"packages/Waves.asterion";model=PKGS/"packages/Projection.astmodel";asset=PKGS/"packages/Echo.asta"
    for file in (wave,model,asset):push(file)
    shell("am","start","-W","-n",ACTIVITY);scroll_to("native-tools","Open Asterion package")
    tap("native-tool","Open Asterion package");choose(wave)
    tap("native-explore","Explore representation")
    node=shown("native-wave-view","interference");bounds=tuple(map(int,re.findall(r"\d+",node.get("bounds",""))))
    l,t,r,b=bounds;vw,vh=r-l,b-t;scale=min(1.,960./max(vw,vh));w,h=max(260,round(vw*scale)),max(200,round(vh*scale))
    nav=min(215,max(94,w*.24));step_x=round(l+(nav+20+106)*vw/w);step_y=round(t+(h-39)*vh/h)
    import time
    def step():
        shell("input","tap",str(step_x),str(step_y));time.sleep(.65)
        return capture_plot(bounds)
    first,second=step(),step()
    assert first!=second,("native plot did not change",first,second,bounds)
    screenshot("native-android-wave")
    # Keep successful stage evidence even if a later document-picker or profile check fails.
    receipt={"packages":[wave.name],"plotCropHashes":[first,second],"viewBounds":bounds,"complete":False}
    def record():
        (EVIDENCE/"native-view.json").write_text(json.dumps(receipt,indent=2))
    record()
    tap("native-to-index","Package objects");choose(model);tap("native-model","linear")
    shown("native-model-interface","dense-linear/f32-v1",contains=True)
    receipt["packages"].append(model.name);record()
    tap("native-to-model-index","Package objects");choose(asset);tap("native-asset-operator","sampleTime")
    shown("native-asset-execution","Execute operator")
    receipt["packages"].append(asset.name);receipt["complete"]=True;record()
    shell("am","force-stop","com.asterion.art.reconstruction")
if __name__=="__main__":main()
