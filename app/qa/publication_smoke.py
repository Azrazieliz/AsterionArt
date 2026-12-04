"""Create and author an ordinary native document through actual Android controls."""
import re
from studio_smoke import ACTIVITY,adb,shell,screen,shown,tap,scroll_to,screenshot,EVIDENCE

def edit(label,name,value):
    scroll_to(label,name)
    nodes=screen(label)
    node=next(n for n in nodes if n.get("class")=="android.widget.EditText" and n.get("content-desc")==name)
    l,t,r,b=map(int,re.findall(r"\d+",node.get("bounds","")))
    shell("input","tap",str((l+r)//2),str((t+b)//2))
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
    shell("am","force-stop","com.asterion.art.reconstruction")
if __name__=="__main__":main()
