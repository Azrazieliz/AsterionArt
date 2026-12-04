"""Open an actual embedded asset package via Astra and Android's document picker."""
import re
from pathlib import Path
from studio_smoke import ACTIVITY,adb,shell,screen,shown,tap,screenshot,EVIDENCE

def main():
    EVIDENCE.mkdir(exist_ok=True,parents=True)
    file=Path(__file__).parent/"fixtures"/"Acoustics.astk"
    adb("push",str(file),"/sdcard/Download/Acoustics.astk")
    shell("am","broadcast","-a","android.intent.action.MEDIA_SCANNER_SCAN_FILE","-d","file:///sdcard/Download/Acoustics.astk")
    shell("am","start","-W","-n",ACTIVITY)
    shown("reader-home","3D Foundry",contains=True)
    name="Open Asterion package"
    width,height=map(int,re.findall(r"(\d+)x(\d+)",adb("shell","wm","size").decode())[-1])
    for step in range(10):
        if any(n.get("text")==name for n in screen("knowledge-tools")):break
        shell("input","swipe",str(width//2),str(height*3//4),str(width//2),str(height//3),"450")
    tap("knowledge-entry",name)
    shown("knowledge-reader",name,contains=True)
    tap("knowledge-picker",name,contains=True)
    if not any(n.get("text")=="Acoustics.astk" for n in screen("knowledge-documents")):
        tap("document-roots","Show roots",contains=True)
        tap("document-downloads","Downloads")
    tap("knowledge-selected","Acoustics.astk")
    tap("knowledge-inspect","Inspect package")
    tap("knowledge-nested","Open Echo",contains=True)
    tap("knowledge-waveform","waveform",contains=True)
    shown("knowledge-meaning","sampleRate",contains=True)
    screenshot("knowledge-embedded-object")
    tap("asset-return","Package objects",contains=True)
    tap("asset-time","sampleTime",contains=True)
    tap("asset-parameters","Named inputs as JSON")
    shell("input","keyevent","KEYCODE_MOVE_END","KEYCODE_DPAD_LEFT","KEYCODE_DEL","KEYCODE_2")
    shell("input","keyevent","KEYCODE_BACK")
    shown("asset-input",'{"seconds":2}')
    tap("asset-execute","Execute operator",contains=True)
    shown("asset-receipt",'"result": 16000',contains=True)
    screenshot("knowledge-native-execution")
    shell("am","force-stop","com.asterion.art.reconstruction")
if __name__=="__main__":main()
