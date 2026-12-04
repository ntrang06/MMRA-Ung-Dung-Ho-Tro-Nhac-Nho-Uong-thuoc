"""Import a bounded, keyword-filtered sample from openFDA NDC into medicineCatalog."""

from __future__ import annotations

import argparse
import json
import sys
from typing import Any

import httpx

from app.api.v1.shared import get_firestore_client
from app.core.config import get_settings
from app.services.medicine_catalog import import_openfda_records


OPENFDA_NDC_URL = "https://api.fda.gov/drug/ndc.json"
MAX_TOTAL_RECORDS = 1000
MAX_PAGE_SIZE = 100


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--dry-run", action="store_true", help="Read and report only; never write Firestore.")
    mode.add_argument("--apply", action="store_true", help="Write the bounded result after an interactive confirmation.")
    parser.add_argument("--source", choices=("openfda",), default="openfda")
    parser.add_argument("--query", required=True, help="A required product/ingredient keyword; full export is disabled.")
    parser.add_argument("--limit", type=int, default=20, help=f"Maximum records to process (1-{MAX_TOTAL_RECORDS}, default 20).")
    parser.add_argument("--page-size", type=int, default=100, help=f"Records per openFDA page (1-{MAX_PAGE_SIZE}).")
    parser.add_argument("--skip", type=int, default=0, help="Starting openFDA offset for bounded pagination.")
    parser.add_argument("--expected-project-id", help="Required with --apply; must match configured Firebase project.")
    return parser


def _search_expression(query: str) -> str:
    escaped = query.strip().replace("\\", "\\\\").replace('"', '\\"')
    return (
        f'(brand_name:"{escaped}" OR generic_name:"{escaped}" '
        f'OR active_ingredients.name:"{escaped}")'
    )


def fetch_openfda_records(
    *,
    query: str,
    limit: int,
    page_size: int,
    skip: int,
    client: Any = None,
) -> list[dict[str, Any]]:
    records: list[dict[str, Any]] = []
    owned_client = client is None
    http_client = client or httpx.Client(timeout=20.0, follow_redirects=False)
    try:
        while len(records) < limit:
            current_page_size = min(page_size, limit - len(records))
            response = http_client.get(
                OPENFDA_NDC_URL,
                params={
                    "search": _search_expression(query),
                    "limit": current_page_size,
                    "skip": skip + len(records),
                },
            )
            if response.status_code == 404:
                break
            response.raise_for_status()
            payload = response.json()
            page = payload.get("results") if isinstance(payload, dict) else None
            if not isinstance(page, list) or not page:
                break
            records.extend(item for item in page if isinstance(item, dict))
            if len(page) < current_page_size:
                break
    finally:
        if owned_client:
            http_client.close()
    return records[:limit]


def _validate_args(parser: argparse.ArgumentParser, args: argparse.Namespace) -> None:
    if not args.query.strip():
        parser.error("--query must not be blank; unfiltered imports are disabled.")
    if not 1 <= args.limit <= MAX_TOTAL_RECORDS:
        parser.error(f"--limit must be between 1 and {MAX_TOTAL_RECORDS}.")
    if not 1 <= args.page_size <= MAX_PAGE_SIZE:
        parser.error(f"--page-size must be between 1 and {MAX_PAGE_SIZE}.")
    if args.skip < 0:
        parser.error("--skip must be zero or greater.")
    if args.apply and not args.expected_project_id:
        parser.error("--expected-project-id is required with --apply.")


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)
    _validate_args(parser, args)

    settings = get_settings()
    if args.apply:
        if args.expected_project_id != settings.firebase_project_id:
            print("Refusing apply: expected project does not match configured Firebase project.", file=sys.stderr)
            return 2
        confirmation = f"APPLY OPENFDA {settings.firebase_project_id}"
        typed = input(f"This writes at most {args.limit} records into medicineCatalog. Type '{confirmation}' to continue: ")
        if typed != confirmation:
            print("Apply cancelled; no Firestore writes were made.")
            return 2

    try:
        products = fetch_openfda_records(
            query=args.query,
            limit=args.limit,
            page_size=args.page_size,
            skip=args.skip,
        )
    except (httpx.HTTPError, ValueError) as error:
        print(f"openFDA fetch failed ({type(error).__name__}); no records were processed.", file=sys.stderr)
        return 1

    try:
        db = get_firestore_client()
        result = import_openfda_records(db, products, dry_run=args.dry_run)
    except Exception as error:
        print(f"Catalog processing failed ({type(error).__name__}); no success is claimed.", file=sys.stderr)
        return 1

    print(json.dumps(result, ensure_ascii=False, sort_keys=True, indent=2))
    return 0 if result.get("errors", 0) == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
