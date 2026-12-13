import copy,json,sys
from pathlib import Path
from jsonschema import Draft202012Validator,FormatChecker
root=Path(__file__).resolve().parent
models=json.loads(Path(sys.argv[1]).read_text())
def validator(name):
    s=json.loads((root/name).read_text())
    Draft202012Validator.check_schema(s)
    return Draft202012Validator(s,format_checker=FormatChecker())
v=validator("document-model.schema.json")
p=validator("layout-plan.schema.json")
assert len(models)==19
for name,m in models.items():
    v.validate(m)
    for section in m["sections"]:
        if section["kind"]=="table":
            ids=[c["id"] for c in section["columns"]]
            assert len(ids)==len(set(ids))
            for row in section["rows"]+section.get("summaryRows",[]):
                assert set(row["cells"])==set(ids)
bad=copy.deepcopy(models["guardian"])
bad["sections"][-1]["imageBytes"]="forbidden"
assert not v.is_valid(bad)
bad=copy.deepcopy(models["guardian"])
bad["sections"][-1]["decorativeOnly"]=False
assert not v.is_valid(bad)
bad=copy.deepcopy(models["guardian"])
bad["sections"][1]["fields"][0]["cell"]={"kind":"integer","value":9007199254740992}
assert not v.is_valid(bad)
plan={"version":"0.1","documentModelHash":"0"*64,"paper":"A4","orientation":"portrait","direction":"rtl","widthUm":210000,"heightUm":297000,"margins":{"topUm":10000,"bottomUm":10000,"startUm":10000,"endUm":10000},"pages":[{"pageNumber":1,"pageCount":1,"groupNumber":1,"placements":[{"kind":"fragment","id":"r1","xUm":10000,"yUm":10000,"widthUm":190000,"heightUm":10000}]}]}
p.validate(plan)
plan["pages"][0]["placements"][0]["xUm"]=-1
assert not p.is_valid(plan)
print("PASS Draft 2020-12: 19 models, plan shape and malformed/signature/unsafe-integer rejection")

plans=json.loads(Path("out/layout-models/measured-plans.json").read_text())
for plan in plans:
    p.validate(plan)
    for i,page in enumerate(plan["pages"],1):
        assert page["pageNumber"]==i and page["pageCount"]==len(plan["pages"])
        for box in page["placements"]:
            assert box["xUm"]+box["widthUm"]<=plan["widthUm"]
            assert box["yUm"]+box["heightUm"]<=plan["heightUm"]
print("PASS real measured 2D and combined matrix schema validation")

# Validate explicit, precomputed summary rows without fabricating aggregates from student rows.
summary=copy.deepcopy(models["summary_compact"])
table=next(s for s in summary["sections"] if s["kind"]=="table")
table["summaryRows"]=[{"id":"precomputed-fixture","cells":{c["id"]:{"kind":"missing","reason":"not_applicable"} for c in table["columns"]}}]
v.validate(summary)
for m in models.values():
    for s in m["sections"]:
        if s["kind"]=="chart":
            assert all(len(series["values"])==len(s["categories"]) for series in s["series"])
            for r in s["fallbackTable"]["rows"]:
                assert set(r["cells"])=={c["id"] for c in s["fallbackTable"]["columns"]}
print("PASS typed chart, range/date/datetime, explicit summaryRows schema coverage")
