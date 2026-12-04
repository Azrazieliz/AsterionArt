"""Create and author an ordinary native document through actual Android controls."""
import re
from studio_smoke import ACTIVITY,adb,shell,screen,shown,tap,scroll_to,screenshot,EVIDENCE

def edit(label,name,value):
    scroll_to(label,name)
    nodes=screen(label)
    node=next(n for n in nodes if n.get("class")=="android.widget.EditText" and n.get("content-desc")==name)
    l,t,r,b=map(int,re.findall(r"\d+",node.get("bounds","")))
    shell("input","tap",str((l+r)//2),str((t+b)//2))
    shell("input","keyevent","KEYCODE_MOVE_END")
    for _ in range(len(node.get("text",""))):
        shell("input","keyevent","KEYCODE_DEL")
    shell("input","text",value.replace(" ","%s"))
    shell("input","keyevent","KEYCODE_BACK")

def main():
    EVIDENCE.mkdir(exist_ok=True,parents=True)
    shell("am","force-stop","com.asterion.art.reconstruction")
    shell("am","start","-W","-n",ACTIVITY)
    scroll_to("publication-home","Open Asterion package")
    tap("publication-open","Open Asterion package")
    tap("publication-new","New Asterion document")
    edit("publication-name","Document name","Field journal")
    tap("publication-create","Create")
    scroll_to("publication-blank","Empty document")
    scroll_to("publication-builder","New publication",upward=True)
    tap("publication-builder","New publication")
    edit("publication-title","Title","Field journal")
    scroll_to("publication-add-paragraph","Add paragraph")
    tap("publication-add-paragraph","Add paragraph")
    # Blocks are inserted above the add buttons.
    scroll_to("publication-text","Text",upward=True)
    edit("publication-text","Text","Recorded observations")
    scroll_to("publication-save","Save publication")
    tap("publication-save","Save publication")
    scroll_to("publication-object","Publication")
    tap("publication-read","Read document")
    shown("publication-reading-title","Field journal")
    screenshot("publication-native-reader")
    tap("publication-inspect","Inspect package")
    shown("publication-authoritative","Publication")
    screenshot("publication-explicit-inspection")
    tap("publication-working","Working documents")
    scroll_to("publication-local-file","Field journal.asterion")
    tap("publication-local-file","Field journal.asterion")
    shown("publication-reopened","Field journal")
    screenshot("publication-reopened")
    tap("publication-source-inspect","Inspect package")
    original_revision=shown("publication-source-revision","intelligence ·",contains=True).get("text")
    tap("publication-source-read","Read document")
    tap("publication-save-as","Save As")
    tap("publication-duplicate-option","Duplicate in working documents")
    edit("publication-copy-name","Copy name","Field journal duplicate")
    # Android's standard dialog button may render its label in all caps.
    nodes=screen("publication-copy-confirm")
    positive=next(n for n in nodes if n.get("resource-id")=="android:id/button1")
    l,t,r,b=map(int,re.findall(r"\d+",positive.get("bounds","")))
    shell("input","tap",str((l+r)//2),str((t+b)//2))
    shown("publication-copy-reader","Field journal")
    tap("publication-copy-inspect","Inspect package")
    copied_revision=shown("publication-copy-revision","intelligence ·",contains=True).get("text")
    assert copied_revision==original_revision,(original_revision,copied_revision)
    shown("publication-copy-object","Publication")
    screenshot("publication-copy-exact-revision")
    tap("publication-copy-library","Working documents")
    scroll_to("publication-source-still-present","Field journal.asterion")
    scroll_to("publication-duplicate-file","Field journal duplicate.asterion")
    tap("publication-duplicate-reopen","Field journal duplicate.asterion")
    shown("publication-duplicate-reopened","Field journal")
    shell("input","keyevent","KEYCODE_BACK")

    # The same installed shared runtime creates every profile without host rebuild.
    profiles=[
        ("Knowledge specimen","Knowledge package (.astk)",".astk","knowledge"),
        ("Operational specimen","Operational asset (.asta)",".asta","asset"),
        ("Model specimen","Model and state (.astmodel)",".astmodel","model"),
    ]
    for name,purpose,ext,profile in profiles:
        label="neutral-"+profile
        tap(label+"-new","New Asterion document")
        edit(label+"-name","Document name",name)
        tap(label+"-purpose","Document purpose")
        tap(label+"-profile",purpose)
        tap(label+"-create","Create")
        scroll_to(label+"-empty","Empty document")
        tap(label+"-library","Library")
        tap(label+"-working","Working documents")
        scroll_to(label+"-file",name+ext)
        tap(label+"-open",name+ext)
        tap(label+"-inspect","Inspect package")
        shown(label+"-manifest",profile+" ·",contains=True)
        screenshot(label+"-persisted-profile")
        # From the manifest use the native home action for the next document.
        if profile!="model":
            tap(label+"-working-home","Working documents")
    shell("am","force-stop","com.asterion.art.reconstruction")
if __name__=="__main__":main()
