"""The fixtures are authored by the universal runtime, not by Astra screens."""
from pathlib import Path
import hashlib,io,re,json,shlex,sqlite3,zlib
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

def package_state(path, object_id):
    # Read the actual committed native package, not the UI's interpretation.
    # This applies only to fixtures generated and installed by this emulator test.
    with sqlite3.connect(path.resolve().as_uri()+"?mode=ro",uri=True) as db:
        head=db.execute("select hash from heads where name='main'").fetchone()[0]
        manifest=db.execute("select manifest from snapshots where hash=?",(head,)).fetchone()[0]
        if isinstance(manifest,str):manifest=manifest.encode()
        assert hashlib.sha256(manifest).hexdigest()==head
        key=json.loads(manifest)["objects"][object_id]
        codec,size,payload=db.execute("select codec,size,payload from blocks where hash=?",(key,)).fetchone()
        data=zlib.decompress(payload) if codec=="zlib" else payload
        assert len(data)==size and hashlib.sha256(data).hexdigest()==key
        return head,json.loads(data)["value"]

def local_state(name,object_id):
    # Exact test-owned file, no broad listing or access to nonfixture documents.
    path=EVIDENCE/name
    path.write_bytes(adb("exec-out",shlex.join(["run-as",PACKAGE,"cat","files/asterion-documents/"+name])))
    return package_state(path,object_id)

def assert_source_unchanged(file):
    actual=adb("exec-out",shlex.join(["cat","/sdcard/Download/"+file.name]))
    assert hashlib.sha256(actual).digest()==hashlib.sha256(file.read_bytes()).digest()

def main():
    EVIDENCE.mkdir(exist_ok=True,parents=True)
    cranial=FIXTURES/"CranialWorkspace.asterion";motion=FIXTURES/"MotionLab.asterion"
    hybrid=FIXTURES/"HybridStudy.asterion";knowledge=FIXTURES/"KnowledgeLab.asterion"
    for file in (cranial,motion,hybrid,knowledge):push(file)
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
    revision=shown("workspace-persist-revision","intelligence ·",contains=True).get("text")
    scroll_to("workspace-persist-surface","surface")
    shown("workspace-persist-surface-visible","surface")
    original_head,original_mesh=package_state(cranial,"surface")
    actual_head,actual_mesh=local_state("Cranial copy.asterion","surface")
    assert revision.endswith(actual_head),(revision,actual_head)
    assert actual_head!=original_head and actual_mesh!=original_mesh
    assert len(actual_mesh["faces"])!=len(original_mesh["faces"])
    assert_source_unchanged(cranial)
    scroll_to("workspace-persist-library","Working documents",upward=True)
    tap("workspace-persist-library","Working documents")
    scroll_to("workspace-local-file","Cranial copy.asterion")
    tap("workspace-local-reopen","Cranial copy.asterion")
    tap("workspace-lab-reopen","Laboratory")
    reveal("Latest materialized surface")
    assert crop("Latest materialized surface")==after
    reopened_head,reopened_mesh=local_state("Cranial copy.asterion","surface")
    assert (reopened_head,reopened_mesh)==(actual_head,actual_mesh)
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
    motion_head,rate=local_state("MotionLab copy.asterion","rate")
    assert rate==7 and motion_head!=package_state(motion,"rate")[0]
    assert_source_unchanged(motion)
    # Third document: native operation runs independently pinned knowledge and
    # a quantized model graph, then commits the real result in this working copy.
    open_file(hybrid)
    shown("hybrid-open","Hybrid structure laboratory")
    local_copy()
    top()
    request("set Construction input to 0")
    reveal("Evaluate structure")
    tap("hybrid-evaluate-false","Evaluate structure")
    reveal("Accepted: false")
    false_head,result=local_state("HybridStudy copy.asterion","result")
    assert result is False
    top()
    request("set Construction input to 2")
    reveal("Evaluate structure")
    tap("hybrid-evaluate-true","Evaluate structure")
    reveal("Accepted: true")
    true_head,result=local_state("HybridStudy copy.asterion","result")
    assert result is True and true_head!=false_head
    assert_source_unchanged(hybrid)
    screenshot("hybrid-executed")
    # Fourth document: a declared multi-field form, not a bespoke Astra dialog.
    open_file(knowledge)
    shown("knowledge-lab-open","Knowledge laboratory")
    local_copy()
    reveal("Edit operating range")
    tap("knowledge-form","Edit operating range")
    edit("knowledge-form-low","Lower boundary","4")
    edit("knowledge-form-high","Upper boundary","18")
    confirm("knowledge-form-apply")
    reveal("Upper boundary: 18")
    settings_head,settings=local_state("KnowledgeLab copy.asterion","settings")
    assert settings=={"low":4,"high":18}
    assert_source_unchanged(knowledge)
    tap("knowledge-section","Knowledge")
    reveal("Ceramic lattice")
    tap("knowledge-follow","Ceramic lattice")
    reveal("Composite structure")
    screenshot("knowledge-linked-navigation")
    # Create an entirely new neutral document and author a bound workspace
    # through the installed Android visual builder.
    tap("builder-inspect","Inspect package")
    scroll_to("builder-library","Working documents",upward=True)
    tap("builder-library","Working documents")
    tap("builder-new","New Asterion document")
    edit("builder-name","Document name","Authoring laboratory")
    tap("builder-create","Create")
    scroll_to("builder-empty","Empty document")
    scroll_to("builder-workspace","New workspace",upward=True)
    tap("builder-workspace","New workspace")
    edit("builder-title","Workspace title","Authoring laboratory")
    scroll_to("builder-add","Add component")
    tap("builder-add","Add component")
    tap("builder-add-value","Value")
    edit("builder-component-title","Component title","Radius")
    scroll_to("builder-create-value","Create editable value")
    tap("builder-create-value","Create editable value")
    edit("builder-value-name","Value name","Radius")
    edit("builder-value-initial","Initial value","5")
    confirm("builder-new-value-confirm")
    scroll_to("builder-integer-range","Integer adjustment buttons")
    tap("builder-integer-range","Integer adjustment buttons")
    confirm("builder-configure-confirm")
    scroll_to("builder-save","Save workspace")
    tap("builder-save","Save workspace")
    shown("builder-saved","Read document")
    tap("builder-read","Read document")
    shown("builder-reader","Authoring laboratory")
    reveal("Edit Radius: 5")
    request("set Radius to 8")
    reveal("Edit Radius: 8")
    screenshot("builder-authored-native-reader")
    # Recover the fresh component identity from the committed, test-owned file.
    authored=EVIDENCE/"Authoring laboratory.asterion"
    authored.write_bytes(adb("exec-out",shlex.join(["run-as",PACKAGE,"cat","files/asterion-documents/"+authored.name])))
    with sqlite3.connect(authored.resolve().as_uri()+"?mode=ro",uri=True) as db:
        head=db.execute("select hash from heads where name='main'").fetchone()[0]
        manifest=json.loads(db.execute("select manifest from snapshots where hash=?",(head,)).fetchone()[0])
    objects={key:package_state(authored,key)[1] for key in manifest["objects"]}
    workspaces=[obj for obj in objects.values() if isinstance(obj,dict) and obj.get("kind")=="workspace"]
    assert len(workspaces)==1 and workspaces[0]["title"]=="Authoring laboratory"
    assert 8 in objects.values()
    (EVIDENCE/"workspace-qualification.json").write_text(json.dumps({
        "cranial":{"before":before,"after":after,"revision":actual_head,"originalRevision":original_head,
            "originalFaces":len(original_mesh["faces"]),"materializedFaces":len(actual_mesh["faces"]),"reopened":True},
        "motion":{"initialMaximum":25,"updatedMaximum":35,"revision":motion_head,"persistedRate":rate},
        "hybrid":{"falseRevision":false_head,"trueRevision":true_head,"persisted":True},
        "knowledge":{"revision":settings_head,"settings":settings},
        "authored":{"revision":head,"value":8,"workspaceCreatedThroughNativeControls":True},
        "runtime":"same native shared AAR","complete":True},indent=2))
    shell("am","force-stop",PACKAGE)

if __name__=="__main__":main()
