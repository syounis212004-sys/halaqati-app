#!/usr/bin/env python3
"""Build SQL reference data directly from the pinned Android QCF4 asset (no network)."""
import hashlib, json, sys
from pathlib import Path
root = Path(__file__).resolve().parents[1]
asset = root / "app/src/main/assets/quran/qcf4-layout-v2.bin"
data = asset.read_bytes()
manifest = json.loads(asset.with_name("qcf4-layout-source.json").read_text())
assert len(data) == 6236 * 3 and hashlib.sha256(data).hexdigest() == manifest["asset_sha256"]
counts = [
    7,286,200,176,120,165,206,75,129,109,123,111,43,52,99,128,111,110,
    98,135,112,78,118,64,77,227,93,88,69,60,34,30,73,54,45,83,
    182,88,75,85,54,53,89,59,37,35,38,29,18,45,60,49,62,55,
    78,96,29,22,24,13,14,11,11,18,12,12,30,52,52,44,28,28,
    20,56,40,31,50,40,46,42,29,19,36,25,22,17,19,26,30,20,
    15,21,11,8,8,19,5,8,8,11,11,8,3,9,5,4,7,3,6,3,5,4,5,6,
]
assert len(counts)==114 and sum(counts)==6236
rows=[]
i=0
for surah,n in enumerate(counts,1):
    for ayah in range(1,n+1):
        page=int.from_bytes(data[i:i+2],"big")
        first,last=data[i+2]>>4,data[i+2]&15
        assert 1<=page<=604 and 1<=first<=last<=15
        rows.append(f"({surah},{ayah},{page},{first},{last})")
        i+=3
sql="""begin;
create table halaqati_awards_private.qcf_ayah_layout(
 surah integer not null, ayah integer not null, page integer not null,
 first_line integer not null,last_line integer not null,primary key(surah,ayah));
alter table halaqati_awards_private.qcf_ayah_layout enable row level security;
revoke all on table halaqati_awards_private.qcf_ayah_layout from public,anon,authenticated;
insert into halaqati_awards_private.qcf_ayah_layout values
"""+",\n".join(rows)+";\ncommit;\n"
Path(sys.argv[1]).write_text(sql)
