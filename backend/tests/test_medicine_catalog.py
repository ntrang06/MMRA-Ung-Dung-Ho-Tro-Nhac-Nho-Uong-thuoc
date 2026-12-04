from datetime import datetime, timezone
import unittest

from app.services.medicine_catalog import (
    find_possible_duplicates,
    import_openfda_records,
    source_document_id,
)


class FakeSnapshot:
    def __init__(self, doc_id, data):
        self.id = doc_id
        self._data = data
        self.exists = data is not None

    def to_dict(self):
        return dict(self._data or {})


class FakeDocument:
    def __init__(self, collection, doc_id):
        self.collection = collection
        self.id = doc_id

    def set(self, data, merge=False):
        self.collection.writes += 1
        current = self.collection.records.get(self.id, {}) if merge else {}
        self.collection.records[self.id] = {**current, **data}


class FakeCollection:
    def __init__(self, records=None):
        self.records = dict(records or {})
        self.writes = 0

    def stream(self):
        return [FakeSnapshot(doc_id, data) for doc_id, data in self.records.items()]

    def document(self, doc_id):
        return FakeDocument(self, doc_id)


class FakeFirestore:
    def __init__(self, records=None):
        self.catalog = FakeCollection(records)

    def collection(self, name):
        assert name == "medicineCatalog"
        return self.catalog


def sample_product():
    return {
        "product_ndc": "12345-678",
        "brand_name": "Example Medicine",
        "dosage_form": "TABLET",
        "labeler_name": "Example Pharma",
        "last_updated": "20240115",
        "active_ingredients": [{"name": "Example ingredient", "strength": "10 mg/1"}],
    }


class MedicineCatalogImportTests(unittest.TestCase):
    def test_duplicate_review_requires_matching_product_details_not_shared_metformin(self):
        base = {
            "name": "Metformin + Sitagliptin 50 mg / 1000 mg",
            "activeIngredient": "Metformin + Sitagliptin",
            "strength": "50 mg / 1000 mg",
            "dosageForm": "TABLET",
            "manufacturer": "Example Pharma",
        }
        records = [
            ("same-product", dict(base)),
            ("different-strength", {**base, "strength": "50 mg / 500 mg"}),
            ("different-form", {**base, "dosageForm": "ORAL SOLUTION"}),
            ("different-maker", {**base, "manufacturer": "Other Pharma"}),
            ("different-combination", {
                **base,
                "name": "Metformin + Dapagliflozin 10 mg / 1000 mg",
                "activeIngredient": "Metformin + Dapagliflozin",
                "strength": "10 mg / 1000 mg",
            }),
            ("metformin-alone", {
                **base,
                "name": "Metformin 1000 mg",
                "activeIngredient": "Metformin",
                "strength": "1000 mg",
            }),
        ]

        self.assertEqual(find_possible_duplicates(base, records), ["same-product"])

    def test_duplicate_source_identity_is_reported_separately_and_not_merged(self):
        product = sample_product()
        existing = {
            "legacy-1": {
                "catalogId": "legacy-1", "sourceSystem": "openfda",
                "sourceRecordId": product["product_ndc"], "name": "Admin name",
                "activeIngredient": "Admin ingredient", "strength": "Admin strength",
                "dosageForm": "Admin form", "manufacturer": "Admin maker",
                "fieldOverrides": ["name"],
            },
            "legacy-2": {
                "catalogId": "legacy-2", "sourceSystem": "openfda",
                "sourceRecordId": product["product_ndc"], "name": "Other document",
            },
        }
        db = FakeFirestore(existing)

        result = import_openfda_records(db, [product], dry_run=True)

        self.assertEqual(result["duplicateSourceIdentities"], 1)
        source_issue = next(item for item in result["reviewItems"] if item["reason"] == "duplicate_source_identity")
        self.assertEqual(source_issue["possibleDuplicateCatalogIds"], ["legacy-2"])
        self.assertEqual(db.catalog.writes, 0)
        self.assertEqual(db.catalog.records, existing)

    def test_dry_run_reports_new_record_without_firestore_writes(self):
        db = FakeFirestore()
        result = import_openfda_records(db, [sample_product()], dry_run=True)

        self.assertEqual(result["recordsSeen"], 1)
        self.assertEqual(result["newRecords"], 1)
        self.assertTrue(result["dryRun"])
        self.assertEqual(db.catalog.writes, 0)
        self.assertEqual(db.catalog.records, {})

    def test_repeated_import_upserts_by_source_identity_and_keeps_admin_overrides(self):
        db = FakeFirestore()
        product = sample_product()
        expected_id = source_document_id("openfda", product["product_ndc"])

        first = import_openfda_records(db, [product], dry_run=False)
        created = db.catalog.records[expected_id]
        created_at = created["createdAt"]
        created["name"] = "Admin corrected name"
        created["active"] = False
        created["fieldOverrides"] = ["name", "active"]
        db.catalog.records[expected_id] = created

        second = import_openfda_records(db, [product], dry_run=False)

        self.assertEqual(first["newRecords"], 1)
        self.assertEqual(second["existingRecords"], 1)
        self.assertEqual(len(db.catalog.records), 1)
        self.assertEqual(db.catalog.records[expected_id]["name"], "Admin corrected name")
        self.assertEqual(db.catalog.records[expected_id]["createdAt"], created_at)
        self.assertEqual(db.catalog.records[expected_id]["fieldOverrides"], ["active", "name"])
        self.assertFalse(db.catalog.records[expected_id]["active"])

    def test_reimport_finds_existing_source_pair_even_with_legacy_document_id(self):
        product = sample_product()
        old_id = "legacy-random-id"
        old_created_at = datetime(2020, 1, 1, tzinfo=timezone.utc)
        db = FakeFirestore({old_id: {
            "catalogId": old_id,
            "sourceSystem": "openfda",
            "sourceRecordId": product["product_ndc"],
            "createdAt": old_created_at,
            "createdByUid": "original-operator",
            "name": "Legacy admin name",
            "fieldOverrides": ["name"],
        }})

        result = import_openfda_records(db, [product], dry_run=False)

        self.assertEqual(result["existingRecords"], 1)
        self.assertEqual(list(db.catalog.records), [old_id])
        self.assertEqual(db.catalog.records[old_id]["name"], "Legacy admin name")
        self.assertEqual(db.catalog.records[old_id]["createdAt"], old_created_at)
        self.assertEqual(db.catalog.records[old_id]["createdByUid"], "original-operator")
