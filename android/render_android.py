import argparse
import json
import re
from functools import lru_cache
from pathlib import Path

import cv2
import numpy as np
import uharfbuzz as hb
from fontTools.pens.basePen import BasePen
from fontTools.ttLib import TTFont

ROOT_DIR = Path(__file__).resolve().parent.parent
DATA_JS_PATH = ROOT_DIR / "mushaf_data.js"

COMBINING_RE = re.compile(r"[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED\u08D3-\u08FF]")
DIACRITIC_STRIP_RE = re.compile(r"[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED]")

TAJWEED_COLORS_LIGHT = {
    ".": (17, 24, 39),      # #111827
    "6": (139, 0, 0),       # #8b0000
    "4": (214, 0, 54),      # #d60036
    "5": (214, 0, 54),      # #d60036
    "3": (234, 88, 12),     # #ea580c
    "2": (184, 134, 11),    # #b8860b
    "g": (0, 153, 68),      # #009944
    "G": (0, 153, 68),
    "f": (0, 153, 68),
    "i": (0, 153, 68),
    "j": (0, 153, 68),
    "q": (0, 153, 68),
    "b": (0, 153, 68),
    "l": (148, 163, 184),   # #94a3b8
    "n": (148, 163, 184),
    "s": (148, 163, 184),
    "t": (21, 101, 192),    # #1565c0
    "k": (0, 153, 204),     # #0099cc
    "h": (17, 24, 39),      # inherit
}

TAJWEED_COLORS_DARK = {
    ".": (255, 255, 255),
    "6": (255, 77, 77),
    "4": (255, 51, 102),
    "5": (255, 51, 102),
    "3": (251, 146, 60),
    "2": (234, 179, 8),
    "g": (34, 197, 94),
    "G": (34, 197, 94),
    "f": (34, 197, 94),
    "i": (34, 197, 94),
    "j": (34, 197, 94),
    "q": (34, 197, 94),
    "b": (34, 197, 94),
    "l": (156, 163, 175),
    "n": (156, 163, 175),
    "s": (156, 163, 175),
    "t": (96, 165, 250),
    "k": (56, 189, 248),
    "h": (255, 255, 255),
}


class FlattenPolygonPen(BasePen):
    """Converts TrueType quadratic/cubic outlines into flattened polygon rings."""

    def __init__(self, glyph_set, steps: int = 6):
        super().__init__(glyph_set)
        self.steps = steps
        self.contours = []
        self._curr = []
        self._pt = (0.0, 0.0)

    def _moveTo(self, pt):
        if len(self._curr) >= 3:
            self.contours.append(self._curr)
        self._curr = [pt]
        self._pt = pt

    def _lineTo(self, pt):
        self._curr.append(pt)
        self._pt = pt

    def _qCurveToOne(self, pt1, pt2):
        p0 = self._pt
        for i in range(1, self.steps + 1):
            t = i / self.steps
            mt = 1.0 - t
            x = mt * mt * p0[0] + 2 * mt * t * pt1[0] + t * t * pt2[0]
            y = mt * mt * p0[1] + 2 * mt * t * pt1[1] + t * t * pt2[1]
            self._curr.append((x, y))
        self._pt = pt2

    def _curveToOne(self, pt1, pt2, pt3):
        p0 = self._pt
        for i in range(1, self.steps + 1):
            t = i / self.steps
            mt = 1.0 - t
            x = mt**3 * p0[0] + 3 * mt**2 * t * pt1[0] + 3 * mt * t**2 * pt2[0] + t**3 * pt3[0]
            y = mt**3 * p0[1] + 3 * mt**2 * t * pt1[1] + 3 * mt * t**2 * pt2[1] + t**3 * pt3[1]
            self._curr.append((x, y))
        self._pt = pt3

    def _closePath(self):
        if len(self._curr) >= 3:
            self.contours.append(self._curr)
        self._curr = []

    def _endPath(self):
        self._closePath()


@lru_cache(maxsize=1)
def load_mushaf_data():
    raw = DATA_JS_PATH.read_text(encoding="utf-8")
    return json.loads(raw[len("window.MUSHAF_DATA = "): -2])


@lru_cache(maxsize=16)
def load_font_bundle(font_filename: str):
    path = ROOT_DIR / font_filename
    blob = hb.Blob.from_file_path(str(path))
    face = hb.Face(blob)
    hb_font = hb.Font(face)
    tt = TTFont(str(path))
    glyph_set = tt.getGlyphSet()
    glyph_order = tt.getGlyphOrder()
    upem = tt["head"].unitsPerEm
    return hb_font, glyph_set, glyph_order, upem, {}


def get_glyph_contours(font_filename: str, gid: int):
    _, glyph_set, glyph_order, _, cache = load_font_bundle(font_filename)
    if gid in cache:
        return cache[gid]
    gname = glyph_order[gid]
    pen = FlattenPolygonPen(glyph_set, steps=5)
    glyph_set[gname].draw(pen)
    cache[gid] = pen.contours
    return pen.contours


def normalize_text(text: str, spec: str | None, riwaya: str):
    out_text = []
    out_spec = []
    n = len(text)
    i = 0
    while i < n:
        if riwaya == "warsh" and i + 1 < n and text[i] == "\u0651" and text[i + 1] == "\u0653":
            out_text.append("\u065A")
            c1 = spec[i] if spec and i < len(spec) else "."
            c2 = spec[i + 1] if spec and i + 1 < len(spec) else "."
            out_spec.append(c2 if c2 != "." else c1)
            i += 2
            continue
        ch = text[i]
        if ch == "\u06E2":
            out_text.append("\u065C")
            out_spec.append("b")
            i += 1
            continue
        if ch == " " and i + 1 < n and "\u0660" <= text[i + 1] <= "\u0669":
            out_text.append("\u202F")
            out_spec.append(".")
            i += 1
            continue
        out_text.append(ch)
        out_spec.append(spec[i] if spec and i < len(spec) else ".")
        if "\u06D6" <= ch <= "\u06DC":
            next_is_space = i + 1 < n and text[i + 1] == " "
            after_is_ayah = next_is_space and i + 2 < n and "\u0660" <= text[i + 2] <= "\u0669"
            if (next_is_space and not after_is_ayah) or i == n - 1:
                out_text.append("\u2002")
                out_spec.append(".")
        i += 1
    return "".join(out_text), ("".join(out_spec) if spec is not None else None)


def is_allah_middle_lam_tafkhim(text: str, start: int) -> bool:
    if text[start] != "ل" or start + 1 >= len(text) or text[start + 1] != "\u0651":
        return False
    prev_idx = start - 1
    while prev_idx >= 0 and COMBINING_RE.match(text[prev_idx]):
        prev_idx -= 1
    if prev_idx < 0 or text[prev_idx] != "ل":
        return False
    next_idx = start + 1
    while next_idx < len(text) and COMBINING_RE.match(text[next_idx]):
        next_idx += 1
    if next_idx >= len(text) or text[next_idx] != "ه":
        return False

    before = prev_idx - 1
    while before >= 0:
        ch = text[before]
        if ch in ("\u0650", "ي", "ى", "ۦ"):
            return False
        if ch in ("\u064E", "\u064F", "\u064B", "\u064C", "\u0670"):
            return True
        if ch in ("ٱ", "ا", " ", "\u202F", "\u2002") or COMBINING_RE.match(ch):
            before -= 1
            continue
        break
    return True


def get_effective_code(text: str, spec: str | None, i: int, mode: str) -> str:
    code = spec[i] if spec and i < len(spec) else "."
    if mode == "dag" and text[i] == "\u0670" and code == "2":
        nxt = text[i + 1] if i + 1 < len(text) else ""
        if nxt not in ("\u0653", "ا", "ى", "و", "ي"):
            code = "3"
    return code


def compute_cluster_codes(text: str, spec: str | None, mode: str, riwaya: str):
    """Return list of (start_utf16_idx, end_utf16_idx, code, extra_dx_em) per cluster."""
    clusters = []
    n = len(text)
    i = 0
    while i < n:
        start = i
        i += 1
        while i < n and COMBINING_RE.match(text[i]):
            i += 1
        cluster = text[start:i]
        code = get_effective_code(text, spec, start, mode)

        if riwaya == "warsh" and mode == "nd" and text[start] == "ل" and code == ".":
            prev_ctx = text[max(0, start - 4):start]
            next_ctx = text[start + 1:start + 5]
            if "ص" in prev_ctx and "وٰ" in next_ctx:
                code = "t"

        if mode == "nd" and code == "." and is_allah_middle_lam_tafkhim(text, start):
            code = "t"

        if riwaya == "warsh" and mode == "nd" and text[start] == "\u06D2" and code == ".":
            prev_ctx = text[max(0, start - 3):start]
            next_ctx = text[start + 1:start + 5]
            if "ش" in prev_ctx and "ء" in next_ctx:
                code = "3"

        if riwaya == "warsh" and mode == "nd" and text[start] == "ا" and code == "s":
            if (start == 0 or text[start - 1] in (" ", "\u202F")) and "\u06DF" in cluster:
                code = "."

        if riwaya == "warsh" and mode == "nd" and text[start] == "و" and code == "3":
            if spec and start + 1 < len(spec) and spec[start + 1] == "s":
                code = "."

        if mode == "do":
            for k in range(start + 1, i):
                ch = text[k]
                if ch in ("\u0670", "\u0653", "\u08F6", "\u06E5", "\u06E6", "\u06E2", "\u065C") or ("\u06D6" <= ch <= "\u06DC"):
                    continue
                m_code = get_effective_code(text, spec, k, mode)
                if m_code != ".":
                    code = m_code
        elif mode == "dag":
            code = "."
            for k in range(start + 1, i):
                ch = text[k]
                if ch in ("\u0670", "\u0653", "\u08F6", "\u065A", "\u06E5", "\u06E6", "\u06E2", "\u065C"):
                    m_code = get_effective_code(text, spec, k, mode)
                    if ch in ("\u06E2", "\u065C"):
                        m_code = "b"
                    elif ch == "\u08F6" and m_code == ".":
                        m_code = get_effective_code(text, spec, start, mode)
                        if m_code == ".":
                            m_code = "6"
                    if m_code != ".":
                        code = m_code
                        if ch in ("\u0653", "\u065A", "\u06E2", "\u065C"):
                            break
        elif mode == "waqf":
            code = "."

        dag_left = (mode == "dag" and text[start] == "ك" and "\u06EA" in cluster and "\u0670" in cluster)
        clusters.append([start, i, code, -0.15 if dag_left else 0.0])

    if mode == "dag":
        for idx in range(len(clusters) - 2):
            s0, e0, _, _ = clusters[idx]
            s1, e1, c1, _ = clusters[idx + 1]
            s2, e2, _, _ = clusters[idx + 2]
            if text[s0:e0].startswith("ح") and text[s1:e1].startswith("م") and "\u0670" in text[s1:e1] and text[s2:e2].startswith("ن"):
                clusters[idx][2] = c1
                clusters[idx + 2][2] = c1

    char_info = {}
    for s, e, code, dx_em in clusters:
        for k in range(s, e):
            char_info[k] = (code, dx_em)
    return char_info


def shape_line(font_filename: str, text: str):
    hb_font, _, _, upem, _ = load_font_bundle(font_filename)
    buf = hb.Buffer()
    buf.add_str(text)
    buf.guess_segment_properties()
    buf.direction = "rtl"
    buf.script = "arab"
    buf.language = "ar"
    hb.shape(hb_font, buf)
    return buf.glyph_infos, buf.glyph_positions, upem


def draw_shaped_layer(
    canvas: np.ndarray,
    font_filename: str,
    text: str,
    char_info: dict,
    palette: dict,
    font_px: float,
    x_right: float,
    y_base: float,
    justify_extra_per_space: float = 0.0,
):
    infos, positions, upem = shape_line(font_filename, text)
    scale = font_px / float(upem)
    total_adv = sum(p.x_advance for p in positions) * scale
    space_count = sum(1 for info in infos if text[info.cluster] == " ")
    total_w = total_adv + space_count * justify_extra_per_space

    # HarfBuzz RTL returns glyphs from LEFT to RIGHT
    cx = x_right - total_w
    cy = y_base

    for info, pos in zip(infos, positions):
        gid = info.codepoint
        cluster_idx = info.cluster
        code, dx_em = char_info.get(cluster_idx, (".", 0.0))
        color_rgb = palette.get(code, palette["."])
        color_bgr = (color_rgb[2], color_rgb[1], color_rgb[0])

        gx = cx + pos.x_offset * scale + dx_em * font_px
        gy = cy - pos.y_offset * scale

        contours = get_glyph_contours(font_filename, gid)
        if contours:
            polys = []
            for ring in contours:
                arr = np.array([[int(round(gx + px * scale)), int(round(gy - py * scale))] for px, py in ring], dtype=np.int32)
                if len(arr) >= 3:
                    polys.append(arr)
            if polys:
                cv2.fillPoly(canvas, polys, color_bgr, lineType=cv2.LINE_AA)

        adv = pos.x_advance * scale
        if text[cluster_idx] == " ":
            adv += justify_extra_per_space
        cx += adv
        cy -= pos.y_advance * scale


def get_calibration_lines(riwaya: str) -> list:
    if riwaya == "hafs":
        return [
            {"l": 1, "t": "s", "x": "صفحة الاختبار والقياس", "s": 2},
            {"l": 2, "t": "b", "x": "بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ", "s": 2, "j": "................lttt....2....lttt..3.."},
            {"l": 3, "t": "a", "x": "الٓمٓ ١ ذَٰلِكَ ٱلۡكِتَٰبُ لَا رَيۡبَۛ فِيهِۛ هُدٗى", "j": ".6666.....2............2.......tt........3.......n."},
            {"l": 4, "t": "a", "x": "ٱلصَّلَوٰةَ وَبِٱلۡأٓخِرَةِ أُوْلَٰٓئِكَ عَلَىٰ", "j": ".lttt..s2......s....tt......ss..55..........."},
            {"l": 5, "t": "a", "x": "سَوَآءٌ عَلَيۡهِمۡ إِلَّآ أَلَآ قَالُوٓاْ إِنَّا", "j": "..55..............44....44....44ss...ggg."},
            {"l": 6, "t": "a", "x": "يَجۡعَلُونَ ظُلُمَٰتٞ وَرَعۡدٞ وَبَرۡقٞ صُمُّۢ", "j": "..kk.......tt....2.n.ggtt...n.gg..tttn..gggb"},
            {"l": 7, "t": "a", "x": "مُحِيطُۢ بِٱلۡكَٰفِرِينَ ١٩ تَجۡعَلُواْ فَلَا نَزَّلۡنَا", "j": "....t.b...s....2....3.....kk................"},
            {"l": 8, "t": "a", "x": "ذَهَبَ ٱللَّهُ مَرَضٞ فَزَادَهُمُ ٱللَّهُ", "j": "..............ttti..............."},
            {"l": 9, "t": "a", "x": "كَصَيِّبٖ مِّنَ شَيۡءٖ ٱعۡبُدُواْ وَٱلۡحِجَارَةُۖ", "j": ".....nnn.gg................................"},
        ]
    return [
        {"l": 1, "t": "s", "x": "صفحة الاختبار والقياس", "s": 2},
        {"l": 2, "t": "b", "x": "بِسۡمِ اِ۬للَّهِ اِ۬لرَّحۡمَٰنِ اِ۬لرَّحِيمِ", "s": 2, "j": "....................lttt....2......lttt....."},
        {"l": 3, "t": "a", "x": "أَلَࣶمِّٓۖ ذَٰلِكَ اَ۬لۡكِتَٰبُ لَا رَيۡبَۖ فِيهِ هُدٗى", "j": "..66.6666....2..............2.......tt33.............n."},
        {"l": 4, "t": "a", "x": "اَ۬لصَّلَوٰةَ وَبِالَاخِرَةِ أُوْلَٰٓئِكَ عَلَىٰ", "j": "...lttt..s2...3tt.......ss..55..........."},
        {"l": 5, "t": "a", "x": "سَوَآءٌ عَلَيۡهِمُۥٓ إِلَّآ أَلَآ قَالُوٓاْ إِنَّا", "j": "..55......44...44....44ss...44ss...ggg."},
        {"l": 6, "t": "a", "x": "يَجۡعَلُونَ ظُلُمَٰتٞ وَرَعۡدٞ وَبَرۡقٞۖ صُمُّۢ", "j": "..kk.......tt....2.n.ggtt...n.gg..tttn..gggb"},
        {"l": 7, "t": "a", "x": "مُحِيطُۢ بِالۡكٰ۪فِرِينَۖ تَجۡعَلُواْ فَلَا نَزَّلۡنَا", "j": "....t.b...s....2....3.....kk................"},
        {"l": 8, "t": "a", "x": "ذَهَبَ اَ۬للَّهُ مَرَضٞۖ فَزَادَهُمُ اُ۬للَّهُ", "j": "................ttti..............."},
        {"l": 9, "t": "a", "x": "كَصَيِّبٖ مِّنَ شَےۡءٖ اُ۟عۡبُدُواْ وَالۡحِجَارَةُۖ", "j": ".....nnn.gg.....3....s.................."},
    ]


def render_android_page(riwaya: str, page: int, tajweed: bool = True, dark_mode: bool = False, width: int = 700) -> bytes:
    data = load_mushaf_data()
    lines = get_calibration_lines(riwaya) if page == 0 else data.get(riwaya, {}).get(str(page), [])

    ss = 2  # 2x supersampling for crisp Skia-like anti-aliasing
    w = width * ss
    h = int(round(width * (906 / 612))) * ss
    palette = TAJWEED_COLORS_DARK if dark_mode else TAJWEED_COLORS_LIGHT
    bg_rgb = (0, 0, 0) if dark_mode else (255, 253, 248)
    canvas = np.full((h, w, 3), (bg_rgb[2], bg_rgb[1], bg_rgb[0]), dtype=np.uint8)

    if not lines:
        _, enc = cv2.imencode(".png", cv2.resize(canvas, (width, h // ss), interpolation=cv2.INTER_AREA))
        return enc.tobytes()

    pad_x = int(round(w * 0.022))
    pad_y = int(round(h * 0.020))
    avail_w = w - 2 * pad_x
    base_font_px = width * 0.0585 * ss
    is_compact = len(lines) <= 10

    if is_compact:
        line_step = base_font_px * 1.58
        total_block_h = line_step * len(lines)
        start_y = (h - total_block_h) / 2.0 + base_font_px * 0.95
    else:
        line_step = (h - 2 * pad_y) / float(len(lines))
        start_y = pad_y + line_step * 0.72

    for idx, item in enumerate(lines):
        y_base = start_y + idx * line_step
        ltype = item["t"]

        if ltype == "s":
            # Clear Surah header frame
            box_h = line_step * 0.80
            y0 = int(round(y_base - box_h * 0.68))
            y1 = int(round(y0 + box_h))
            border_c = (71, 85, 105) if dark_mode else (30, 41, 59)
            fill_c = (15, 23, 42) if dark_mode else (241, 245, 249)
            cv2.rectangle(canvas, (pad_x, y0), (w - pad_x, y1), fill_c, -1)
            cv2.rectangle(canvas, (pad_x, y0), (w - pad_x, y1), border_c, max(2, ss))

            sura_font = f"{riwaya}.ttf"
            infos, positions, upem = shape_line(sura_font, item["x"])
            s_px = base_font_px * 0.96
            tw = sum(p.x_advance for p in positions) * (s_px / upem)
            cx_center = (w + tw) / 2.0
            char_info = {k: (".", 0.0) for k in range(len(item["x"]))}
            draw_shaped_layer(canvas, sura_font, item["x"], char_info, palette, s_px, cx_center, y_base)
            continue

        norm_text, norm_spec = normalize_text(item["x"], item.get("j"), riwaya)
        next_item = lines[idx + 1] if idx + 1 < len(lines) else None
        base_len = len(DIACRITIC_STRIP_RE.sub("", item["x"]))
        is_centered = (ltype == "b") or (page <= 2) or (next_item and next_item["t"] == "s") or (base_len < 33)

        # Measure width using main font to compute fit scale & justify spacing
        measure_font = f"{riwaya}_nd.ttf" if (tajweed and norm_spec) else f"{riwaya}.ttf"
        infos_m, pos_m, upem_m = shape_line(measure_font, norm_text)
        line_px = base_font_px
        natural_w = sum(p.x_advance for p in pos_m) * (line_px / upem_m)
        if natural_w > avail_w:
            line_px *= avail_w / natural_w
            natural_w = avail_w

        if is_centered:
            x_right = (w + natural_w) / 2.0
            extra_space = 0.0
        else:
            x_right = w - pad_x
            space_cnt = sum(1 for info in infos_m if norm_text[info.cluster] == " ")
            extra_space = (avail_w - natural_w) / space_cnt if space_cnt > 0 and natural_w < avail_w else 0.0

        if tajweed and norm_spec:
            layers = [
                (f"{riwaya}_nd.ttf", "nd"),
                (f"{riwaya}_do.ttf", "do"),
            ]
            if re.search(r"[\u0670\u0653\u08F6\u065A\u06E5\u06E6\u06E2\u065C]", norm_text):
                layers.append((f"{riwaya}_dag.ttf", "dag"))
            if re.search(r"[\u06D6-\u06DC]", norm_text):
                layers.append((f"{riwaya}_waqf.ttf", "waqf"))

            for fn, mode in layers:
                c_info = compute_cluster_codes(norm_text, norm_spec, mode, riwaya)
                draw_shaped_layer(canvas, fn, norm_text, c_info, palette, line_px, x_right, y_base, extra_space)
        else:
            c_info = {k: (".", 0.0) for k in range(len(norm_text))}
            draw_shaped_layer(canvas, f"{riwaya}.ttf", norm_text, c_info, palette, line_px, x_right, y_base, extra_space)

    out_img = cv2.resize(canvas, (width, h // ss), interpolation=cv2.INTER_AREA)
    _, enc = cv2.imencode(".png", out_img)
    return enc.tobytes()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Android HarfBuzz Mushaf Simulator")
    parser.add_argument("--riwaya", choices=["hafs", "warsh"], default="warsh")
    parser.add_argument("--page", type=int, default=4)
    parser.add_argument("--neutral", action="store_true")
    parser.add_argument("--dark", action="store_true")
    parser.add_argument("--width", type=int, default=700)
    parser.add_argument("--out", type=str, default=str(Path(__file__).parent / "test_output.png"))
    args = parser.parse_args()

    png_bytes = render_android_page(
        args.riwaya, args.page, tajweed=not args.neutral, dark_mode=args.dark, width=args.width
    )
    Path(args.out).write_bytes(png_bytes)
    print(f"Rendered {args.riwaya} page {args.page} -> {args.out} ({len(png_bytes)/1024:.1f} KB)")
