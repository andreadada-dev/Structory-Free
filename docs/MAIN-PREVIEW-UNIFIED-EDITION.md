# Main-first development, preview and future unified Structory

## Branch and release policy

- main is the intended integration branch, not an automatic production release.
- Integrate the current development branch only after CI passes, compatibility regressions are reviewed, and experimental defaults are audited. Do not merge unrelated Free/Premium code or publish a release as part of this preparation.
- Each new experiment has one explicit entry in PreviewCatalog, an opt-in configuration, ownership of its state, and a negative test for disabled behavior. After promotion, remove the experimental marker but retain the release note.
- /structory preview is a read-only DadaGUI catalogue (console text fallback). OP permission: structory.cmd.preview. It never writes configuration or activates crafting. Distinct from /structory admin preview (physical layout visualization).
- Free shows concise player-facing 26.3 highlights on a single page, with no experimental entries. Internal build/test details stay in technical documentation. Premium lists its additional changes. Do not advertise unimplemented functionality. Full JDK17/21/25 checks remain required.

## Regression policy for physical crafting

Run Maven tests for matching, ingredient checks, consumption eligibility, reward dispatch and failure handling. Mockito tests simulate boundaries, not Minecraft networking or entities. Do not count manual scenarios as automated passes.

Repeat the following cases on each real supported Paper/Folia server, fresh and upgraded test worlds. Record build, Java version, plugin SHA, inputs, outputs, and logs.

| ID | Scenario | Expected invariant |
| --- | --- | --- |
| C01 | Valid recipe with exact required items | Consume configured input, award exactly one result |
| C02 | Wrong material, insufficient and extra slots | No result, no lost items, no stuck busy flag |
| C03 | Duplicate ingredients with distinct slots | Never charge the same item twice |
| C04 | Overlapping material/title/model predicates | Valid assignment is found, unrelated metadata is rejected |
| C05 | Non-consuming catalyst | Catalyst preserved; consuming ingredients charged once |
| C06 | Recipe discovery/permissions | Undiscovered or unauthorized recipe cannot craft |
| C07 | Double click and two concurrent players | No duplicated output or lost input |
| C08 | Take, replace and break altar mid-craft | Correct refund, no stale recipe-slot entities |
| C09 | Full inventory / result destination | No silent loss or duplicate reward |
| C10 | Disconnect, death, teleport, unload, reload | Correct session cleanup and inventory ownership |
| C11 | Custom item metadata and provider unavailable | Fail safely, no arbitrary item match |
| C12 | Restart with existing instances and custom items | Data and recipes survive |
| C13 | Folia cross-chunk and cross-region interactions | Correct scheduler ownership, no region exceptions |
| C14 | /structory preview as OP, denied player, console | Read-only catalogue, no item extraction, no activation |


## Later: one distribution, license-based capacity

This is a product direction, not implemented in this change. Keep Free and Premium supported until a migration path and licensing policy are approved.
- Ultimately ship one Structory binary (Premium functionality), free to use within a proposed five simultaneous player allowance.
- Define whether capacity means online server players or concurrent Structory users before implementation. Prefer protecting plugin access above the allowance without kicking players, deleting structures or disabling persistence; do not make a network/license outage destroy or strand data.
- Separate entitlement checks from experimental feature flags and permission checks. Design explicit offline grace and signed entitlement validation; avoid per-tick network calls and client-side-only enforcement.
- Preserve existing Premium purchasers' entitlements and existing Free data. Document migration, backups, compatibility, license outage/expiry and rollback.
- Test capacity at 0/5/6 players, concurrent join/leave, offline/online license state, renewal, restart, reload, Folia scheduling and upgrade from both editions.
- Do not set pricing, license backend, player counting semantics, or distribution terms without a product decision.
