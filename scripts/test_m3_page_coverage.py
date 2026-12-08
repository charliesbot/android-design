"""Checks that every Material 3 component page in sources/ is covered or deliberately omitted.

Every non-chooser component page in sources/m3.material.io/pages/components/ must either map to real
Material 3 Compose APIs registered in component-catalog.json (verified against
scripts/material3-inventory.txt) or record a deliberate omission under phone.m3Omissions.

Needs no JDK: reads committed sources, scripts/material3-inventory.txt, and component-catalog.json.
Run: python3 -m unittest discover scripts
"""
import json
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
PAGES = ROOT / "sources/m3.material.io/pages/components"
INVENTORY = ROOT / "scripts/material3-inventory.txt"
CATALOG_PATH = ROOT / "app/core/model/src/main/resources/component-catalog.json"

REASONS = {"retired", "no-compose-api"}
VALID_TRAITS = {
    "navigation",
    "navigationItem",
    "action",
    "interactive",
    "label",
    "horizontalScroller",
    "modal",
    "overlay",
    "fab",
    "roundEdge",
    "chrome",
    "containerClip",
    "wearRing",
}


def source_pages():
    return {path.stem for path in PAGES.glob("*.md")}


def load_inventory():
    return {
        line.strip()
        for line in INVENTORY.read_text(encoding="utf-8").splitlines()
        if line.strip() and not line.startswith("#")
    }


def load_catalog():
    return json.loads(CATALOG_PATH.read_text(encoding="utf-8"))


def phone_m3_claims(catalog):
    claims = {}
    for component in catalog["phone"]["components"]:
        for call in component.get("calls", []):
            page = call.get("m3Page")
            if page:
                claims.setdefault(page, []).append(call["name"])
    return claims


def phone_m3_omissions(catalog):
    return catalog["phone"].get("m3Omissions", {})


def phone_m3_choosers(catalog):
    return catalog["phone"].get("m3Choosers", {})


def problems(claims, omissions, pages, choosers=()):
    """Returns what is wrong with page coverage claims and omissions against source [pages]."""
    claimed = set(claims)
    omitted = set(omissions)
    chooser_set = set(choosers)
    found = []
    for page in sorted(pages - chooser_set - claimed - omitted):
        found.append(f"page '{page}' is neither claimed nor omitted in component-catalog.json")
    for page in sorted(claimed - pages):
        found.append(f"catalog claims '{page}', which is not a page in sources/")
    for page in sorted(omitted - pages):
        found.append(f"catalog omits '{page}', which is not a page in sources/")
    for page in sorted(claimed & omitted):
        found.append(f"page '{page}' is both claimed and omitted")
    for page, composables in sorted(claims.items()):
        if not composables:
            found.append(f"claim '{page}' lists no composables")
    for page, item in sorted(omissions.items()):
        if item["reason"] not in REASONS:
            found.append(f"omission '{page}' has reason '{item['reason']}', expected one of {sorted(REASONS)}")
        if not item.get("why", "").strip():
            found.append(f"omission '{page}' has no why")
    for page in sorted(chooser_set - pages):
        found.append(f"chooser '{page}' is not a page in sources/")
    return found


def catalog_integrity_problems(catalog):
    """Checks structural invariants across phone and wear entries in component-catalog.json."""
    found = []
    for surface in ("phone", "wear"):
        seen_wires = set()
        seen_calls = set()
        for component in catalog[surface]["components"]:
            wire = component.get("wire", "")
            if not wire.strip():
                found.append(f"{surface}: blank wire name")
            elif wire in seen_wires:
                found.append(f"{surface}: duplicate wire name '{wire}'")
            seen_wires.add(wire)
            for trait in component.get("traits", []):
                if trait not in VALID_TRAITS:
                    found.append(f"{surface}.{wire}: unknown trait '{trait}'")
            for call in component.get("calls", []):
                name = call.get("name", "")
                if not name.strip():
                    found.append(f"{surface}.{wire}: blank call name")
                elif name in seen_calls:
                    found.append(f"{surface}: duplicate call name '{name}'")
                seen_calls.add(name)
    return found


class M3PageCoverageTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.catalog = load_catalog()
        cls.claims = phone_m3_claims(cls.catalog)
        cls.omissions = phone_m3_omissions(cls.catalog)
        cls.choosers = phone_m3_choosers(cls.catalog)

    def test_catalog_structural_invariants_hold(self):
        self.assertEqual(catalog_integrity_problems(self.catalog), [])

    def test_every_page_is_claimed_or_omitted(self):
        self.assertEqual(
            problems(self.claims, self.omissions, source_pages(), self.choosers),
            [],
        )

    def test_a_new_page_fails(self):
        found = problems(self.claims, self.omissions, source_pages() | {"stepper"}, self.choosers)
        self.assertEqual(
            found,
            ["page 'stepper' is neither claimed nor omitted in component-catalog.json"],
        )

    def test_a_page_that_no_longer_exists_fails(self):
        found = problems(
            self.claims,
            self.omissions,
            source_pages() - {"carousel", "navigation-drawer"},
            self.choosers,
        )
        self.assertIn("catalog claims 'carousel', which is not a page in sources/", found)
        self.assertIn("catalog omits 'navigation-drawer', which is not a page in sources/", found)

    def test_an_omission_needs_a_known_reason_and_a_why(self):
        omissions = {"x": {"reason": "boring", "why": " "}}
        found = problems({}, omissions, {"x", *self.choosers}, self.choosers)
        self.assertEqual(len(found), 2)

    def test_claimed_composables_exist_in_inventory(self):
        inventory = load_inventory()
        missing_inv = []
        for page, composables in sorted(self.claims.items()):
            for sym in composables:
                if sym not in inventory:
                    missing_inv.append(f"{page}: {sym}")
        self.assertEqual(missing_inv, [])


if __name__ == "__main__":
    unittest.main()
