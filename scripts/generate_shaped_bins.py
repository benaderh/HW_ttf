import json
import struct
import time
from pathlib import Path
import uharfbuzz as hb
from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app" / "src" / "main" / "assets"

def normalize_text(text: str, riwaya: str) -> str:
    out = []
    n = len(text)
    i = 0
    while i < n:
        if riwaya == "warsh" and i + 1 < n and text[i] == "\u0651" and text[i + 1] == "\u0653":
            out.append("\u065A")
            i += 2
            continue
        ch = text[i]
        if ch == "\u06E2":
            out.append("\u065C")
            i += 1
            continue
        if ch == " " and i + 1 < n and "\u0660" <= text[i + 1] <= "\u0669":
            out.append("\u202F")
            i += 1
            continue
        out.append(ch)
        if "\u06D6" <= ch <= "\u06DC":
            next_is_space = (i + 1 < n and text[i + 1] == " ")
            after_is_ayah = next_is_space and (i + 2 < n and "\u0660" <= text[i + 2] <= "\u0669")
            if (next_is_space and not after_is_ayah) or (i == n - 1):
                out.append("\u2002")
        i += 1
    return "".join(out)

def main():
    t0 = time.time()
    data = json.loads((ASSETS / "mushaf_data.json").read_text(encoding="utf-8"))
    layers = ["nd", "do", "dag", "waqf"]

    for riwaya in ["hafs", "warsh"]:
        words = set()
        for p, lines in data[riwaya].items():
            for line in lines:
                if line.get("t") == "s":
                    continue
                norm = normalize_text(line.get("x", ""), riwaya)
                for w in norm.split(" "):
                    if w:
                        words.add(w)
        word_list = sorted(words)

        hb_fonts = []
        non_empty = []
        for layer in layers:
            path = ASSETS / f"{riwaya}_{layer}.ttf"
            ft = TTFont(str(path))
            glyf = ft["glyf"]
            ne = set()
            for gid, gname in enumerate(ft.getGlyphOrder()):
                gl = glyf[gname]
                if gl.numberOfContours != 0:
                    ne.add(gid)
            non_empty.append(ne)
            blob = hb.Blob.from_file_path(str(path))
            hb_fonts.append(hb.Font(hb.Face(blob)))

        out_path = ASSETS / f"shaped_{riwaya}.bin"
        with open(out_path, "wb") as f:
            f.write(struct.pack("<I", len(word_list)))
            for w in word_list:
                wb = w.encode("utf-8")
                glyphs = []
                total_adv = 0
                for l_idx in range(4):
                    buf = hb.Buffer()
                    buf.add_str(w)
                    buf.guess_segment_properties()
                    buf.cluster_level = hb.BufferClusterLevel.CHARACTERS
                    hb.shape(hb_fonts[l_idx], buf)
                    ne = non_empty[l_idx]
                    if l_idx == 0:
                        total_adv = sum(p.x_advance for p in buf.glyph_positions)
                    cx = 0
                    cy = 0
                    for info, pos in zip(buf.glyph_infos, buf.glyph_positions):
                        gid = info.codepoint
                        if gid in ne:
                            # Store absolute pen position relative to word start (x_pen, y_pen)
                            gx = cx + pos.x_offset
                            gy = cy + pos.y_offset
                            glyphs.append((l_idx, gid, info.cluster, gx, gy))
                        cx += pos.x_advance
                        cy += pos.y_advance

                f.write(struct.pack("<HiH", len(wb), total_adv, len(glyphs)))
                f.write(wb)
                for l_idx, gid, cluster, gx, gy in glyphs:
                    f.write(struct.pack("<BHHhh", l_idx, gid, cluster, gx, gy))

        print(f"{riwaya}: {len(word_list)} words -> {out_path.stat().st_size / 1024:.1f} KB")

    print(f"Done in {time.time() - t0:.2f}s")

if __name__ == "__main__":
    main()
