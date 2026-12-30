#!/usr/bin/env python3
"""Generate a deterministic v4 linked inspection using independent canonical JSON."""
import runpy
import zipfile
from pathlib import Path
api = runpy.run_path(str(Path(__file__).with_name("test-interop.py")))
fixtures = api["FIXTURES"]
encode, parse, digest = api["encode"], api["parse"], api["digest"]
with zipfile.ZipFile(fixtures/"v3-lease-signed.rentpdf") as z:
    pm, pd, parties = (parse(z.read(n+".json")) for n in ("manifest","document","participants"))
with zipfile.ZipFile(fixtures/"v3-tenant-invitation.rentpdf") as z:
    m, d = (parse(z.read(n+".json")) for n in ("manifest","document"))
    files = {n:z.read(n) for n in z.namelist() if n not in api["ROOTS"] and not n.startswith(("signatures/","reports/"))}
i = d["inspection"]
for k in ("propertyId","propertyName","address","owner","tenant"):
    i[k] = pd["inspection"][k]
i["kind"] = "MOVE_IN"
assert d["baseline"] is None
d["leaseReference"] = dict(agreementId=pm["documentId"],agreementRevision=pm["revision"],
                           agreementSha256=pm["contentSha256"],kind="MOVE_IN")
m.update(formatVersion=4,documentId="00000000-0000-0000-0000-000000000404",revision=1,title=i["propertyName"],
         documentType="LEASE_APPENDIX",ready=True,sent=False,lifecycle="ACTIVE")
m.pop("recipientId",None)
payload = encode(dict(documentId=m["documentId"],revision=m["revision"],document=d,participants=parties))
m["contentSha256"] = digest(payload)
files.update({n+".json":encode(v) for n,v in (("manifest",m),("document",d),("participants",parties),("signatures",{"decisions":[]}))})
files["checksums.json"] = encode(dict(files={n:digest(v) for n,v in files.items()}))
with zipfile.ZipFile(fixtures/"v4-linked-handover.rentpdf","w") as z:
    for n,v in sorted(files.items()):
        z.writestr(zipfile.ZipInfo(n,date_time=(2026,1,1,0,0,0)),v)
(fixtures/"v4-canonical-payload.json").write_bytes(payload)
(fixtures/"v4-canonical-payload.sha256").write_text(digest(payload)+"\n",encoding="ascii")
