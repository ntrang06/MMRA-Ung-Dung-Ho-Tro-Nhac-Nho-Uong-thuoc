from __future__ import annotations

import hashlib
import re
import unicodedata
from collections import Counter
from datetime import datetime, timezone
from difflib import SequenceMatcher
from typing import Any, Iterable


SOURCE_LABELS = {
    "openfda": "Mỹ - openFDA",
    "drug_admin_vn": "Việt Nam - Cục Quản lý Dược",
    "health_canada": "Canada - Health Canada DPD",
    "manual": "Admin",
}

SOURCE_ID_PREFIXES = {
    "openfda": "US",
    "drug_admin_vn": "VN",
    "health_canada": "CA",
    "manual": "CATALOG",
}

OVERRIDABLE_FIELDS = {
    "name",
    "activeIngredient",
    "strength",
    "dosageForm",
    "manufacturer",
    "source",
    "active",
}


def normalized_text(value: Any) -> str:
    text = unicodedata.normalize("NFKD", str(value or "").casefold())
    text = "".join(character for character in text if not unicodedata.combining(character))
    return re.sub(r"[^a-z0-9]+", " ", text).strip()


def source_document_id(source_system: str, source_record_id: str) -> str:
    digest = hashlib.sha256(
        f"{source_system.casefold()}\0{source_record_id.strip()}".encode("utf-8")
    ).hexdigest()[:40]
    return f"src_{digest}"


def _source_updated_at(value: Any) -> datetime | None:
    if not value:
        return None
    raw = str(value).strip()
    for pattern in ("%Y%m%d", "%Y-%m-%d"):
        try:
            return datetime.strptime(raw[:10], pattern).replace(tzinfo=timezone.utc)
        except ValueError:
            continue
    return None


def _is_finished_consumer_product(product: dict[str, Any], dosage_form: str, strength: str, manufacturer: str) -> bool:
    form_cf = dosage_form.casefold()
    strength_cf = strength.casefold()
    maker_cf = manufacturer.casefold()

    if "kg/kg" in strength_cf or "g/g" in strength_cf:
        return False
    if "specgx" in maker_cf or ("bulk" in maker_cf and "tablet" not in form_cf and "capsule" not in form_cf):
        return False
    if form_cf == "powder" and not any(unit in strength_cf for unit in ("mg", "g", "mcg", "ml", "unit")):
        return False

    return True


def openfda_record_to_catalog(
    product: dict[str, Any],
    *,
    imported_at: datetime,
) -> tuple[str, dict[str, Any], list[str]] | None:
    source_record_id = str(product.get("product_ndc") or "").strip()
    name = str(product.get("brand_name") or product.get("generic_name") or "").strip()
    missing = [field for field, value in (("product_ndc", source_record_id), ("name", name)) if not value]
    if missing:
        return None

    ingredients = product.get("active_ingredients")
    ingredient_items = ingredients if isinstance(ingredients, list) else []
    active_ingredient = ", ".join(
        str(item.get("name") or "").strip()
        for item in ingredient_items
        if isinstance(item, dict) and str(item.get("name") or "").strip()
    )
    strengths = [
        str(item.get("strength") or "").strip()
        for item in ingredient_items
        if isinstance(item, dict) and str(item.get("strength") or "").strip()
    ]
    dosage_form = str(product.get("dosage_form") or "").strip()
    manufacturer = str(product.get("labeler_name") or "").strip()
    strength = " / ".join(strengths)

    if not _is_finished_consumer_product(product, dosage_form, strength, manufacturer):
        return None

    source_updated_at = _source_updated_at(product.get("last_updated"))

    data = {
        "name": name,
        "activeIngredient": active_ingredient,
        "strength": strength,
        "dosageForm": dosage_form,
        "manufacturer": manufacturer,
        "source": SOURCE_LABELS["openfda"],
        "sourceSystem": "openfda",
        "sourceRecordId": source_record_id,
        "sourceUpdatedAt": source_updated_at,
        "importedAt": imported_at,
        "sourceMetadata": {
            "labelerName": manufacturer,
            "productNdc": source_record_id,
            "brandName": str(product.get("brand_name") or "").strip(),
            "genericName": str(product.get("generic_name") or "").strip(),
            "activeIngredients": [
                {
                    "name": str(item.get("name") or "").strip(),
                    "strength": str(item.get("strength") or "").strip(),
                }
                for item in ingredient_items
                if isinstance(item, dict)
            ],
            "marketingCategory": str(product.get("marketing_category") or ""),
            "dosageForm": dosage_form,
        },
        "fieldOverrides": [],
        "active": True,
        "duplicateReviewStatus": "clear",
        "duplicateReviewReason": None,
        "possibleDuplicateCatalogIds": [],
    }
    if not active_ingredient:
        missing.append("activeIngredient")
    if not strength:
        missing.append("strength")
    if not dosage_form:
        missing.append("dosageForm")
    if not manufacturer:
        missing.append("manufacturer")
    return source_record_id, data, missing


def normalized_ingredient_name(name: str) -> str:
    n = normalized_text(name)
    if n in {"acetaminophen", "paracetamol"}:
        return "paracetamol"
    return n


def _normalized_ingredients_set(ingredient_str: str) -> frozenset[str]:
    if not ingredient_str:
        return frozenset()
    parts = re.split(r"[,+]", ingredient_str)
    return frozenset(normalized_ingredient_name(p) for p in parts if normalized_ingredient_name(p))


def _normalized_strength(strength_str: str) -> str:
    s = normalized_text(strength_str)
    tokens = re.findall(r"(\d+(?:\.\d+)?)\s*(mg|g|mcg|ml|%)", s)
    if tokens:
        unique_tokens = sorted(set(f"{num} {unit}" for num, unit in tokens))
        return " ".join(unique_tokens)
    return s


def _normalized_dosage_form(form_str: str) -> str:
    s = normalized_text(form_str)
    if any(k in s for k in ("tablet", "vien", "nen", "pill")):
        return "tablet"
    if any(k in s for k in ("capsule", "cap", "nang")):
        return "capsule"
    if any(k in s for k in ("syrup", "siro", "solution", "dung dich")):
        return "liquid"
    return s


def find_possible_duplicates(
    candidate: dict[str, Any],
    existing_records: Iterable[tuple[str, dict[str, Any]]],
    *,
    exclude_catalog_id: str | None = None,
    limit: int = 5,
) -> list[str]:
    candidate_name = normalized_text(candidate.get("name"))
    candidate_ingredients = _normalized_ingredients_set(candidate.get("activeIngredient"))
    candidate_strength = _normalized_strength(candidate.get("strength"))
    candidate_form = _normalized_dosage_form(candidate.get("dosageForm"))
    candidate_manufacturer = normalized_text(candidate.get("manufacturer"))
    matches: list[tuple[float, str]] = []

    for catalog_id, record in existing_records:
        if catalog_id == exclude_catalog_id:
            continue
        existing_name = normalized_text(record.get("name"))
        if not candidate_name or not existing_name:
            continue
        name_similarity = SequenceMatcher(None, candidate_name, existing_name).ratio()

        existing_ingredients = _normalized_ingredients_set(record.get("activeIngredient"))
        same_ingredients = (
            bool(candidate_ingredients)
            and bool(existing_ingredients)
            and candidate_ingredients == existing_ingredients
        )

        existing_strength = _normalized_strength(record.get("strength"))
        same_strength = (
            bool(candidate_strength)
            and bool(existing_strength)
            and candidate_strength == existing_strength
        )

        existing_form = _normalized_dosage_form(record.get("dosageForm"))
        same_form = (
            not candidate_form
            or not existing_form
            or candidate_form == existing_form
        )

        existing_manufacturer = normalized_text(record.get("manufacturer"))
        same_manufacturer = (
            not candidate_manufacturer
            or not existing_manufacturer
            or "admin" in existing_manufacturer
            or "local" in existing_manufacturer
            or candidate_manufacturer in existing_manufacturer
            or existing_manufacturer in candidate_manufacturer
        )

        same_product_details = same_ingredients and same_strength and same_form and same_manufacturer

        if same_product_details and name_similarity >= 0.96:
            matches.append((name_similarity, catalog_id))

    matches.sort(key=lambda item: (-item[0], item[1]))
    return [catalog_id for _, catalog_id in matches[:limit]]


def import_openfda_records(
    db: Any,
    products: Iterable[dict[str, Any]],
    *,
    dry_run: bool,
    now: datetime | None = None,
) -> dict[str, Any]:
    imported_at = now or datetime.now(timezone.utc)
    collection = db.collection("medicineCatalog")
    existing_snapshots = list(collection.stream())
    existing_records = [
        (snapshot.id, snapshot.to_dict() or {})
        for snapshot in existing_snapshots
        if getattr(snapshot, "exists", True)
    ]
    counters = Counter()
    missing_counts: Counter[str] = Counter()
    review_items: list[dict[str, Any]] = []

    for product in products:
        counters["recordsSeen"] += 1
        try:
            mapped = openfda_record_to_catalog(product, imported_at=imported_at)
            if mapped is None:
                counters["invalidRecords"] += 1
                missing_counts["product_ndc_or_name"] += 1
                continue

            source_record_id, imported_data, missing = mapped
            missing_counts.update(missing)
            catalog_id = source_document_id("openfda", source_record_id)
            current_entry = next(
                (
                    (record_id, record)
                    for record_id, record in existing_records
                    if record_id == catalog_id
                    or (
                        record.get("sourceSystem") == "openfda"
                        and str(record.get("sourceRecordId") or "").strip() == source_record_id
                    )
                ),
                None,
            )
            current_id, current = current_entry if current_entry else (catalog_id, None)
            same_source_ids = [
                record_id
                for record_id, record in existing_records
                if record_id != current_id
                and record.get("sourceSystem") == "openfda"
                and str(record.get("sourceRecordId") or "").strip() == source_record_id
            ]
            possible_duplicates = find_possible_duplicates(
                imported_data,
                existing_records,
                exclude_catalog_id=catalog_id,
            )

            if current is None and possible_duplicates:
                current_id = possible_duplicates[0]
                current = next((record for record_id, record in existing_records if record_id == current_id), None)

            if possible_duplicates and current is None:
                counters["nearDuplicates"] += 1
                review_items.append({
                    "catalogId": current_id,
                    "sourceRecordId": source_record_id,
                    "reason": "matching_product_details",
                    "possibleDuplicateCatalogIds": possible_duplicates,
                })
            if same_source_ids:
                counters["duplicateSourceIdentities"] += 1
                review_items.append({
                    "catalogId": current_id,
                    "sourceRecordId": source_record_id,
                    "reason": "duplicate_source_identity",
                    "possibleDuplicateCatalogIds": same_source_ids,
                })

            if current is None and possible_duplicates:
                current_id = possible_duplicates[0]
                current = next((record for record_id, record in existing_records if record_id == current_id), None)

            if current is None:
                counters["newRecords"] += 1
                merged = {
                    **imported_data,
                    "catalogId": catalog_id,
                    "sourceRecordId": source_record_id,
                    "sourceRecordIds": [source_record_id],
                    "createdAt": imported_at,
                    "updatedAt": imported_at,
                    "updatedByUid": "system:openfda-importer",
                }
            else:
                counters["existingRecords"] += 1
                overrides = set(current.get("fieldOverrides") or []) & OVERRIDABLE_FIELDS
                merged = dict(imported_data)
                existing_source_ids = list(current.get("sourceRecordIds") or [])
                if current.get("sourceRecordId") and current.get("sourceRecordId") not in existing_source_ids:
                    existing_source_ids.append(current.get("sourceRecordId"))
                if source_record_id not in existing_source_ids:
                    existing_source_ids.append(source_record_id)

                for field in overrides:
                    if field in current:
                        merged[field] = current[field]
                merged.update({
                    "catalogId": current.get("catalogId") or current_id,
                    "sourceRecordId": current.get("sourceRecordId") or source_record_id,
                    "sourceRecordIds": existing_source_ids,
                    "createdAt": current.get("createdAt", imported_at),
                    "createdByUid": current.get("createdByUid", "system:openfda-importer"),
                    "updatedAt": imported_at,
                    "updatedByUid": "system:openfda-importer",
                    "fieldOverrides": sorted(overrides),
                    "active": current.get("active", True) if "active" in overrides else imported_data["active"],
                    "duplicateReviewStatus": current.get("duplicateReviewStatus", "clear"),
                    "duplicateReviewReason": current.get("duplicateReviewReason"),
                    "possibleDuplicateCatalogIds": current.get("possibleDuplicateCatalogIds", []),
                })

            if possible_duplicates and current is None:
                merged["duplicateReviewStatus"] = "needs_review"
                merged["duplicateReviewReason"] = "matching_product_details"
                merged["possibleDuplicateCatalogIds"] = possible_duplicates
            elif possible_duplicates and current is not None and current.get("duplicateReviewStatus") != "resolved":
                merged["duplicateReviewStatus"] = "needs_review"
                merged["duplicateReviewReason"] = "matching_product_details"
                merged["possibleDuplicateCatalogIds"] = possible_duplicates
            if same_source_ids:
                merged["duplicateReviewStatus"] = "needs_review"
                merged["duplicateReviewReason"] = "duplicate_source_identity"
                merged["possibleDuplicateCatalogIds"] = same_source_ids

            if not dry_run:
                collection.document(current_id).set(merged, merge=True)
                existing_records = [
                    (record_id, record)
                    for record_id, record in existing_records
                    if record_id != current_id
                ]
                existing_records.append((current_id, merged))
        except Exception:
            counters["errors"] += 1

    return {
        **dict(counters),
        "missingFields": dict(missing_counts),
        "reviewItems": review_items,
        "dryRun": dry_run,
    }
