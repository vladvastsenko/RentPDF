"""Verify every APK-bundled manual without any network access."""
from pathlib import Path
import json

root = Path(__file__).resolve().parents[1]
languages = "en fi ru et sv nb da it fr es de pl lt lv nl pt cs sk hu ro bg hr sl el uk".split()
manuals = root / "app/src/main/assets/manual"
assert {p.stem for p in manuals.glob("*.json")} == set(languages)
ids = ["usage-disclaimer"] + [f"step-{i}" for i in range(1,11)]
for lang in languages:
    sections = json.loads((manuals / f"{lang}.json").read_text())
    assert [s["id"] for s in sections] == ids, lang
    for s in sections:
        assert set(s) == {"id","title","body"}, (lang,s["id"])
        assert s["title"].strip() and len(s["body"]) > 80, (lang,s["id"])
        assert "0.6.2" not in s["body"] and "<script" not in s["body"] and "https://" not in s["body"], (lang,s["id"])
    if lang == "ru":
        assert "свободная линия, стрелка, круг/овал" in sections[3]["body"]
        assert "На главном экране откройте «Договор аренды»" in sections[-1]["body"]
print(f"{len(languages)} languages × {len(ids)} local manual sections verified")
