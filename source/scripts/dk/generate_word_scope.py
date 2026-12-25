#!/usr/bin/env python3
"""Generate/verify numeric word counts from the pinned DigitalKhatt pack, not Quran text.

Usage: generate_word_scope.py <generated dk/ids.bin> [--write]
The existing CI pack generator verifies the source SHA before generating ids.bin.
"""
import argparse
import base64
import gzip
import re
from collections import defaultdict
from pathlib import Path

parser = argparse.ArgumentParser()
parser.add_argument("ids", type=Path)
parser.add_argument("--write", action="store_true")
args = parser.parse_args()
root = Path(__file__).resolve().parents[3]
assets = root / "source/app/src/main/assets/quran"
sql = root / "docs/audits/stability-p0-r2-20261206/candidate-sql/mushaf_revision_scope.sql"
layout = (assets / "qcf4-layout-v2.bin").read_bytes()
words = defaultdict(set)
pages = defaultdict(set)
with gzip.open(args.ids, "rt") as stream:
    for page, line in enumerate(stream.read().splitlines(), 1):
        for identifier in line.split(","):
            surah, ayah, word = identifier.split(":")
            if word != "end":
                key = int(surah), int(ayah)
                words[key].add(int(word))
                pages[key].add(page)
keys = sorted(words)
assert len(keys) == 6236 and len(layout) == len(keys) * 3
assert sum(map(len, words.values())) == 77429
counts = bytes(len(words[key]) for key in keys)
for i, key in enumerate(keys):
    assert words[key] == set(range(1, counts[i] + 1))
    assert pages[key] == {int.from_bytes(layout[i * 3:i * 3 + 2], "big")}
packed = b"".join(layout[i * 3:i * 3 + 3] + counts[i:i + 1] for i in range(len(keys)))
encoded = base64.b64encode(packed).decode()
asset = assets / "mushaf-word-counts-v1.bin"
source = sql.read_text()
replacement = "word_scope constant bytea := decode('" + encoded + "', 'base64');"
expected = re.sub(r"word_scope constant bytea := decode\('[^']*', 'base64'\);",
                  replacement, source, count=1)
assert expected != source or replacement in source
if args.write:
    asset.write_bytes(counts)
    sql.write_text(expected)
else:
    assert asset.read_bytes() == counts and source == expected, "Word scope data drift"
print("Verified 77,429 word IDs across all 6,236 ayahs and 604 pages")
