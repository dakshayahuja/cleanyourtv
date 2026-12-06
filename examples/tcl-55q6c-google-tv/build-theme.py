"""Assemble the TCL 55Q6C theme folder: this folder's config.json plus every picture of the source themes.

The pictures stay in their own theme folders (with their CREDITS.md); this copies them into one shuffled
collection, each renamed <theme>-<file> so names never collide, and merges their captions.txt.

    python3 -I examples/tcl-55q6c-google-tv/build-theme.py [out_dir]
    TV_HOST=<tv ip> tools/theme.sh <out_dir>

out_dir defaults to ~/Documents/cleanyourtv-work/tv-theme and is replaced on every run.
"""
import json
import shutil
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
THEMES = HERE.parents[1] / "themes"
# Every picture set from the 3.6 gallery the owner chose: drawn (CC0), NASA (public domain), Wikimedia (CC BY/BY-SA).
SOURCES = ["ridgelines", "stockholm", "nature-calm", "aerial", "twilight"]
PICTURE = {".jpg", ".jpeg", ".png", ".webp"}


def main() -> None:
    out = Path(sys.argv[1]).expanduser() if len(sys.argv) > 1 else Path.home() / "Documents/cleanyourtv-work/tv-theme"
    if out.exists():
        shutil.rmtree(out)
    walls = out / "wallpapers"
    walls.mkdir(parents=True)
    shutil.copy2(HERE / "config.json", out / "config.json")

    captions = []
    count = 0
    for theme in SOURCES:
        src = THEMES / theme / "wallpapers"
        names = {}
        cap = src / "captions.txt"
        if cap.exists():
            for line in cap.read_text(encoding="utf-8").splitlines():
                if "\t" in line and not line.startswith("#"):
                    f, name = line.split("\t", 1)
                    names[f.strip()] = name.strip()
        for pic in sorted(src.iterdir()):
            if pic.suffix.lower() not in PICTURE:
                continue
            target = f"{theme}-{pic.name}"
            shutil.copy2(pic, walls / target)
            count += 1
            if pic.name in names:
                captions.append(f"{target}\t{names[pic.name]}")
    (walls / "captions.txt").write_text(
        "# Merged from the source themes' captions.txt; credits are in themes/<name>/CREDITS.md\n"
        + "\n".join(captions) + "\n", encoding="utf-8")
    print(f"{out}: {count} pictures from {', '.join(SOURCES)}")


if __name__ == "__main__":
    main()
