# IdempotencyKey persistence — intended behavior

## Purpose
Make creation requests (post, plan, party) safe to retry. The first request with a given `Idempotency-Key` creates a resource and records which resource it created; a retry with the same key returns that same resource identifier instead of creating a duplicate. The record is written in the same transaction as the created resource, so both exist or neither does.

## Record contents
Each record holds: scope (`CREATE_POST`, `CREATE_PLAN` or `CREATE_PARTY`), owning user, the client key, the created resource's UUID, a request hash, and a creation timestamp set automatically on insert and never updated. All fields except the generated numeric id are required.

## Uniqueness
At most one record exists per (scope, user, key). A second insert with the same triple fails at the database level. The same key may be reused under a different scope or by a different user without conflict. Lookups by (scope, user id, key) return the single matching record, or nothing.

## Storage contract (MySQL 8, Flyway schema)
- Scope is stored as its enum name text (at most 30 characters).
- The key is stored as text up to 255 characters, with no trimming or normalization.
- The resource UUID is stored as its canonical 36-character text form (lowercase, hyphenated) and must read back as an equal UUID. It must not be stored as binary.
- The request hash is exactly 64 characters.
- The user reference is a foreign key, so a record cannot exist for a missing user.

## Key length validation
A null key is valid (the header is optional). A key of 255 characters or fewer is valid, including an empty or exactly 255-character key. A key of 256 or more characters is rejected with an invalid-input error whose message states the 255 maximum.

## Request hashing
The hash is the lowercase hexadecimal SHA-256 of the request's JSON serialization, always 64 characters. Equal requests give equal hashes and requests differing in any serialized field give different hashes. Hashing is deterministic across calls.

## Resolving a retry
Given scope, user, key and the new request's hash:
- No record exists: return nothing, meaning the caller proceeds to create the resource.
- A record exists with the same hash: return the stored resource UUID.
- A record exists with a different hash: raise an idempotency-key conflict error naming the key. The key was reused for a different request, and the stored UUID is not returned.

This is a read-only lookup and never writes.

## Recording
After a successful creation, the service stores a record for (scope, user, key, resource UUID, hash). It does not check for an existing record, so a duplicate triple surfaces as a database uniqueness violation, which callers handle for concurrent retries.

## Bulk deletion
Deleting by a collection of user ids removes all records owned by those users, across all scopes, and returns the number deleted. Records of other users are untouched. An empty collection deletes nothing.
