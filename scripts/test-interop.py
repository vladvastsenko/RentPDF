#!/usr/bin/env python3
"""Independent byte-level checks for RENTPDF exchange. No Android dependency.

This is a conformance/test tool, not a production importer or identity verifier.
It checks transport, canonical bytes, content hashes, references and decision
unions; it does not render photos, validate full inspection semantics or sign.
"""
import base64
import hashlib
import io
import json
import re
import struct
import unittest
import uuid
import zipfile
from pathlib import Path

from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

FIXTURES = Path(__file__).resolve().parents[1] / "docs" / "fixtures"
ROOTS = {"manifest.json", "document.json", "participants.json", "signatures.json", "checksums.json"}
SHA = re.compile(r"[0-9a-f]{64}")
PATH = re.compile(r"(photos|annotations)/[0-9a-f]{64}\.img|attachments/[0-9a-f]{64}\.bin|reports/[0-9a-f]{64}\.pdf|signatures/[0-9a-f-]{36}\.png")
MAX_JSON, MAX_ASSET, MAX_TOTAL = 16 << 20, 100 << 20, 512 << 20


def require(condition, message):
    if not condition:
        raise ValueError(message)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def canonical(value, depth=0):
    def quoted(s):
        return '"' + ''.join('\\' + c if c in '"\\' else '\\u%04x' % ord(c)
                            if ord(c) < 32 else c for c in s) + '"'
    if value is None:
        return "null"
    if type(value) is bool:
        return "true" if value else "false"
    if type(value) is int:
        require(-(2**63) <= value < 2**63, "integer range")
        return str(value)
    if type(value) is str:
        return quoted(value)
    require(depth < 64, "nesting limit")
    if type(value) is list:
        return "[" + ",".join(canonical(v, depth+1) for v in value) + "]"
    require(type(value) is dict, "unsupported JSON value")
    require(all(re.fullmatch(r"[A-Za-z0-9_./-]+", k) for k in value), "invalid key")
    return "{" + ",".join(quoted(k)+":"+canonical(value[k], depth+1) for k in sorted(value)) + "}"


def encode(value):
    return canonical(value).encode("utf-8", errors="strict")


def parse(raw):
    require(2 <= len(raw) <= MAX_JSON, "JSON size limit")
    # The byte scan prevents excessively deep JSON reaching the parser.
    depth = 0
    quoted = escaped = False
    for b in raw:
        if quoted:
            if escaped:
                escaped = False
            elif b == 92:
                escaped = True
            elif b == 34:
                quoted = False
        elif b == 34:
            quoted = True
        elif b in (91, 123):
            depth += 1
            require(depth <= 64, "nesting limit")
        elif b in (93, 125):
            depth -= 1
            require(depth >= 0, "invalid JSON")
    require(depth == 0 and not quoted, "invalid JSON")
    value = json.loads(raw.decode("utf-8", errors="strict"))
    require(type(value) is dict and encode(value) == raw, "noncanonical JSON")
    return value


def canonical_uuid(value):
    require(str(uuid.UUID(value)) == value, "invalid UUID")
    return value


def decrypt_envelope(raw, password):
    require(raw.startswith(b"RENTPDFE1") and 53 <= len(raw) <= 37 + (64 << 20) + 16,
            "encrypted envelope size or magic")
    header, ciphertext = raw[:37], raw[37:]
    key = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), header[9:25], 600000, 32)
    return AESGCM(key).decrypt(header[25:37], ciphertext, header)


# Closed v3 shape. Keep independent of Kotlin to detect accidental drift.
def shape(value, required, optional=None):
    optional = optional or {}
    require(type(value) is dict and required.keys() <= value.keys()
            and value.keys() <= (required | optional).keys(), "missing or unsupported v3 field")
    for key, expected in (required | optional).items():
        if key in value:
            permitted = expected if type(expected) is tuple else (expected,)
            require(type(value[key]) in permitted, "invalid field type: " + key)


def strings(names):
    return dict.fromkeys(names.split(), str)


def v3_shape(manifest, document, parties, signatures):
    def photos(values):
        for photo in values:
            shape(photo, strings("id path sha256 addedAt"), {"captureMetadata": (str, type(None))})

    def inspection(i):
        shape(i, strings("id propertyId kind propertyName address owner tenant createdAt")
              | {"rooms": list, "records": list}, strings("observedDate"))
        for r in i["rooms"]:
            shape(r, strings("id sourceId kind name") | {"items": list})
            for t in r["items"]:
                shape(t, strings("id logicalId kind name condition comment damageSize repairCost repairDue repairStatus")
                      | {"needsRepair": bool, "photos": list})
                photos(t["photos"])
        for r in i["records"]:
            shape(r, strings("id logicalId category label identifier issued returned reading unit quantity condition note"),
                  strings("recordDate") | {"inventory": dict, "photos": list})
            if "photos" in r:
                photos(r["photos"])
            if "inventory" in r:
                shape(r["inventory"], strings("inventoryKind manufacturer model serialNumber barcode estimatedValue valueCurrency"))

    shape(manifest, strings("documentId contentSha256 createdAt title lifecycle documentType") |
          {"formatVersion": int, "revision": int, "ready": bool, "sent": bool}, strings("recipientId"))
    shape(document, {"signingPolicy": str, "inspection": dict, "baseline": (dict, type(None)),
                     "attachments": list, "annotations": list, "history": list}, {"leaseReference": dict} if manifest["formatVersion"] == 4 else {"leaseAgreement": dict})
    if manifest["formatVersion"] == 4:
        require("leaseReference" in document, "missing reference")
        ref = document["leaseReference"]
        shape(ref, strings("agreementId agreementSha256 kind") | {"agreementRevision": int})
        require(canonical_uuid(ref["agreementId"]) != manifest["documentId"]
                and 1 <= ref["agreementRevision"] < 1000000
                and SHA.fullmatch(ref["agreementSha256"]), "invalid lease reference")
        require(ref["kind"] in ("MOVE_IN", "MOVE_OUT") and document["inspection"]["kind"] == ref["kind"]
                and document["baseline"] is None and bool(document["inspection"]["address"].strip()), "invalid appendix")
        require({"OWNER", "TENANT"} <= {p["role"] for p in parties["participants"]}, "missing lease roles")
    inspection(document["inspection"])
    if document["baseline"] is not None:
        inspection(document["baseline"])
    for a in document["attachments"]:
        shape(a, strings("path sha256"), strings("id name mimeType"))
    for a in document["annotations"]:
        if "photoId" in a:
            shape(a, strings("path sha256 photoId sourceSha256") | {"marks": list})
            for m in a["marks"]:
                shape(m, strings("kind color text") | {"points": list})
        else:
            shape(a, strings("path sha256"))
    for event in document["history"]:
        shape(event, strings("id at action") | {"parentSha256": (str, type(None))}, {"targetId": (str, type(None))})
    if "leaseAgreement" in document:
        shape(document["leaseAgreement"], strings("propertyType area ownerContact tenantContact start end rent currency deposit payment utilities termination terms"))
    shape(parties, {"participants": list})
    for p in parties["participants"]:
        shape(p, strings("id name role customRole"))
    shape(signatures, {"decisions": list})
    for d in signatures["decisions"]:
        shape(d, strings("id participantId documentId contentSha256 decision at reason deviceTag") |
              {"revision": int, "acknowledged": bool, "path": (str, type(None)), "sha256": (str, type(None))})


def read_package(source):
    """Read plain ZIP fixtures with bounds and CRC checks, never extract to disk."""
    with zipfile.ZipFile(source) as archive:
        infos = archive.infolist()
        names = {i.filename for i in infos}
        require(len(infos) == len(names) <= 3000 and ROOTS <= names, "ZIP entries")
        require(sum(i.file_size for i in infos) <= MAX_TOTAL, "expanded size")
        hashes, json_bytes = {}, {}
        for i in infos:
            name = i.filename
            require(not i.is_dir() and (name in ROOTS or PATH.fullmatch(name)), "invalid path")
            require(0 <= i.file_size <= (MAX_JSON if name in ROOTS else MAX_ASSET), "entry size")
            # zipfile verifies the CRC at EOF. Assets are streamed instead of retained in memory.
            h = hashlib.sha256()
            total, chunks = 0, []
            with archive.open(i) as stream:
                while chunk := stream.read(65536):
                    total += len(chunk)
                    require(total <= i.file_size, "entry size mismatch")
                    h.update(chunk)
                    if name in ROOTS:
                        chunks.append(chunk)
            require(total == i.file_size, "entry size mismatch")
            hashes[name] = h.hexdigest()
            if name in ROOTS:
                json_bytes[name] = b"".join(chunks)
        values = {name: parse(raw) for name, raw in json_bytes.items()}
    manifest, document, parties, signatures, checksums = (values[name + ".json"] for name in
        ("manifest", "document", "participants", "signatures", "checksums"))
    require(checksums["files"] == {p: h for p, h in hashes.items() if p != "checksums.json"}, "checksum mismatch")
    version, revision = manifest["formatVersion"], manifest["revision"]
    require(type(version) is int and version in (1, 2, 3, 4), "unsupported version")
    require(type(revision) is int and 1 <= revision < 1000000, "invalid revision")
    doc_id = canonical_uuid(manifest["documentId"])
    payload = dict(documentId=doc_id, revision=revision, document=document, participants=parties)
    content = digest(encode(payload))
    require(manifest["contentSha256"] == content, "content hash mismatch")
    people = [canonical_uuid(p["id"]) for p in parties["participants"]]
    require(len(people) == len(set(people)) <= 500, "duplicate participant")
    decisions = signatures["decisions"]
    require(type(manifest["ready"]) is bool and type(manifest["sent"]) is bool, "flags")
    require(not manifest["sent"] or manifest["ready"], "sent draft")
    require(not manifest["ready"] or people, "ready without participants")
    require(not decisions or manifest["ready"], "decisions on draft")
    require(manifest["lifecycle"] in ("ACTIVE", "ANNULLED", "ARCHIVED"), "lifecycle")
    require(manifest["title"] == document["inspection"]["propertyName"], "title mismatch")
    if version >= 3:
        v3_shape(manifest, document, parties, signatures)
        require(document.get("signingPolicy") == "ONE_DEVICE_PER_PARTICIPANT", "signing policy")
        require(manifest["documentType"] == ("LEASE_APPENDIX" if version == 4 else "LEASE" if "leaseAgreement" in document else "INSPECTION"), "document type")
        if "recipientId" in manifest:
            require(manifest["ready"] and manifest["recipientId"] in people, "recipient")
    else:
        require(not {"leaseAgreement", "leaseReference", "signingPolicy"} & document.keys() and "recipientId" not in manifest, "version extension")
    refs = set()

    def asset(ref, folder, ext):
        h = ref["sha256"]
        require(SHA.fullmatch(h) and ref["path"] == f"{folder}/{h}.{ext}", "invalid asset reference")
        require(hashes.get(ref["path"]) == h, "missing or altered asset")
        refs.add(ref["path"])

    for inspection in [document["inspection"], document["baseline"]]:
        if inspection is None:
            continue
        for room in inspection["rooms"]:
            for item in room["items"]:
                for photo in item["photos"]:
                    asset(photo, "photos", "img")
        for record in inspection["records"]:
            require(version >= 2 or not ({"photos", "inventory"} & record.keys()), "unsupported inventory")
            for photo in record.get("photos", []):
                asset(photo, "photos", "img")
    for annotation in document["annotations"]:
        asset(annotation, "annotations", "img")
    for attachment in document["attachments"]:
        asset(attachment, "attachments", "bin")
    for d in decisions:
        canonical_uuid(d["id"])
        require(d["participantId"] in people and d["documentId"] == doc_id
                and type(d["revision"]) is int and d["revision"] == revision and d["contentSha256"] == content, "decision linkage")
        if d["decision"] == "SIGN":
            path = "signatures/" + d["id"] + ".png"
            require(d["acknowledged"] is True and d["reason"] == "" and d["path"] == path
                    and path in hashes and hashes[path] == d["sha256"], "signature asset")
            refs.add(path)
        else:
            require(d["decision"] == "REJECT" and d["acknowledged"] is False
                    and bool(d["reason"].strip()) and d["path"] is None and d["sha256"] is None, "invalid rejection")
    validate_union(decisions, version)
    for path in names - ROOTS:
        if path.startswith("reports/"):
            require(path == "reports/" + hashes[path] + ".pdf", "report hash")
        else:
            require(path in refs, "unreferenced asset")
    return manifest, decisions


def verify_lease_parent(appendix, agreement):
    """Check exact parent reference, signed participants and property identity.
    Both paths or seekable streams must first pass independent archive validation.
    Local-only policy: absence or mismatch cannot authorize a signature.
    """
    cm, _ = read_package(appendix)
    pm, decisions = read_package(agreement)
    with zipfile.ZipFile(appendix) as z:
        child = parse(z.read("document.json"))
        parties = parse(z.read("participants.json"))
    with zipfile.ZipFile(agreement) as z:
        parent = parse(z.read("document.json"))
        parent_parties = parse(z.read("participants.json"))
    ref = child["leaseReference"]
    require(cm["formatVersion"] == 4 and pm["documentType"] == "LEASE"
            and pm["lifecycle"] != "ANNULLED"
            and (ref["agreementId"], ref["agreementRevision"], ref["agreementSha256"])
            == (pm["documentId"], pm["revision"], pm["contentSha256"]), "different agreement")
    require(parties == parent_parties and bool(decisions)
            and len(decisions) == len(parent_parties["participants"])
            and all(d["decision"] == "SIGN" for d in decisions), "not fully signed or different participants")
    require(all(child["inspection"][k] == parent["inspection"][k]
                for k in ("propertyId", "propertyName", "address", "owner", "tenant")), "different property or parties")
    return True


def validate_union(decisions, version):
    for key in ("id", "participantId"):
        require(len({d[key] for d in decisions}) == len(decisions), "duplicate " + key)
    if version >= 3:
        tags = [d["deviceTag"] for d in decisions]
        require(all(SHA.fullmatch(tag) for tag in tags) and len(set(tags)) == len(tags), "duplicate or invalid device tag")
    else:
        require(all("deviceTag" not in d for d in decisions), "unsupported device tag")


def union(left, right):
    lm, ld = left
    rm, rd = right
    for key in ("documentId", "revision", "contentSha256", "formatVersion", "lifecycle"):
        require(lm[key] == rm[key], "incompatible copies: " + key)
    merged = {d["participantId"]: d for d in ld}
    for incoming in rd:
        key = incoming["participantId"]
        require(key not in merged or encode(merged[key]) == encode(incoming), "participant conflict")
        merged[key] = incoming
    result = list(merged.values())
    validate_union(result, lm["formatVersion"])
    return result


def pending_recipient(package):
    manifest, decisions = package
    target = manifest.get("recipientId")
    if (target is not None and manifest["ready"] and manifest["lifecycle"] == "ACTIVE"
            and not any(d["decision"] == "REJECT" or d["participantId"] == target for d in decisions)):
        return target
    return None


def local_route(left, right, bound=None):
    """Client-side delivery policy, separate from the signed decision union."""
    union(left, right)
    local = left[0].get("recipientId")
    incoming = pending_recipient(right)
    if left[0]["formatVersion"] >= 3 and bound is None and incoming is not None:
        require(local is None or local == incoming, "different invitation recipients")
        return incoming
    return local


class InteropTests(unittest.TestCase):
    def fixture(self, name):
        return read_package(FIXTURES / (name + ".rentpdf"))

    def test_hash_vectors(self):
        for path in FIXTURES.glob("*canonical-payload.json"):
            raw = path.read_bytes()
            self.assertEqual(encode(parse(raw)), raw)
            self.assertEqual(digest(raw), path.with_suffix(".sha256").read_text().strip())

    def test_all_plain_archives(self):
        for path in sorted(FIXTURES.glob("*.rentpdf")):
            if path.name != "v1-encrypted.rentpdf":
                with self.subTest(path=path.name):
                    read_package(path)

    def test_parallel_union_and_conflicts(self):
        old_a, old_b = self.fixture("v1-signed-a"), self.fixture("v1-signed-b")
        self.assertEqual(len(union(old_a, old_b)), 3)
        for name in ("v1-signed-conflict", "v1-different-revision"):
            with self.assertRaises(ValueError):
                union(old_a, self.fixture(name))
        a, b = self.fixture("v3-owner-signed"), self.fixture("v3-tenant-signed")
        self.assertEqual(len(union(a, b)), 2)
        self.assertEqual(len(union(a, a)), 1)
        with self.assertRaises(ValueError):
            union(a, self.fixture("v3-same-device-conflict"))
        self.assertEqual(len(a[1]), 1)
        invitation = self.fixture("v3-tenant-invitation")
        self.assertEqual(invitation[0]["recipientId"], b[1][0]["participantId"])
        self.assertEqual(invitation[0]["contentSha256"], a[0]["contentSha256"])
        lease = self.fixture("v3-lease-signed")
        self.assertEqual(lease[0]["documentType"], "LEASE")
        self.assertEqual(len(lease[1]), 2)

    def test_linked_appendix_and_parent(self):
        child = FIXTURES/"v4-linked-handover.rentpdf"
        parent = FIXTURES/"v3-lease-signed.rentpdf"
        self.assertTrue(verify_lease_parent(child, parent))
        with zipfile.ZipFile(child) as z:
            files = {name: z.read(name) for name in z.namelist()}
        m, d, p = [parse(files[name + ".json"]) for name in ("manifest", "document", "participants")]
        for mutation in ("wrong_hash", "wrong_revision", "wrong_address", "wrong_party", "missing_link", "self_link", "wrong_kind", "downgrade"):
            with self.subTest(mutation=mutation):
                import copy
                a,b,c = copy.deepcopy((m,d,p))
                if mutation == "wrong_hash": b["leaseReference"]["agreementSha256"] = "0"*64
                if mutation == "wrong_revision": b["leaseReference"]["agreementRevision"] += 1
                if mutation == "wrong_address": b["inspection"]["address"] = "Different address"
                if mutation == "wrong_party": c["participants"][0]["name"] = "Different name"
                if mutation == "missing_link": del b["leaseReference"]
                if mutation == "self_link": b["leaseReference"]["agreementId"] = a["documentId"]
                if mutation == "wrong_kind": b["leaseReference"]["kind"] = "MOVE_OUT"
                if mutation == "downgrade": a["formatVersion"] = 3
                a["contentSha256"] = digest(encode(dict(documentId=a["documentId"], revision=a["revision"], document=b, participants=c)))
                outfiles = dict(files, **{"manifest.json": encode(a), "document.json": encode(b), "participants.json": encode(c)})
                outfiles["checksums.json"] = encode(dict(files={n:digest(v) for n,v in outfiles.items() if n!="checksums.json"}))
                out = io.BytesIO()
                with zipfile.ZipFile(out, "w") as archive:
                    for n,v in outfiles.items(): archive.writestr(n,v)
                out.seek(0)
                if mutation in ("wrong_hash", "wrong_revision", "wrong_address", "wrong_party"):
                    read_package(out)
                    with self.assertRaises(ValueError): verify_lease_parent(out,parent)
                else:
                    with self.assertRaises(ValueError): read_package(out)

    def test_recipient_routing_and_return(self):
        generic = self.fixture("v3-owner-signed")
        invitation = self.fixture("v3-tenant-invitation")
        tenant = invitation[0]["recipientId"]
        owner = generic[1][0]["participantId"]
        # The target can differ without changing canonical signed contents.
        witness = "00000000-0000-0000-0000-00000000000d"
        other = (dict(invitation[0], recipientId=witness), invitation[1])
        self.assertEqual(pending_recipient(invitation), tenant)
        self.assertEqual(local_route(generic, invitation), tenant)
        self.assertEqual(local_route(invitation, generic), tenant)
        self.assertEqual(local_route(generic, invitation, bound=owner), None)
        with self.assertRaises(ValueError):
            local_route(invitation, other)
        self.assertEqual(local_route(invitation, other, bound=tenant), tenant)
        tenant_return = self.fixture("v3-tenant-signed")
        self.assertIsNone(pending_recipient((dict(tenant_return[0], recipientId=tenant), tenant_return[1])))
        self.assertEqual(len(union(generic, tenant_return)), 2)

    def test_encrypted_envelope(self):
        raw = (FIXTURES / "v1-encrypted.rentpdf").read_bytes()
        password = "Test-ÄΩ-12345"
        self.assertEqual(read_package(io.BytesIO(decrypt_envelope(raw, password))), self.fixture("v1-ready"))
        with self.assertRaises(InvalidTag):
            decrypt_envelope(raw, "wrong-password")
        for index in (10, 26, 40, len(raw)-1):
            changed = bytearray(raw)
            changed[index] ^= 1
            with self.assertRaises(InvalidTag):
                decrypt_envelope(bytes(changed), password)

    def test_rentback_v4_independent_vector(self):
        vector = json.loads((FIXTURES/"rentback-v4-vector.json").read_text(encoding="utf-8"))
        raw = base64.b64decode(vector["encryptedBase64"])
        def decrypt_backup(data, password):
            require(data.startswith(b"RENTBACK1") and len(data) >= 33, "backup header")
            header = data[:33]
            key = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), header[9:25], 600000, 32)
            pos, index = 33, 0
            output = bytearray()
            while True:
                require(pos + 4 <= len(data), "missing final frame")
                size_bytes = data[pos:pos+4]
                size, = struct.unpack(">I", size_bytes)
                require(size <= 1 << 20 and pos+20+size <= len(data), "invalid frame size")
                seq = struct.pack(">I", index)
                clear = AESGCM(key).decrypt(header[25:33]+seq, data[pos+4:pos+20+size], header+seq+size_bytes)
                pos += 20+size
                index += 1
                if size == 0:
                    require(pos == len(data), "trailing bytes")
                    return bytes(output)
                output.extend(clear)
                require(len(output) <= 2 << 30, "backup size limit")

        plain = decrypt_backup(raw, vector["password"])
        self.assertEqual(digest(plain), vector["plainSha256"])
        with zipfile.ZipFile(io.BytesIO(plain)) as archive:
            data = archive.read("data.json")
            manifest = json.loads(archive.read("manifest.json"))
            self.assertEqual(manifest, dict(version=4, dataSha256=digest(data), dataSize=len(data), files=[]))
            tables = json.loads(data)["tables"]
            self.assertEqual(tables["properties"][0]["id"], vector["propertyId"])
            self.assertEqual(tables["inspection_templates"][0]["id"], vector["templateId"])
        with self.assertRaises(ValueError):
            decrypt_backup(raw[:-20], vector["password"])
        with self.assertRaises(ValueError):
            decrypt_backup(raw+b"x", vector["password"])
        with self.assertRaises(InvalidTag):
            decrypt_backup(raw, "incorrect password")
        changed = bytearray(raw)
        changed[40] ^= 1
        with self.assertRaises(InvalidTag):
            decrypt_backup(bytes(changed), vector["password"])

    def test_noncanonical(self):
        for raw in [b'{"a":1,"a":1}', b'{"a":1.0}', b'{"a":-0}', b'{"a": 1}',
                    b'{"a":"\\n"}', b'{"a":"\\ud800"}', b'{"a":"\xff"}',
                    b'{"a":9223372036854775808}', b'{"a":' + b'['*64+b'0'+b']'*64+b'}']:
            with self.subTest(raw=raw):
                with self.assertRaises(ValueError):
                    parse(raw)

    def test_rehashed_unknown_signed_fields(self):
        for kind in ("unknown_document", "unknown_item", "wrong_type", "unknown_participant"):
            with zipfile.ZipFile(FIXTURES/"v3-tenant-invitation.rentpdf") as z:
                files = {name: z.read(name) for name in z.namelist()}
            m, d, p = [parse(files[name + ".json"]) for name in ("manifest", "document", "participants")]
            item = d["inspection"]["rooms"][0]["items"][0]
            if kind == "unknown_document":
                d["newTerms"] = "Unrecognized obligation"
            elif kind == "unknown_item":
                item["futureObligation"] = "Unrecognized obligation"
            elif kind == "wrong_type":
                item["comment"] = 10
            else:
                p["participants"][0]["additionalConsent"] = True
            m["contentSha256"] = digest(encode(dict(documentId=m["documentId"], revision=m["revision"],
                                                      document=d, participants=p)))
            files.update({"manifest.json": encode(m), "document.json": encode(d), "participants.json": encode(p)})
            files["checksums.json"] = encode(dict(files={n: digest(v) for n,v in files.items() if n != "checksums.json"}))
            output = io.BytesIO()
            with zipfile.ZipFile(output, "w") as archive:
                for name, value in files.items():
                    archive.writestr(name, value)
            output.seek(0)
            with self.subTest(kind=kind):
                with self.assertRaises(ValueError):
                    read_package(output)

    def test_corruption_and_path_traversal(self):
        with zipfile.ZipFile(FIXTURES/"v3-tenant-invitation.rentpdf") as z:
            files = {name: z.read(name) for name in z.namelist()}
        for corruption in ("altered", "traversal", "duplicate", "version", "content"):
            modified = files.copy()
            if corruption == "altered":
                modified["document.json"] += b" "
            elif corruption == "traversal":
                modified["../secret"] = b"x"
            elif corruption == "version":
                m = parse(modified["manifest.json"])
                m["formatVersion"] = 5
                modified["manifest.json"] = encode(m)
            elif corruption == "content":
                m = parse(modified["manifest.json"])
                m["contentSha256"] = "0"*64
                modified["manifest.json"] = encode(m)
            if corruption in ("version", "content"):
                modified["checksums.json"] = encode(dict(files={n: digest(v) for n,v in modified.items() if n != "checksums.json"}))
            output = io.BytesIO()
            with zipfile.ZipFile(output, "w") as archive:
                for name, value in modified.items():
                    archive.writestr(name, value)
                if corruption == "duplicate":
                    import warnings
                    with warnings.catch_warnings():
                        warnings.simplefilter("ignore", UserWarning)
                        archive.writestr("manifest.json", modified["manifest.json"])
            output.seek(0)
            with self.subTest(corruption=corruption):
                with self.assertRaises(ValueError):
                    read_package(output)


if __name__ == "__main__":
    unittest.main(verbosity=2)
