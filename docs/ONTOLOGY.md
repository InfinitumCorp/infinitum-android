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
- Storage is in memory; save and load it with `OntologyPersistence` (below).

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

### Persistence (`persist/`)
- `OntologySnapshot.encode(store)` writes the whole ontology (every object type version, link types) plus
  objects and links as UTF-8 JSON; `decode(bytes)` builds a fresh `Ontology` + `ObjectStore`.
- Restore is not trusted: type history is replayed through `registerObjectType`, and every object and link is
  re-validated (property types, required values, primary key, cardinality). Objects of types deprecated since
  they were written are restored. Type versions and timestamps are kept.
- Values are tagged with their runtime kind, so Int/Long, Float/Double and Instant vs epoch-ms come back
  exactly; encoding is deterministic (encode -> decode -> encode is byte-identical).
- The body carries a SHA-256 digest that catches accidental damage. It is not a security control.
- Any failure (bad format, checksum, invalid UTF-8, JSON nesting deeper than 64, rule violations) throws
  `OntologyPersistenceException`.
- Storage backends implement `OntologyStorage` (`read(name)` / atomic `write(name, bytes)`, names
  `[A-Za-z0-9_-]{1,64}`):
  - On device, use the encrypted record store (inf512-v1 envelopes, one per snapshot, max 1 MiB):
    `OntologyStorage.of({ records.get("ontology", it) }, { n, b -> records.put("ontology", n, b) })`.
  - `FileOntologyStorage(dir)` writes plain `<name>.ontology.json` files (temp file, fsync, atomic rename,
    16 MiB read cap) for non-sensitive data and tooling.
- `OntologyPersistence(storage, name).save(store)` / `.load()` (null when nothing was saved).

### Lineage and impact analysis (`lineage/LineageGraph.kt`)
- Nodes (`LineageNode`): `SOURCE`, `TRANSFORM`, `OBJECT_TYPE`, `FIELD` (`Type.property`), `METRIC`,
  `CONSUMER` (agents/services). Object-type and field nodes must exist in the `Ontology`.
- `addEdge(from, to, recordedBy, note)` records "`to` depends on `from`" with a timestamp (injectable
  `Clock`) and actor. Nothing flows into a SOURCE or out of a CONSUMER, self-loops and cycles are refused,
  duplicates are ignored. The graph is append-only.
- `recordMetric(metric, by)` wires a `GovernedMetric` to its object type and every field it reads
  (aggregated property and all filter properties).
- `impact(node, maxDepth)` lists everything downstream (breadth-first, with depth and path);
  `report.consumers` gives the affected agents/services. Impact of an object type also covers everything
  downstream of its fields. `upstream(node)` gives provenance. Depth is limited to 1..64 (default 16).
- `toJson()` / `LineageGraph.fromJson(text, ontology)` round-trip deterministically; loading re-validates
  every node and edge and keeps the original timestamps. Store it next to the snapshot with the same
  `OntologyStorage` backends.

### Governed actions, policies and audit (`action/`)
- `ActionType` (via `ActionRegistry`): a declarative action bound to one object type, with one
  `ActionKind` (CREATE_OBJECT, MODIFY_OBJECT, DELETE_OBJECT, CREATE_LINK, DELETE_LINK), typed
  `ActionParameter`s (each must match the property type it sets; modify actions can never set the
  primary key; create actions must take it), an optional `Filter` precondition on the target, its own
  `allowedRoles`, and a version (a change needs a higher version; history kept).
- `AccessPolicy` + `TypePolicy` (default deny): per type `readRoles`/`writeRoles` (RBAC), an optional
  `RowRule` (ABAC: row property must equal a principal attribute; `rowBypassRoles` skip it) and
  `columnRoles` (column-level: masked on read, refused on write without the role; the primary key cannot
  be restricted). `Principal` = id, roles, attributes; AI agents are principals too.
- `ActionExecutor.execute(principal, ActionRequest)`: checks action roles, type write roles, parameter
  types, target existence and precondition, row rule on the before *and* after state (no moving rows
  out of or into someone's scope), column rule on touched columns, link far-end scope, and the store's
  own schema/cardinality checks. `dryRun = true` runs every check and returns the `PlannedChange`
  (before/after, changed properties) without writing. Result status: COMMITTED, DRY_RUN, DENIED, INVALID.
- `ActionExecutor.read(principal, type, filter)`: policy-filtered reads with hidden columns removed;
  filters on hidden columns are refused so they cannot be probed.
- `AuditLog`: every request (including denied/invalid/dry-run) appends an immutable `AuditEntry`
  (seq, time, actor, action, target, canonical params, status, detail) whose SHA-256 hash covers the
  previous entry's hash. No API edits or removes entries. `verify()` recomputes the chain;
  `toJson()`/`AuditLog.fromJson()` round-trip and refuse any altered, dropped or reordered entry.
  Pin `head()` elsewhere to also detect truncation of the newest entries.

### Query and indexing engine (`query/QueryEngine.kt`)
- `QueryEngine(executor: ActionExecutor, metrics: GovernedMetricRegistry)` is the read/query surface
  over the store, built for people and AI agents. Every method is policy-aware: the caller must be
  allowed to read the type (`SecurityException` otherwise), rows outside the caller's `RowRule` scope
  are invisible, restricted columns are masked, and nothing derived from a hidden column is returned.
- `search(principal, typeId, filter?, orderBy = [SortKey(property, descending)], limit?, offset = 0)`:
  filtered object search (the typed `Filter` from `Filter.kt`, validated against the type), multi-key
  sorting (nulls first ascending / last descending, numeric values compared exactly), and paging.
  `limit` is 1..1000, `offset >= 0`. Filters and sorts on hidden columns are refused; rows come back
  masked.
- `getObject(principal, typeId, key)`: one masked object, or null when missing or out of scope.
- `neighbours(principal, typeId, key, linkTypeId?, direction = BOTH)`: one-hop links, filtered to
  neighbours the caller may see. An invisible or missing origin returns an empty list.
- `traverse(principal, typeId, key, maxDepth, linkTypeId?, direction = BOTH, targetType?)`:
  breadth-first multi-hop reachability with a depth limit (1..16). Each reached object appears once
  with its shortest route as a `TraversalPath` (`nodes`, `linkTypes`, masked `target`, `depth`),
  sorted by depth, type and key. Cycles and self-links never loop; traversal never walks through or
  returns an invisible object. `targetType` restricts what is reported, not what is traversed.
- `findPaths(principal, from: ObjectRef, to: ObjectRef, maxDepth, linkTypeId?, direction = BOTH,
  maxPaths = 16)`: all simple paths (no repeated object) between two objects, capped at
  `maxPaths` (1..64), in link insertion order. No zero-hop path is returned.
- `aggregate(principal, metricId, groupBy = [])`: a governed metric over the rows the caller may see
  only (`GovernedMetricRegistry.evaluateScoped`), with the metric's own filter and the usual
  multi-key group-by. The metric's property, filter fields and group-by fields must all be readable
  columns, or the call is refused. A caller whose row scope is empty gets an empty grouping (or one
  zero row when there is no group-by).

### Agent tool surface (`agent/AgentToolSurface.kt`)
MCP-style tools for AI agents over `QueryEngine`, `ActionExecutor`, the metric registry and (optionally) the
lineage graph. The Android app has no HTTP server, so the surface is transport-neutral: `tools()` returns
descriptors (name, description, JSON-Schema), `call`/`callJson` runs one tool, and `handleRpc` speaks
JSON-RPC 2.0 (`initialize`, `tools/list`, `tools/call`), so any host (a service, a local bridge, an MCP
server) can expose it unchanged.

Tools: `ontology_describe` (catalogue of what the caller may use), `ontology_search`, `ontology_get`,
`ontology_neighbours`, `ontology_traverse`, `ontology_paths`, `ontology_aggregate` (governed metric, never
recomputed by the agent), `ontology_action_run` and `ontology_lineage` (downstream impact or upstream provenance).
Filters are JSON: `{"op":"and","parts":[{"op":"gte","property":"points","value":5},{"op":"eq","property":"status","value":"open"}]}`
(ops: eq ne gt gte lt lte in isNull and or not; nested at most 16 deep).

Safety rules: the `Principal` comes from the host, never from the request (extra arguments such as
`principal` are rejected); every call goes through the same RBAC/ABAC/column checks and audit log as in-process
code; `ontology_action_run` is a dry run unless `dryRun:false` is passed; plans and the catalogue omit columns,
types and lineage the caller cannot read; requests are capped at 256 KiB; failures are `{"error":{"code":
"invalid"|"denied"|"internal","message":..}}` with no stack traces. Timestamps are epoch milliseconds.

### Tests
`ontology/src/test/kotlin`: `OntologyValidationTest`, `ObjectStoreTest`, `metric/GovernedMetricTest`,
`persist/OntologyPersistenceTest`, `persist/JsonTest`, `lineage/LineageGraphTest`, `action/ActionExecutorTest`,
`query/QueryEngineTest`, `agent/AgentToolSurfaceTest`, `seed/InfinitumDomainTest`, `persist/DomainPersistenceTest`,
`persist/RestoredDomainAgentTest` (agent writes survive save and restore, agents stay read-only, audit chain verifies)
(plus the earlier registry, link and metric tests).
`app/src/test/.../OntologyEncryptedStorageTest` covers the encrypted round trip. Gradle: `./gradlew :ontology:test`
and `:app:testDebugUnitTest` (JUnit 4).

### Extending
Register new types with `registerObjectType`; to evolve a type, register the next version with added
optional properties only. Register links after both end types exist.
Add a governed action by registering an `ActionType` and a `TypePolicy` for its object type (types
without a policy are unreachable through `ActionExecutor`). Query it through `QueryEngine`; an AI
agent is just a `Principal`, so give it the roles and attributes it should have and nothing else.

## App domain seed (`seed/InfinitumDomain`)

`InfinitumDomain.create()` wires every layer above around this app's own data model:
`MasterVault` (inf512 vault metadata), `RecordPurpose` (the purpose namespace of
`EncryptedRecordStore`) and `EncryptedRecord` (metadata of one sealed record). Links:
`sealsRecord` (vault -> record) and `classifiesRecord` (purpose -> record). Governed metrics:
`record_count`, `record_bytes_total`, `large_record_count`. Actions: `registerVault`,
`registerPurpose`, `registerRecord`, `reclassifyRecord`, `purgeRecord`, `sealUnderVault`,
`classifyRecord`. Roles: owner, service, auditor, agent; agents are read-only and the
`sensitivity` column is hidden from them. Lineage runs `EncryptedRecordStore` ->
`Inf5Codec.seal` -> `EncryptedRecord` -> metrics -> `ontology-agent`. Only metadata is modelled:
record contents and key material never enter the ontology. Snapshots can be saved through
`OntologyStorage` backed by `EncryptedRecordStore`.

## Persisting the app domain

`DomainPersistence(storage)` saves an `InfinitumDomain` as two snapshots in any
`OntologyStorage` (on Android, the encrypted record store): the object store
(`domain-objects`) and the hash-chained audit log (`domain-audit`). The audit log is written
first so a crash between the two writes never loses audited changes. `load()` returns a fresh
domain when nothing is saved; otherwise it rebuilds the code-defined parts (metrics, actions,
policies, lineage) around the restored store and verifies the audit chain. A tampered audit
log throws `AuditIntegrityException`; a damaged snapshot throws `OntologyPersistenceException`.

## App service (`app/OntologyService`)

`OntologyService(records)` is the app-side entry point: `load()` restores the domain (or builds a
fresh one) and `save(domain)` persists it, both through `EncryptedRecordStore` under the reserved
purpose `ontology`. On disk the snapshots are inf512-v1 envelopes, so object and audit data are
unreadable without the master. Covered by `OntologyServiceTest`.
