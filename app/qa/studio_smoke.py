"""Exercise the isolated Studio APK on the GitHub Actions emulator."""

from pathlib import Path
import re
import shlex
import subprocess
import time
from xml.etree import ElementTree


SERIAL = "emulator-5554"
PACKAGE = "com.asterion.art.reconstruction"
ACTIVITY = f"{PACKAGE}/com.asterion.art.studio.StudioActivity"
EVIDENCE = Path("build/studio-qa")


def adb(*args: str, timeout: int = 15) -> bytes:
    return subprocess.check_output(["adb", "-s", SERIAL, *args], timeout=timeout)


def shell(*args: str) -> None:
    adb("shell", shlex.join(args))


def screen(label: str) -> list[ElementTree.Element]:
    for attempt in range(5):
        response = adb("exec-out", "uiautomator", "dump", "/dev/tty", timeout=30)
        match = re.search(rb"<hierarchy\b.*?</hierarchy>", response, re.DOTALL)
        if match is not None:
            break
        (EVIDENCE / f"{label}-dump-{attempt}.txt").write_bytes(response)
        time.sleep(1)
    else:
        screenshot(label + "-unavailable")
        raise RuntimeError(response.decode(errors="replace"))
    (EVIDENCE / f"{label}.xml").write_bytes(match[0])
    return list(ElementTree.fromstring(match[0]).iter("node"))


def shown(label: str, expected: str, *, contains: bool = False) -> ElementTree.Element:
    for _ in range(4):
        nodes = screen(label)
        for node in nodes:
            labels = [node.get("text", ""), node.get("content-desc", "")]
            if any(text == expected or (contains and expected in text) for text in labels):
                return node
        time.sleep(.5)
    screenshot(label + "-missing")
    labels = sorted({n.get("text", "") or n.get("content-desc", "") for n in nodes} - {""})
    raise AssertionError(f"{expected!r} was missing at {label}; observed labels: {labels!r}.")


def scroll_to(label: str, expected: str, *, upward: bool = False) -> None:
    for _ in range(12):
        nodes = screen(label)
        if any(expected in (n.get("text"), n.get("content-desc")) for n in nodes):
            return
        regions = [n for n in nodes if n.get("scrollable") == "true"]
        if not regions:
            break
        left, top, right, bottom = map(int, re.findall(r"\d+", regions[0].get("bounds", "")))
        x = str((left + right) // 2)
        high, low = str(top + (bottom-top)//4), str(bottom - (bottom-top)//4)
        start, end = (high, low) if upward else (low, high)
        shell("input", "swipe", x, start, x, end, "400")
    shown(label, expected)


def tap(label: str, expected: str, *, contains: bool = False) -> None:
    node = shown(label, expected, contains=contains)
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds", "")))
    shell("input", "tap", str((left + right) // 2), str((top + bottom) // 2))


def share_scene(text: str) -> None:
    shell("am", "start", "-W", "-n", ACTIVITY, "-a", "android.intent.action.SEND",
          "-t", "text/plain", "--es", "android.intent.extra.TEXT", text)


def screenshot(label: str) -> None:
    (EVIDENCE / f"{label}.png").write_bytes(adb("exec-out", "screencap", "-p"))


def main() -> None:
    shell("am", "start", "-W", "-n", ACTIVITY)
    shown("astra-home", "3D Foundry")
    tap("foundry-navigation", "3D Foundry")
    # A clean emulator can show Android's notification dialog before Foundry.
    for node in screen("foundry-system-dialog"):
        if (node.get("package", "").endswith("permissioncontroller") and
                node.get("resource-id", "").endswith("/permission_deny_button")):
            tap("foundry-notification-choice", node.get("text"))
            break
    shown("foundry-development", "embedded reconstruction weights are absent", contains=True)
    scroll_to("foundry-creation", "From a description")
    screenshot("foundry-creation")
    tap("foundry-return", "Astra")
    tap("writer-navigation", "Writer", contains=True)
    shown("writer-workspace", "New manuscript")
    screenshot("writer-workspace")
    tap("writer-return", "Astra")
    tap("sound-navigation", "Sound", contains=True)
    scroll_to("sound-workspace", "Save creation draft")
    screenshot("sound-workspace")
    scroll_to("sound-header", "Astra", upward=True)
    tap("sound-return", "Astra")
    tap("creation-modes", "Artwork", contains=True)
    shown("artwork-editor", "Start creation")
    tap("artwork-references", "Add reference")
    shown("reference-sheet", "Add Character Sheet")
    shown("reference-sources", "Browse files")
    screenshot("reference-picker")
    shell("input", "keyevent", "BACK")

    harbor = "Winter harbor at dawn. A signal lamp reflects across the breakwater."
    tower = "Inside a glass observatory, violet clouds race around the tower."
    share_scene(harbor)
    shown("writer-harbor-scene", harbor, contains=True)
    share_scene(tower)
    shown("writer-tower-scene", tower, contains=True)
    screenshot("animation-draft")
    tap("animation-draft", "Start creation")
    shown("queued-animation", "Blocked")
    shown("blocked-dependency", "production Anime runtime", contains=True)
    screenshot("queued-work")

    shell("am", "force-stop", PACKAGE)
    shell("am", "start", "-W", "-n", ACTIVITY)
    tap("restored-studio", "Projects")
    shown("restored-queue", "Blocked")
    shown("restored-first-writer-draft", "Winter harbor at dawn", contains=True)
    shown("restored-second-writer-draft", "Inside a glass observatory", contains=True)
    screenshot("restored-projects")


if __name__ == "__main__":
    EVIDENCE.mkdir(parents=True, exist_ok=True)
    try:
        main()
    finally:
        (EVIDENCE / "logcat.txt").write_bytes(adb("logcat", "-d", "-s", "AndroidRuntime:E"))
