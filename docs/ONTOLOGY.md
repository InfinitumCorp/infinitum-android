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

## Implemented so far (module `:ontology`, pure Kotlin/JVM)

### Object types (`OntologyRegistry.kt`)
- `Ontology` is an independent registry; `OntologyRegistry` is the process-wide default instance.
- `ObjectType`: `id`, `version`, `properties` (`STRING`, `INTEGER` (64-bit), `BOOLEAN`, `DOUBLE`, `TIMESTAMP`),
  `primaryKey` (STRING or INTEGER; defaults to the first property), `required`, `description`, `tags`,
  `deprecated` / `deprecationNote`.
- Checked on registration: names match `[A-Za-z][A-Za-z0-9_]{0,63}`, at least one property, the primary key
  exists, required properties exist, version >= 1.
- New versions must be higher and additive only: no removed or retyped properties, no new required
  properties, no primary key change. `versionHistory(id)` keeps every version.
- `deprecateObjectType(id, note)` records a new deprecated version; writes to it are refused, reads still work.

### Link types (`LinkType.kt`)
- Direction is source -> target. Cardinality: `ONE_TO_ONE`, `ONE_TO_MANY` (each target has one source),
  `MANY_TO_ONE` (each source has one target), `MANY_TO_MANY`.
- Registration requires both end types to exist and not be deprecated; link ids are unique.

### Object store (`ObjectStore.kt`)
- `upsert(typeId, properties)` validates every write against the current type: unknown properties, missing
  required values, wrong value types (NaN/Infinity rejected). The primary key value is the object key.
- `link` / `unlink` require both objects and enforce cardinality; duplicate links are refused.
- `neighbours(typeId, key, direction, linkTypeId?)`: one-hop traversal. Bidirectional links appear from both
  ends in every direction.
- `delete` removes the object and every link touching it.
- Storage is in memory for now; persistence through the app's `EncryptedRecordStore` is the next step.

### Filters (`Filter.kt`)
- Typed predicates: `Eq`, `Ne`, `In`, `Compare` (`GT`/`GTE`/`LT`/`LTE`; not on BOOLEAN), `IsNull`,
  `And`, `Or`, `Not`. `validate(type)` checks property names and value types up front.
- Int and Long (and other numbers) compare by value, so `Eq("size", 300)` matches a stored `300L`.

### Governed metrics (`metric/GovernedMetric.kt`)
- `GovernedMetric(id, objectType, aggregation, property?, filter?, version, description, owner)` with
  `COUNT`, `COUNT_DISTINCT`, `SUM`, `AVG`, `MIN`, `MAX`. This is the one canonical computation for that id.
- `GovernedMetricRegistry(ontology)` checks on registration: lower_snake_case id, live (non-deprecated)
  type, property exists, SUM/AVG need INTEGER/DOUBLE, MIN/MAX need a number or TIMESTAMP, COUNT takes no
  property, filter is valid. Changing a metric needs a higher version; `versionHistory(id)` keeps all.
- `evaluate(store, metricId, groupBy)` returns `MetricResult` rows (group values, value, object count),
  sorted by group values. Nulls are skipped by SUM/AVG/MIN/MAX (SUM of nothing is 0, AVG/MIN/MAX null).
  With no group-by there is always exactly one row.
- The older free-text `MetricDefinition` / `MetricRegistry` is kept for compatibility; new code should use
  `GovernedMetric`.

### Tests
`ontology/src/test/kotlin`: `OntologyValidationTest`, `ObjectStoreTest`, `metric/GovernedMetricTest` (plus the earlier registry, link and
metric tests). Gradle: `./gradlew :ontology:test` (JUnit 4).

### Extending
Register new types with `registerObjectType`; to evolve a type, register the next version with added
optional properties only. Register links after both end types exist.
