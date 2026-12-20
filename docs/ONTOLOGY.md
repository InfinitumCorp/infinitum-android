# Infinitum Unity Ontology (Databricks-Style)

The Infinitum Unity Ontology provides a unified semantic layer connecting business data, entity relationships, metrics, lineage, and governed actions across Infinitum products.

## 1. Semantic Object and Relationship Layer (Unity Catalog Style)
- **Object Types**: Core business entities defined with strict versioning, primary keys, and typed properties (`STRING`, `INTEGER`, `BOOLEAN`, `DOUBLE`).
- **Link Types**: Directional or bidirectional relationships with strict cardinality constraints (`ONE_TO_ONE`, `ONE_TO_MANY`, `MANY_TO_MANY`).
- **Metric Definitions**: Governed KPIs and derived attributes with a single canonical computation expression.

## 2. Lineage and Provenance Graph
Tracks upstream sources through ontology objects to downstream consumers, enabling impact analysis and audit logging.

## 3. Governed Action Types & Policies
Declarative actions bound to objects with ABAC/RBAC policy validation, dry-run capabilities, and immutable audit logs.
