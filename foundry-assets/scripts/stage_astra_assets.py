"""Retain the donor offline model contract using one Astra runtime, not a second ONNX copy."""
import argparse
import os
from pathlib import Path
import shutil
import tempfile
from prepare_native import (
    MODEL, POSE_MODEL, obtain, obtain_reconstruction_models, embed_reconstruction,
    verify_reconstruction_archive, EMBEDDED_PACK,
)

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--stage", type=Path, required=True)
    args = parser.parse_args()
    stage = args.stage.resolve()
    stage.parent.mkdir(parents=True, exist_ok=True)
    cache = stage.parent / "foundry-model-downloads"
    cache.mkdir(parents=True, exist_ok=True)
    model_dir = os.environ.get("FOUNDRY_MODELS_DIR") or None
    model_archive = os.environ.get("FOUNDRY_MODEL_ARCHIVE") or None
    if not model_dir and not model_archive:
        model_dir = obtain_reconstruction_models(cache / "reconstruction-models")
    with tempfile.TemporaryDirectory(prefix="foundry-assets-", dir=stage.parent) as tmp:
        root = Path(tmp)
        assets = root / "assets"
        assets.mkdir()
        (assets / "licenses").mkdir()
        embed_reconstruction(root, model_dir, model_archive, True)
        verify_reconstruction_archive(assets / EMBEDDED_PACK)
        for name in (MODEL, POSE_MODEL):
            model = obtain(cache, name)
            with model.open("rb") as stream:
                if stream.read(8)[4:8] != b"TFL3":
                    raise ValueError(f"Invalid LiteRT model identifier: {name}")
            shutil.copyfile(model, assets / name)
        licenses = Path(__file__).resolve().parents[1] / "third-party"
        for name in ("MIDAS-LICENSE", "ONNXRUNTIME-LICENSE", "TRIPOSR-LICENSE",
                     "TRIPOSR-NOTICES", "MOVENET-LICENSE", "MOVENET-NOTICES"):
            shutil.copyfile(licenses / name, assets / "licenses" / name)
        # Promote only the verified complete asset set. Keep the download cache.
        if stage.exists():
            shutil.rmtree(stage)
        assets.rename(stage)
    print("Verified original embedded Foundry model archive, depth and pose assets")

if __name__ == "__main__":
    main()
