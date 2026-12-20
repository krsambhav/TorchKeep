"""
Builds app/src/main/assets/bins_in.txt: Indian credit card BINs -> bank (and tier), for the
offline bank auto-fill on the Add card screen.

Source: bin-list-data by Venelin Kochev, CC BY 4.0
https://github.com/venelinkochev/bin-list-data (bin-list-data.csv)

Usage: python tools/make_bins.py path/to/bin-list-data.csv
Output lines: BIN|bank|tier   (tier may be empty). Bank names match CardCatalog where it has the bank.
"""
import csv, re, sys
from pathlib import Path

# Dataset issuer (upper case, regex) -> bank name as the app writes it. First match wins.
BANKS = [
    (r"^(DC )?HDFC BANK", "HDFC Bank"),
    (r"^ICICI BANK", "ICICI Bank"),
    (r"^SBI CARDS|^STATE BANK OF INDIA", "SBI Card"),
    (r"^AXIS BANK|^CITIBANK", "Axis Bank"),  # Citi India's cards moved to Axis in 2023
    (r"^KOTAK MAHINDRA", "Kotak Mahindra Bank"),
    (r"^INDUSIND", "IndusInd Bank"),
    (r"^YES BANK", "YES Bank"),
    (r"^IDFC FIRST", "IDFC FIRST Bank"),
    (r"^RBL BANK", "RBL Bank"),
    (r"^STANDARD CHARTERED", "Standard Chartered"),
    (r"HONG ?KONG AND SHANGHAI|^HSBC", "HSBC"),
    (r"^AEBC INDIA|^AMERICAN EXPRESS", "American Express"),
    (r"^AU SMALL FINANCE", "AU Small Finance Bank"),
    (r"^BANK OF BARODA|^BOB FINANCIAL|^BOBCARD", "Bank of Baroda (BOBCARD)"),
    (r"^(THE )?FEDERAL BANK", "Federal Bank"),
    (r"^CSB BANK|^CATHOLIC SYRIAN", "CSB Bank"),
    (r"^SBM BANK", "SBM Bank"),
    (r"^EQUITAS", "Equitas Small Finance Bank"),
    (r"^PUNJAB NATIONAL|^UNITED BANK OF INDIA", "Punjab National Bank"),
    (r"^CANARA", "Canara Bank"),
    (r"^UNION BANK OF INDIA|^ANDHRA BANK", "Union Bank of India"),
    (r"^BANK OF INDIA", "Bank of India"),
    (r"^INDIAN BANK", "Indian Bank"),
    (r"^IDBI", "IDBI Bank"),
    (r"^INDIAN OVERSEAS", "Indian Overseas Bank"),
    (r"^CENTRAL BANK OF INDIA", "Central Bank of India"),
    (r"^BANK OF MAHARASHTRA", "Bank of Maharashtra"),
    (r"^(THE )?SOUTH INDIAN BANK", "South Indian Bank"),
    (r"^CITY UNION", "City Union Bank"),
    (r"^BANDHAN", "Bandhan Bank"),
    (r"^DBS BANK", "DBS Bank"),
    (r"^UTKARSH", "Utkarsh Small Finance Bank"),
    (r"^KARNATAKA BANK", "Karnataka Bank"),
    (r"^(THE )?KARUR VYSYA", "Karur Vysya Bank"),
    (r"^JAMMU (&|AND) KASHMIR", "J&K Bank"),
    (r"^DHANA?LA[KX]SHMI", "Dhanlaxmi Bank"),
    (r"^DCB BANK|^DEVELOPMENT CREDIT BANK", "DCB Bank"),
    (r"^TAMILNAD MERCANTILE", "Tamilnad Mercantile Bank"),
    (r"^SARASWAT", "Saraswat Bank"),
]

TIERS = {
    "PLATINUM": "Platinum", "SIGNATURE": "Signature", "INFINITE": "Infinite", "WORLD": "World",
    "WORLD ELITE": "World Elite", "RUPAY SELECT": "Select", "GOLD": "Gold", "TITANIUM": "Titanium",
    "REWARDS": "Rewards", "CLASSIC": "Classic", "BUSINESS": "Business", "SIGNATURE BUSINESS": "Signature Business",
    "BUSINESS SIGNATURE": "Signature Business", "WORLD BUSINESS": "World Business", "BUSINESS ENHANCED": "Business",
    "CORPORATE": "Corporate", "CORPORATE T&E": "Corporate", "CORPORATE WORLD": "Corporate", "CORPORATE EXECUTIVE": "Corporate",
    "PLATINUM REWARDS": "Platinum",
}
NETWORKS = {"VISA": "Visa", "MASTERCARD": "Mastercard", "RUPAY": "RuPay", "JCB/RUPAY": "RuPay", "DINERS CLUB INTERNATIONAL": "Diners Club",
            "AMERICAN EXPRESS": "Amex"}

def main(src):
    out, seen, skipped = [], set(), 0
    for r in csv.DictReader(open(src, encoding="utf-8", errors="replace")):
        if r["isoCode2"] != "IN" or r["Type"].upper() != "CREDIT":
            continue
        issuer = r["Issuer"].strip().upper()
        bank = next((b for p, b in BANKS if re.search(p, issuer)), None)
        bin6 = r["BIN"].strip()
        if not bank or not re.fullmatch(r"\d{6}", bin6) or bin6 in seen:
            skipped += 1
            continue
        seen.add(bin6)
        tier = TIERS.get(r["Category"].strip().upper(), "")
        net = NETWORKS.get(r["Brand"].strip().upper(), "")
        hint = f"{net} {tier}".strip() if tier and net not in ("Amex", "Diners Club") else ""
        out.append(f"{bin6}|{bank}|{hint}")
    out.sort()
    dst = Path(__file__).resolve().parent.parent / "app/src/main/assets/bins_in.txt"
    header = "# Indian credit card BINs. Source: bin-list-data by Venelin Kochev (CC BY 4.0), github.com/venelinkochev/bin-list-data. Built by tools/make_bins.py\n"
    dst.write_text(header + "\n".join(out) + "\n", encoding="utf-8", newline="\n")
    print(len(out), "BINs written,", skipped, "skipped ->", dst)

if __name__ == "__main__":
    main(sys.argv[1])
