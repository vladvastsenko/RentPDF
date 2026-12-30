#!/usr/bin/env python3
"""Check the real Android-generated, fictional signed comparison artifact."""
import subprocess
import sys
from pathlib import Path

pdf = Path(sys.argv[1])
text = subprocess.check_output(["pdftotext", "-layout", str(pdf), "-"], text=True)
# These are unique, synthetic labels and observations, not user data.
for token in (
    "OLDROOMALPHA", "NEWROOMOMEGA", "OLDITEMALPHA", "NEWITEMOMEGA",
    "OLDCOMMENTALPHA", "NEWCOMMENTOMEGA", "OLDKEYALPHA", "NEWKEYOMEGA",
    "OLDKEYNOTE", "NEWKEYNOTE", "OLDEMPTYROOM", "NEWEMPTYROOM",
    "ATTACHMENTALPHA.txt", "Original", "Annotated photo", ".rentpdf",
    "Ada Example", "Bo Example",
):
    if token not in text:
        raise SystemExit(f"Signed PDF is missing material presentation content: {token}")
# The final signed PDF must not mark the frozen snapshots as unsigned drafts.
if "Draft" in text:
    raise SystemExit("Signed comparison incorrectly describes a snapshot as a draft")
print("Signed PDF text includes original snapshot labels, evidence sections, attachments and parties.")
