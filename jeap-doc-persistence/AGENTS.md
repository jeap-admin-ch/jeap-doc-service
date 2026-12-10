# Persistence guidance

Read [architecture](../docs/architecture.md), [architecture import](../docs/architecture-import.md)
and [uploads](../docs/uploads.md) for the persistence contracts.

## Migrations and transactions

- Never edit a released migration. Flyway validates each script's checksum, so a database that ran
  the old text fails to start; add a new migration instead.
- On an unreleased feature branch, squash its migrations into one rather than adding one per fix.
- Preserve whole-model replacement in one transaction and consistent snapshot reads across its
  child queries. Artifacts must not have foreign keys that delete their blobs on model replacement.
- Updates after an upload claim must still require ownership of that attempt. Treat zero updated
  rows as a lost claim, not as permission to overwrite the winner.
- Only the `DisplayReads` adapter routes eligible reads to a read replica. Do not add
  `@TransactionalReadReplica` elsewhere.

## Queries and identities

- Bind architecture child IDs as one array: `parent_id = any(:ids)` with `Long[]`.
  Do not use a derived `IdIn(Collection)` query. `ChildQueriesBindArraysTest` protects the
  PostgreSQL parameter limit.
- Match lookup, delete, confirm and in-memory identity comparisons to the database's unique key.
  For indexes on `lower(...)`, write matching queries; derived `IgnoreCase` uses `upper(...)`.
- Use records for composite in-memory keys, not names joined with a separator.
- Read replication identities and entity tags through closed projections, without loading blobs.
  Use modifying delete queries rather than derived deletes that first load each entity.
- Preserve `Persistable` handling for new composite-ID child entities. A primitive ID component
  otherwise makes `save()` merge; `ArchitectureModelRepositoryAdapterIT` checks statement counts.

## Tests

- Adapter integration tests use `PostgresTestContainerBase`.
- The shutdown tests deliberately start a partial application without upstream adapters.
  Keep required domain-port stubs in their shared test application in `BuildShutdownIT`.
- Changes to replica routing must cover every `DisplayReads` method in `DisplayReadsAdapterIT`.
- Run the full reactor verification when a domain dependency or migration affects application
  startup, not only this module's repository tests.
