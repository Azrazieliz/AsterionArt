"""The fixtures are authored by the universal runtime, not by Astra screens."""
from pathlib import Path
import hashlib,io,re,json
from PIL import Image
from studio_smoke import ACTIVITY,PACKAGE,EVIDENCE,adb,shell,screen,shown,tap,scroll_to,screenshot
from native_representation import push
from publication_smoke import edit

FIXTURES=Path("build/workspace-fixtures")
def confirm(label):
    nodes=screen(label)
    node=next(n for n in nodes if n.get("resource-id")=="android:id/button1")
    l,t,r,b=map(int,re.findall(r"\d+",node.get("bounds","")))
    shell("input","tap",str((l+r)//2),str((t+b)//2))

def open_file(file):
    if any(n.get("content-desc")=="Open document" for n in screen("workspace-before-picker")):
        tap("workspace-picker","Open document")
    else:
        tap("workspace-picker","Open Asterion package")
    nodes=screen("workspace-picker-list")
    if not any(n.get("text")==file.name for n in nodes):
        tap("workspace-picker-roots","Show roots",contains=True)
        tap("workspace-picker-downloads","Downloads")
    scroll_to("workspace-picker-find",file.name)
    tap("workspace-picker-selected",file.name)

def visible(label):
    return any(label in (n.get("text"),n.get("content-desc")) for n in screen("workspace-visible"))

def reveal(label):
    for _ in range(10):
        if visible(label):return
        if not visible("↓"):break
        tap("workspace-scroll-down","↓")
    shown("workspace-reveal",label)

def top():
    for _ in range(12):
        if not visible("↑"):return
        tap("workspace-scroll-up","↑")
    raise AssertionError("workspace did not reach top")

def crop(label):
    shown("workspace-viewport",label)
    candidates=[]
    for n in screen("workspace-image-bounds"):
        if label not in (n.get("text"),n.get("content-desc")):continue
        l,t,r,b=map(int,re.findall(r"\d+",n.get("bounds","")))
        if r>l and b>t:candidates.append(((r-l)*(b-t),(l,t,r,b)))
    _,bounds=max(candidates)
    l,t,r,b=bounds
    # The heading is also labelled; require a genuine image-sized target.
    assert b-t>100,(label,bounds)
    image=Image.open(io.BytesIO(adb("exec-out","screencap","-p"))).convert("RGB")
    return hashlib.sha256(image.crop(bounds).tobytes()).hexdigest()

def local_copy():
    tap("workspace-copy","Edit a copy")
    # The shared activity first opens its ordinary authoring surface.
    shown("workspace-copy-editor","Read document")
    tap("workspace-copy-read","Read document")
    shown("workspace-copy-ready","Save As")

def request(text):
    tap("workspace-request","Request modification")
    edit("workspace-request-input","Modification request",text)
    confirm("workspace-request-confirm")

def main():
    EVIDENCE.mkdir(exist_ok=True,parents=True)
    cranial=FIXTURES/"CranialWorkspace.asterion";motion=FIXTURES/"MotionLab.asterion"
    for file in (cranial,motion):push(file)
    shell("am","force-stop",PACKAGE)
    shell("am","start","-W","-n",ACTIVITY)
    scroll_to("workspace-home","Open Asterion package")
    tap("workspace-home-enter","Open Asterion package")
    open_file(cranial)
    shown("workspace-cranial-open","Methodology")
    shown("workspace-cranial-title","Cranial construction laboratory")
    local_copy()
    shown("workspace-cranial-copy-home","Methodology")
    tap("workspace-options","Document options")
    tap("workspace-component-grant","Component execution…")
    confirm("workspace-grant-confirm")
    shown("workspace-granted","Methodology")
    tap("workspace-lab-initial","Laboratory")
    reveal("Latest materialized surface")
    before=crop("Latest materialized surface")
    screenshot("workspace-cranial-before")
    tap("workspace-methodology","Methodology")
    top()
    request("set Construction strategy to 2")
    shown("workspace-strategy-updated","Edit Construction strategy: 2")
    reveal("Construct surface")
    tap("workspace-construct","Construct surface")
    tap("workspace-lab-result","Laboratory")
    reveal("Latest materialized surface")
    after=crop("Latest materialized surface")
    assert before!=after,(before,after)
    screenshot("workspace-cranial-after")
    tap("workspace-undo","Undo")
    reveal("Latest materialized surface")
    assert crop("Latest materialized surface")==before
    tap("workspace-redo","Redo")
    reveal("Latest materialized surface")
    assert crop("Latest materialized surface")==after
    tap("workspace-persist-inspect","Inspect package")
    shown("workspace-persist-surface","surface")
    revision=shown("workspace-persist-revision","intelligence ·",contains=True).get("text")
    tap("workspace-persist-library","Working documents")
    scroll_to("workspace-local-file","Cranial copy.asterion")
    tap("workspace-local-reopen","Cranial copy.asterion")
    tap("workspace-lab-reopen","Laboratory")
    reveal("Latest materialized surface")
    assert crop("Latest materialized surface")==after
    # Second fixture uses different sections/layout and independent executable knowledge.
    open_file(motion)
    shown("workspace-motion-open","Motion trace")
    local_copy()
    tap("workspace-live","Activate live view")
    reveal("Half")
    tap("workspace-half","Half")
    top()
    reveal("3 samples, minimum 0, maximum 25")
    screenshot("workspace-motion-before")
    request("increase Rate by 2")
    shown("workspace-motion-computed-new","3 samples, minimum 0, maximum 35")
    screenshot("workspace-motion-after")
    tap("workspace-motion-notes","Notes")
    shown("workspace-motion-law","Measured law")
    screenshot("workspace-motion-notes")
    (EVIDENCE/"workspace-qualification.json").write_text(json.dumps({
        "cranial":{"before":before,"after":after,"revision":revision},
        "motion":{"initialMaximum":25,"updatedMaximum":35},
        "runtime":"same native shared AAR","complete":True},indent=2))
    shell("am","force-stop",PACKAGE)

if __name__=="__main__":main()
