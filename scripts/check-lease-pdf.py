#!/usr/bin/env python3
"""Check all fictional lease clauses and party/financial fields in the rendered PDF."""
import subprocess
import sys
from pathlib import Path

text = subprocess.check_output(["pdftotext", "-layout", str(Path(sys.argv[1])), "-"], text=True)
tokens = [
    "LEASEADDRESSALPHA", "LANDLORDALPHA", "TENANTOMEGA",
    "APARTMENTALPHA", "OWNERCONTACTALPHA", "TENANTCONTACTOMEGA",
    "875.50", "1200.00", "EUR", "PAYMENTALPHA", "UTILITYOMEGA",
    "TERMINATIONALPHA", "LEASEATTACHMENT.txt",
]
tokens.extend(f"CLAUSE{i:03d}MARK" for i in range(1, 121))
for token in tokens:
    if token not in text:
        raise SystemExit(f"Signed lease PDF missing: {token}")
if "Draft" in text:
    raise SystemExit("Signed lease PDF contains a draft status")
print("Signed lease PDF includes all 120 synthetic clauses, parties, amounts and attachment reference.")
