# Pipeline agent contract

## Pipeline guardrails

- Common pipeline contract: `mortar guide --lang en` and the global install's `defaults/prompts/roles/` and `defaults/mortar-spec.md` §10
- No production deploys, production/shared DB migrations, force pushes, direct pushes to protected branches, or secret access
- Do not modify the approved intent; a needed change goes back to the human
- A headless critique run writes only its instructed output file
- A stopped critique run is rerun with the same command; never delete shared state by hand
