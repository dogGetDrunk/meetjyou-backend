No defects found.

## Follow-ups

- `config/detekt/baseline.xml` still has the `FunctionNaming` entry for the removed `UserPartyRepository.deleteAllByParty_Uuid`. It does no harm because nothing matches it anymore, but it is now dead. This is outside the spec's grep scope (`.claude src docs`).
