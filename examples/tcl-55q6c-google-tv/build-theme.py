"""Assemble the TCL 55Q6C theme folder: this folder's config.json plus every picture of the source themes.

The pictures stay in their own theme folders (with their CREDITS.md); this copies them into one shuffled
collection, each renamed <theme>-<file> so names never collide, and merges their captions.txt.

    python3 -I examples/tcl-55q6c-google-tv/build-theme.py [--christmas] [out_dir]
    TV_HOST=<tv ip> tools/theme.sh <out_dir>

--christmas builds the Christmas pictures alone, for the weeks the festive skin is on; without it, the usual set.
out_dir defaults to ~/Documents/cleanyourtv-work/tv-theme.nosync (".nosync" keeps iCloud from making
" 2" copies of the pictures) and is replaced on every run.
"""
import json
import shutil
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
THEMES = HERE.parents[1] / "themes"
# The picture sets the owner kept from the 3.6 gallery: Ridgelines, Nature (calm) and Twilight, plus two from 3.8's
# PrismUI. None takes every picture of the theme; a list names the ones to take.
USUAL = {"ridgelines": None, "nature-calm": None, "twilight": None, "prismui": ["02-peaks.jpg", "03-rain-noir.jpg"]}
CHRISTMAS = {"christmas": None}
PICTURE = {".jpg", ".jpeg", ".png", ".webp"}


def main() -> None:
    args = sys.argv[1:]
    sources = CHRISTMAS if "--christmas" in args else USUAL
    args = [a for a in args if a != "--christmas"]
    if len(args) > 1 or any(a.startswith("-") for a in args):
        sys.exit("usage: build-theme.py [--christmas] [out_dir]")   # out_dir is wiped: never guess at it
    out = Path(args[0]).expanduser() if args else Path.home() / "Documents/cleanyourtv-work/tv-theme.nosync"
    if out.exists():
        shutil.rmtree(out)
    walls = out / "wallpapers"
    walls.mkdir(parents=True)
    shutil.copy2(HERE / "config.json", out / "config.json")

    captions = []
    count = 0
    for theme, only in sources.items():
        src = THEMES / theme / "wallpapers"
        names = {}
        cap = src / "captions.txt"
        if cap.exists():
            for line in cap.read_text(encoding="utf-8").splitlines():
                if "\t" in line and not line.startswith("#"):
                    f, name = line.split("\t", 1)
                    names[f.strip()] = name.split(" · ")[0].strip()   # title only; the credit is in CREDITS.md
        for pic in sorted(src.iterdir()):
            if pic.suffix.lower() not in PICTURE or (only and pic.name not in only):
                continue
            target = f"{theme}-{pic.name}"
            shutil.copy2(pic, walls / target)
            count += 1
            plain = pic.stem.lstrip("0123456789-").replace("-", " ").capitalize()
            captions.append(f"{target}\t{names.get(pic.name, plain)}")
    (walls / "captions.txt").write_text(
        "# Merged from the source themes' captions.txt; credits are in themes/<name>/CREDITS.md\n"
        + "\n".join(captions) + "\n", encoding="utf-8")
    write_index(out, captions)
    print(f"{out}: {count} pictures from {', '.join(sources)}")


def write_index(out: Path, captions: list) -> None:
    """index.html beside the pictures: every one of them with its caption, to look through on the Mac."""
    import html
    cards = []
    for i, line in enumerate(captions, 1):
        name, caption = line.split("\t", 1)
        cards.append(f'<figure><img loading="lazy" src="wallpapers/{html.escape(name)}">'
                     f'<figcaption><b>{i}. {html.escape(caption)}</b><span>{html.escape(name)}</span></figcaption></figure>')
    (out / "index.html").write_text(
        '<!doctype html><meta charset=utf-8><meta name=viewport content="width=device-width,initial-scale=1">'
        '<title>TV Wallpapers</title><style>body{background:#0e0f12;color:#e6edf3;font:15px system-ui;margin:0;'
        'padding:16px}.g{display:grid;grid-template-columns:repeat(auto-fill,minmax(min(100%,320px),1fr));gap:12px}'
        'figure{margin:0;background:#161b22;border-radius:8px;overflow:hidden}img{width:100%;aspect-ratio:16/9;'
        'object-fit:cover;display:block}figcaption{padding:8px;display:flex;flex-direction:column}'
        'span{color:#9aa7b4;font-size:12px}</style>'
        f'<h1>{len(cards)} wallpapers in shuffle</h1><div class=g>{"".join(cards)}</div>\n', encoding="utf-8")


if __name__ == "__main__":
    main()
