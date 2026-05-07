import type { ColumnDefinition, WideTable } from "./types";

type WideTableModeSource = {
  semanticTimeAxis?: WideTable["semanticTimeAxis"];
  schema: {
    columns: Array<Pick<ColumnDefinition, "category" | "isBusinessDate">>;
  };
};

export function hasWideTableBusinessDateDimension(source: WideTableModeSource): boolean {
  return source.schema.columns.some(
    (column) => column.category === "dimension" && Boolean(column.isBusinessDate),
  );
}

export function resolveWideTableSemanticTimeAxis(
  source: WideTableModeSource,
): NonNullable<WideTable["semanticTimeAxis"]> {
  if (source.semanticTimeAxis === "collection_time" && !hasWideTableBusinessDateDimension(source)) {
    return "collection_time";
  }
  return hasWideTableBusinessDateDimension(source) ? "business_date" : "none";
}

export function resolveWideTableCollectionCoverageMode(
  source: WideTableModeSource,
): NonNullable<WideTable["collectionCoverageMode"]> {
  return hasWideTableBusinessDateDimension(source)
    ? "incremental_by_business_date"
    : "full_snapshot";
}

export function normalizeWideTableMode<T extends WideTable>(wideTable: T): T {
  return {
    ...wideTable,
    semanticTimeAxis: resolveWideTableSemanticTimeAxis(wideTable),
    collectionCoverageMode: resolveWideTableCollectionCoverageMode(wideTable),
  };
}
