export interface CatalogMedicine {
  catalogId: string;
  name: string;
  activeIngredient?: string;
  strength: string;
  dosageForm: string;
  source: string;
  sourceSystem: "openfda" | "drug_admin_vn" | "health_canada" | "manual";
  sourceRecordId?: string | null;
  manufacturer?: string;
  duplicateReviewStatus?: "clear" | "needs_review" | "resolved";
  duplicateReviewReason?: string | null;
  possibleDuplicateCatalogIds?: string[];
  active: boolean;
  createdAt: string;
  updatedAt: string;
  updatedByUid: string;
}
