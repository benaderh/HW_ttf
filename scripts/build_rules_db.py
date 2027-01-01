"""Create app/src/main/assets/mushaf_rules.sqlite — the master SQLite database
for data-driven Mushaf glyph metrics, spacing rules, word exceptions, review flags,
and future Tafsir/Search/UserState features.

Usage:
    python scripts/build_rules_db.py
"""
import os
import sqlite3

OUT_PATH = os.path.join('app', 'src', 'main', 'assets', 'mushaf_rules.sqlite')


def build_db(path=OUT_PATH):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    if os.path.exists(path):
        os.remove(path)

    con = sqlite3.connect(path)
    cur = con.cursor()

    cur.executescript('''
    PRAGMA journal_mode = DELETE;

    -- Metadata / schema version
    CREATE TABLE meta (
        key   TEXT PRIMARY KEY,
        value TEXT NOT NULL
    );

    -- Global shape-based rules: apply dx/dy/scale/color to EVERY matching
    -- (riwaya, base_gid, mark_gid, flags).
    -- flags bitmask:
    --   0 = plain mark on this base glyph shape
    --   1 = base also carries a shadda (287/288)
    --   2 = base also carries a sukun (251)
    --   4 = base is followed by trailing alif (ا)
    CREATE TABLE glyph_rules (
        riwaya     TEXT NOT NULL,
        base_gid   INTEGER NOT NULL,
        mark_gid   INTEGER NOT NULL,
        flags      INTEGER NOT NULL DEFAULT 0,
        dx         INTEGER NOT NULL DEFAULT 0,
        dy         INTEGER NOT NULL DEFAULT 0,
        scale      REAL    NOT NULL DEFAULT 1.0,
        color_code TEXT    NOT NULL DEFAULT '',
        note       TEXT    NOT NULL DEFAULT '',
        PRIMARY KEY (riwaya, base_gid, mark_gid, flags)
    );

    -- Inter-letter spacing / dagger-alif gap rules
    CREATE TABLE pair_gaps (
        riwaya     TEXT NOT NULL,
        right_gid  INTEGER NOT NULL,
        left_gid   INTEGER NOT NULL,
        mark_gid   INTEGER NOT NULL DEFAULT 138,
        extra_gap  INTEGER NOT NULL DEFAULT 0,
        ratio      REAL    NOT NULL DEFAULT 0.45,
        PRIMARY KEY (riwaya, right_gid, left_gid, mark_gid)
    );

    -- Single-word exception overrides
    CREATE TABLE word_overrides (
        riwaya     TEXT NOT NULL,
        page       INTEGER NOT NULL,
        line_idx   INTEGER NOT NULL,
        word_idx   INTEGER NOT NULL,
        char_idx   INTEGER NOT NULL,
        dx         INTEGER NOT NULL DEFAULT 0,
        dy         INTEGER NOT NULL DEFAULT 0,
        color_code TEXT    NOT NULL DEFAULT '',
        PRIMARY KEY (riwaya, page, line_idx, word_idx, char_idx)
    );

    -- Quick review flags
    CREATE TABLE review_flags (
        id         INTEGER PRIMARY KEY AUTOINCREMENT,
        riwaya     TEXT NOT NULL,
        page       INTEGER NOT NULL,
        line_num   INTEGER NOT NULL,
        word_idx   INTEGER NOT NULL,
        word       TEXT NOT NULL,
        note       TEXT NOT NULL
    );

    -- Persistent user state (last page, bookmarks, reading mode, etc.)
    CREATE TABLE user_state (
        key   TEXT PRIMARY KEY,
        value TEXT NOT NULL
    );

    -- Placeholder table for future Tafsir integration
    CREATE TABLE tafsir (
        sura   INTEGER NOT NULL,
        ayah   INTEGER NOT NULL,
        source TEXT NOT NULL,
        text   TEXT NOT NULL,
        PRIMARY KEY (sura, ayah, source)
    );
    ''')

    cur.execute("INSERT INTO meta (key, value) VALUES ('schema_version', '1')")
    cur.execute("INSERT INTO meta (key, value) VALUES ('description', 'Master Mushaf glyph rules & future Tafsir/Search DB')")

    # Seed verified global pair-gap defaults (matching standardize_shaped_bins.py)
    cur.execute(
        "INSERT INTO pair_gaps (riwaya, right_gid, left_gid, mark_gid, extra_gap, ratio) "
        "VALUES ('hafs', -1, -1, 138, 282, 0.45)"
    )
    cur.execute(
        "INSERT INTO pair_gaps (riwaya, right_gid, left_gid, mark_gid, extra_gap, ratio) "
        "VALUES ('warsh', -1, -1, 138, 282, 0.45)"
    )

    con.commit()
    con.close()
    print(f'Built {path} ({os.path.getsize(path)} bytes)')


if __name__ == '__main__':
    build_db()
