"""Standardize mark-to-base HORIZONTAL centering AND mark-to-base / mark-to-mark
VERTICAL clearances across ALL shaped words in app/src/main/assets/shaped_hafs.bin
and shaped_warsh.bin using real TTF glyph bounding boxes (fontTools).

Fixes the systematic leftward GPOS anchor shift (-160 to -624 units) present in
hafs.ttf / warsh.ttf HarfBuzz output so every fatha, kasra, damma, sukun, shadda,
tanween, hamza, and dagger alif sits centered over/under its own base letter.
"""
import struct
import sys
from collections import Counter
from fontTools.ttLib import TTFont

sys.stdout.reconfigure(encoding='utf-8')


def get_bboxes(path):
    tt = TTFont(path)
    glyf = tt['glyf']
    names = tt.getGlyphOrder()
    out = {}
    for gid, gn in enumerate(names):
        g = glyf[gn]
        if hasattr(g, 'xMin'):
            out[gid] = (g.xMin, g.yMin, g.xMax, g.yMax)
    return out


def load_shaped(path):
    entries = []
    with open(path, 'rb') as f:
        buf = f.read()
    pos = 0
    n = struct.unpack_from('<I', buf, pos)[0]
    pos += 4
    for _ in range(n):
        wl, adv, ng = struct.unpack_from('<HiH', buf, pos)
        pos += 8
        w = buf[pos:pos + wl].decode('utf-8')
        pos += wl
        gs = [list(struct.unpack_from('<BHHhh', buf, pos + 9 * i)) for i in range(ng)]
        pos += ng * 9
        entries.append((w, adv, gs))
    return entries


def save_shaped(path, entries):
    chunks = [struct.pack('<I', len(entries))]
    for w, adv, gs in entries:
        wb = w.encode('utf-8')
        chunks.append(struct.pack('<HiH', len(wb), adv, len(gs)))
        chunks.append(wb)
        for layer, gid, cl, gx, gy in gs:
            gx = max(-32768, min(32767, int(gx)))
            gy = max(-32768, min(32767, int(gy)))
            chunks.append(struct.pack('<BHHhh', layer, gid, cl, gx, gy))
    with open(path, 'wb') as f:
        f.write(b''.join(chunks))


def x_overlap(b1, b2):
    return min(b1[2], b2[2]) - max(b1[0], b2[0])


def y_overlap(b1, b2):
    return min(b1[3], b2[3]) - max(b1[1], b2[1])


def box_for(g, bbs):
    layer, gid, cl, gx, gy = g
    bb = bbs[layer].get(gid)
    if not bb:
        return None
    return (gx + bb[0], gy + bb[1], gx + bb[2], gy + bb[3])


def center_x(bb):
    return (bb[0] + bb[2]) * 0.5


# Marks to horizontally center on their own base glyph's bounding-box center
CENTER_LAYER1_GIDS = {
    101,  # fathatan (regular)
    102,  # dammatan
    103,  # kasratan
    104,  # fatha
    105,  # damma
    106,  # kasra
    110,  # hamza above
    111,  # hamza below
    113,  # fathatan (uni0657)
    251,  # sukun (uni06E1)
    287,  # shadda
    288,  # shadda variant
}


def standardize(riw):
    bbs = {
        0: get_bboxes(f'{riw}_nd.ttf'),
        1: get_bboxes(f'{riw}_do.ttf'),
        2: get_bboxes(f'{riw}_dag.ttf'),
        3: get_bboxes(f'{riw}_waqf.ttf'),
    }
    iqlab_gid = 1412 if riw == 'hafs' else 1451
    bin_path = f'app/src/main/assets/shaped_{riw}.bin'
    entries = load_shaped(bin_path)

    stats = Counter()

    for idx_entry, (w, adv, gs) in enumerate(entries):
        # 0a. Open-gap kerning + 45%/55% placement for dagger alif (gid=138):
        #     When there is an open gap (own_xMin > next_xMax, e.g. اَبۡوَٰبٗا, ذَٰلِكَ):
        #     - Expand the gap to at least (dag_w + 110) = 282 so dagger alif never touches either letter.
        #     - Place dagger alif at 45% from its OWN letter (right) / 55% from the NEXT letter (left).
        dag_bb = bbs[2].get(138)
        if dag_bb is not None:
            dag_w = dag_bb[2] - dag_bb[0]
            min_gap = dag_w + 110
            # Collect indices of dagger alifs (process right-to-left by cluster)
            dag_indices = [i for i, g in enumerate(gs) if g[0] == 2 and g[1] == 138]
            dag_indices.sort(key=lambda i: gs[i][2])
            for di in dag_indices:
                bases_now = sorted(
                    [(g, box_for(g, bbs)) for g in gs if g[0] == 0 and box_for(g, bbs) is not None],
                    key=lambda x: x[0][2],
                )
                d_cl = gs[di][2]
                own_idx = max([i for i, (bg, _) in enumerate(bases_now) if bg[2] <= d_cl], default=None)
                if own_idx is not None and own_idx + 1 < len(bases_now):
                    own_bb = bases_now[own_idx][1]
                    next_bg, next_bb = bases_now[own_idx + 1]
                    gap = own_bb[0] - next_bb[2]
                    if gap > 0:
                        if gap < min_gap:
                            extra = min_gap - gap
                            cutoff_cl = next_bg[2]
                            for gg in gs:
                                if gg[2] < cutoff_cl:
                                    gg[3] += extra
                            adv += extra
                            own_bb = (own_bb[0] + extra, own_bb[1], own_bb[2] + extra, own_bb[3])
                            gap = own_bb[0] - next_bb[2]
                            stats['dag_gap_expanded'] += 1
                        mb = box_for(gs[di], bbs)
                        if mb is not None:
                            # 45% from own letter (right), 55% from next letter (left)
                            target_cx = own_bb[0] - 0.45 * gap
                            dx = target_cx - center_x(mb)
                            if abs(dx) > 5:
                                gs[di][3] += int(round(dx))
                                stats['dag_45_55_placed'] += 1
            entries[idx_entry] = (w, adv, gs)

        bases = []
        for g in gs:
            if g[0] == 0:
                bb = box_for(g, bbs)
                if bb is not None:
                    bases.append((g, bb))

        def own_base_for(cl):
            best = None
            for bg, bb in bases:
                if bg[2] <= cl:
                    if best is None or bg[2] > best[0][2]:
                        best = (bg, bb)
            return best

        # 0b. HORIZONTAL centering of layer-1 marks on own base glyph center
        for g in gs:
            layer, gid, cl, gx, gy = g
            if layer != 1 or gid not in CENTER_LAYER1_GIDS:
                continue

            mb = box_for(g, bbs)
            if mb is None:
                continue
            best = own_base_for(cl)
            if best is None:
                continue
            bg, bb = best
            bcx = center_x(bb)
            mcx = center_x(mb)
            dx = bcx - mcx

            # For standard layer 1 marks: center precisely whenever |dx| > 60
            # (preserves tiny intentional optical tweaks while eliminating big shifts)
            if abs(dx) > 60:
                # Cap extreme shifts on very wide ligatures
                g[3] += int(round(max(-520, min(520, dx))))
                stats[f'hcenter_1_{gid}'] += 1

        # 0c. Stacked ligature mark separation (fixes user-reported cases across ALL 604 pages):
        #     - ب/ت/ث/ي/ن (990..994) stacked over ج/ح/خ (995..998):
        #       shift the 2nd letter's (ج/ح/خ) mark LEFT (-320) so it clears the 1st letter's mark
        #     - ل (999) stacked over ج/ح/خ (1000..1002):
        #       shift ل's sukun (251) LEFT (-240) (e.g. بِالۡحَقِّ, اِ۬لۡحَقَّ, بِالۡخُنَّسِ)
        g0_ids = {bg[1] for bg, _ in bases}
        has_bjh_stack = bool(g0_ids & {990, 991, 992, 993, 994}) and bool(g0_ids & {995, 996, 997, 998})
        has_lhx_stack = (999 in g0_ids) and bool(g0_ids & {1000, 1001, 1002})
        if has_bjh_stack:
            for g in gs:
                if g[0] == 1 and g[1] in (104, 105, 251, 287, 288):
                    best = own_base_for(g[2])
                    if best is not None and best[0][1] in (995, 996, 997, 998):
                        g[3] -= 320
                        stats['stacked_bjh_mark_left'] += 1
        if has_lhx_stack:
            for g in gs:
                if g[0] == 1 and g[1] == 251:
                    best = own_base_for(g[2])
                    if best is not None and best[0][1] == 999:
                        g[3] -= 240
                        stats['stacked_lhx_sukun_left'] += 1

        # 1. Mark-to-own-base VERTICAL clearance (layer 1 marks ONLY; never lift dagger alif 138)
        for g in gs:
            layer, gid, cl, gx, gy = g
            if layer != 1:
                continue

            mb = box_for(g, bbs)
            if mb is None:
                continue
            best = own_base_for(cl)
            if best is None:
                continue
            bg, bb = best

            # Below-marks: kasra (106)
            if layer == 1 and gid == 106:
                target_top = min(-70, bb[1] - 70) if x_overlap(mb, bb) > 20 else -70
                if mb[3] > target_top:
                    dy = max(target_top - mb[3], -420)
                    g[4] += dy
                    stats['kasra_lowered'] += 1
                continue

            # Above-marks: fatha (104), damma (105), sukun (251), fathatan (101/113)
            if layer == 1 and gid in (101, 104, 105, 113, 251):
                if x_overlap(mb, bb) > 35:
                    pad = 65
                    needed = (bb[3] + pad) - mb[1]
                    if needed > 0 and y_overlap(mb, bb) > 25:
                        g[4] += min(needed, 420)
                        stats[f'lift_{layer}_{gid}'] += 1

        # 2. Mark-to-mark VERTICAL clearance (same word)
        for i in range(len(gs)):
            g1 = gs[i]
            if g1[0] not in (1, 2):
                continue
            b1 = box_for(g1, bbs)
            if b1 is None:
                continue
            for j in range(len(gs)):
                if i == j:
                    continue
                g2 = gs[j]
                if g2[0] not in (1, 2):
                    continue
                b2 = box_for(g2, bbs)
                if b2 is None:
                    continue
                if x_overlap(b1, b2) <= 25 or y_overlap(b1, b2) <= 25:
                    continue

                if g1[0] == 1 and g1[1] == 104 and g2[0] == 1 and g2[1] == 110:
                    dy = (b2[3] + 60) - b1[1]
                    if dy > 0:
                        g1[4] += min(dy, 450)
                        b1 = box_for(g1, bbs)
                        stats['fatha_over_hamza'] += 1
                elif g1[0] == 1 and g1[1] == 106 and g2[0] == 1 and g2[1] == 111:
                    dy = (b2[1] - 60) - b1[3]
                    if dy < 0:
                        g1[4] += max(dy, -400)
                        b1 = box_for(g1, bbs)
                        stats['kasra_under_hamza'] += 1
                elif g1[0] == 2 and g1[1] == iqlab_gid and g2[0] == 1 and g2[1] in (104, 105, 287, 288):
                    cl1 = g1[2]
                    if cl1 > 0 and w[cl1 - 1] in ('\u0650', '\u064D'):
                        continue
                    dy = (b2[3] + 75) - b1[1]
                    if dy > 0:
                        g1[4] += min(dy, 520)
                        b1 = box_for(g1, bbs)
                        stats['iqlab_over_mark'] += 1

    save_shaped(bin_path, entries)
    print(f'=== {riw} STANDARDIZED ({len(entries)} words) ===')
    for k, v in sorted(stats.items()):
        print(f'  {k}: {v}')


if __name__ == '__main__':
    for r in ('hafs', 'warsh'):
        standardize(r)
