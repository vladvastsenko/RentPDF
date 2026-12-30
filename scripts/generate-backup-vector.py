#!/usr/bin/env python3
"""Create a synthetic independent RENTBACK1 v4 fixture, never reuse its nonce/salt."""
import base64
import hashlib
import io
import json
from pathlib import Path
import struct
import zipfile
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

OUT = Path(__file__).resolve().parents[1] / "docs" / "fixtures" / "rentback-v4-vector.json"
PASSWORD = "Vector-ÄΩ-12345"
ID = "00000000-0000-0000-0000-000000000701"
TEMPLATE = "00000000-0000-0000-0000-000000000702"


def make():
    tables = {name: [] for name in ("properties", "rooms", "inspections", "inspection_rooms", "items", "photos",
              "handover", "record_photos", "signatures", "calendar_events", "imported_documents", "inspection_templates")}
    tables["properties"] = [dict(id=ID, name="Synthetic apartment – ÄΩ", address="Example 1", type="", area="",
                                 owner="", tenant="", contact="", leaseStart="", leaseEnd="", deposit="", currency="EUR")]
    layout = [dict(id="00000000-0000-0000-0000-000000000703", kind="ENTRY", name="",
                   elements=[dict(id="00000000-0000-0000-0000-000000000704", kind="FLOOR", name="")])]
    tables["inspection_templates"] = [dict(id=TEMPLATE, name="Synthetic entry", layout=json.dumps(layout, separators=(",", ":")))]
    data = json.dumps(dict(version=4, tables=tables), ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    manifest = json.dumps(dict(version=4, dataSha256=hashlib.sha256(data).hexdigest(), dataSize=len(data), files=[]),
                          separators=(",", ":")).encode("utf-8")
    output = io.BytesIO()
    with zipfile.ZipFile(output, "w", zipfile.ZIP_STORED) as archive:
        for name, value in [("data.json", data), ("manifest.json", manifest)]:
            info=zipfile.ZipInfo(name, (2026, 1, 2, 3, 4, 4))
            info.create_system=0
            archive.writestr(info, value)
    plain = output.getvalue()
    salt, nonce = bytes(range(16)), bytes(range(16, 24))
    header = b"RENTBACK1" + salt + nonce
    key = hashlib.pbkdf2_hmac("sha256", PASSWORD.encode("utf-8"), salt, 600000, 32)
    aes = AESGCM(key)
    encrypted = bytearray(header)
    # Use multiple authenticated frames, including a mandatory empty final frame.
    for index, chunk in enumerate([plain[:128], plain[128:], b""]):
        size = struct.pack(">I", len(chunk))
        seq = struct.pack(">I", index)
        encrypted += size + aes.encrypt(nonce + seq, chunk, header + seq + size)
    return dict(password=PASSWORD, plainSha256=hashlib.sha256(plain).hexdigest(),
                propertyId=ID, templateId=TEMPLATE,
                encryptedBase64=base64.b64encode(encrypted).decode("ascii"))


if __name__ == "__main__":
    OUT.write_text(json.dumps(make(), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(OUT)
