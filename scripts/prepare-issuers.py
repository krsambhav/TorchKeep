"""Build offline bank suggestions for Indian-issued cards. Input is a JSON array on stdin with bin, issuer and issuer_country."""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "app/src/main"
CATALOG = (ROOT / "java/com/captaintorch/vault/data/CardCatalog.kt").read_text(encoding="utf-8")
NAMES = {name.upper(): name for name in re.findall(r'Issuer\(\s*"([^"]+)"', CATALOG)}
NAMES.update({
    "DC HDFC BANK": "HDFC Bank",
    "SBI CARDS AND PAYMENT SERVICES": "SBI Card",
    "STATE BANK OF INDIA": "SBI Card",
    "BANK OF BARODA": "Bank of Baroda (BOBCARD)",
    "BOBCARD": "Bank of Baroda (BOBCARD)",
    "IDBI": "IDBI Bank",
    "STANDARD CHARTERED BANK": "Standard Chartered",
    "HONGKONG AND SHANGHAI BANKING CORPORATION": "HSBC",
    "DBS BANK INDIA": "DBS Bank",
    "SBM BANK (INDIA)": "SBM Bank",
})


def issuer(row):
    if row.get("issuer_country") != "IN":
        return None
    name = " ".join((row.get("issuer") or "").split())
    if not name or "TEST" in name or name in {
        "NPCI", "1", "UNKNOWN", "N/A", "ASIA-PACIFIC REGION", "ATLANTA", "DEBIT ISIS",
        "INTL HDQTRS-CENTER OWNED", "MILWAUKEE (IN)", "SKYWALKER",
    }:
        return None
    if name.startswith("AEBC INDIA"):
        return "American Express"
    key = re.sub(r",? (?:LTD\.?|LIMITED)$", "", name.removesuffix(", THE").removeprefix("THE "))
    return NAMES.get(key, name)


def main():
    banks = {}
    for row in json.load(sys.stdin):
        name = issuer(row)
        if not name:
            continue
        prefix = row["bin"]
        if not re.fullmatch("[0-9]{6}", prefix):
            raise ValueError("Expected a six-digit prefix")
        if prefix in banks and banks[prefix] != name:
            raise ValueError("Conflicting issuers for a single prefix")
        banks[prefix] = name

    if not banks:
        raise ValueError("No Indian issuers found")
    out = ROOT / "assets/issuers"
    out.mkdir(parents=True, exist_ok=True)
    # Sparse, sorted prefixes allow binary search without allocating a million slots.
    names = sorted(set(banks.values()))
    ids = {name: i for i, name in enumerate(names)}
    prefixes = sorted(banks)
    data = {"names": names, "prefixes": [int(p) for p in prefixes], "index": [ids[banks[p]] for p in prefixes]}
    (out / "in.json").write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
