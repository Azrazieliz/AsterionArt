"""Actual shared-AAR GLB opening/orbit/reopening on the isolated emulator app.

This small authored fixture qualifies asset transport and native interaction.
It is not the independently authored textured Lantern quality assessment.
"""
import hashlib
import json
from pathlib import Path

from native_representation import push
from studio_smoke import ACTIVITY, EVIDENCE, PACKAGE, screenshot, scroll_to, shell, shown, tap
from workspace_smoke import assert_source_unchanged, crop, open_file, reveal, top


SURFACE = "Surface study; select a visible surface to inspect its authored meaning"


def surface_crop():
    # Orbit controls can require scrolling on the phone viewport. Restore the
    # same viewport before each comparison, then select the native image's
    # semantic label, not the separately labelled 26-pixel panel heading.
    top()
    node = shown("asset-native-image", SURFACE)
    assert node.get("class") == "android.widget.ImageView", node.attrib
    return crop(SURFACE)


def main():
    EVIDENCE.mkdir(parents=True, exist_ok=True)
    source = Path("build/workspace-fixtures/NativeAssetWorkspace.asterion")
    push(source)
    shell("am", "force-stop", PACKAGE)
    shell("am", "start", "-W", "-n", ACTIVITY)
    scroll_to("asset-home", "Open Asterion package")
    tap("asset-home-enter", "Open Asterion package")
    open_file(source)
    shown("asset-workspace-title", "Operational surface study")
    reveal("Authored asset")
    shown("asset-semantic-authority", "Select Original authored surface")
    before = surface_crop()
    screenshot("asset-android-original")
    reveal("Rotate right")
    tap("asset-rotate", "Rotate right")
    after = surface_crop()
    assert before != after, ("native glTF orbit did not change", before, after)
    screenshot("asset-android-rotated")
    assert_source_unchanged(source)
    # Reopen through SAF; a fresh session returns to its default camera and the
    # immutable nested asset/knowledge packages remain portable.
    open_file(source)
    reveal("Authored asset")
    reopened = surface_crop()
    assert reopened == before, ("fresh native render changed", before, reopened)
    assert_source_unchanged(source)
    (EVIDENCE / "native-asset-workspace.json").write_text(json.dumps({
        "complete": True,
        "package": source.name,
        "packageSha256": hashlib.sha256(source.read_bytes()).hexdigest(),
        "originalFrameCrop": before,
        "rotatedFrameCrop": after,
        "reopenedFrameCrop": reopened,
        "sourceUnchanged": True,
        "sharedRuntime": "org.asterion.runtime; Rust scene_asset renderer",
        "scope": "small synthetic GLB transport and native Android UI regression",
        "artisticQualityEvidence": False,
        "ownerAcceptance": "not-established",
    }, indent=2) + "\n")
    shell("am", "force-stop", PACKAGE)


if __name__ == "__main__":
    main()
