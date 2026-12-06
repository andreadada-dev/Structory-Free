# Minecraft 26.x compatibility — Free

**Engineering status:** source-adapter changes committed; Java 25 + Paper 26.3 API CI enabled. In-game Paper/Folia verification **not yet recorded**. Do not mark the edition as release-certified merely because it compiles.

## Supported targets for verification

| Minecraft server | Java to start the server | Expected adapter | Test status |
| --- | --- | --- | --- |
| Paper 1.21.11 | 21 | VersionLatest | pending |
| Paper 26.1.2 | 25 | VersionLatest | pending |
| Paper 26.2 | 25 | VersionLatest | pending |
| Paper 26.3 | 25 | VersionLatest | pending |
| Folia 26.3 | 25 | VersionLatest | pending |
| 1.17–1.18 legacy regression | version-dependent | Version1718 | pending |
| 26.4 prerelease / future | version-dependent | VersionDefault, unverified | not supported |

**Do not downgrade a world opened by a newer Minecraft version.** Use distinct backed-up test worlds and test-only accounts.

## Automated checks

The CI verifies Java 17 and 21 with the baseline Paper API and Java 25 with the Paper `26.3.build.258-stable` API. All builds retain Java 16 output bytecode. Version routing tests distinguish 26.1–26.3 from future unverified 26.4; skull texture tests verify public Bukkit `PlayerProfile` use rather than private CraftBukkit fields.

## In-game test cases (record PASS/FAIL for each tested server)

- [ ] Boot and clean shutdown: `/plugins` shows Structory without NoClassDefFoundError/LinkageError.
- [ ] `/structory performance`: report Bukkit version, correct `VersionLatest` adapter, scheduler mode and no unexpected task failures.
- [ ] Rebuild and recognize an existing simple YAML structure; invalid layout must not match.
- [ ] Save an item, inspect its persistent data, reload, restart, and read it again.
- [ ] Create and display a custom-textured player head via the plugin's public API; verify texture actually renders after reconnect/restart.
- [ ] GUI, commands and permissions: OP and non-OP behavior, no exception on click.
- [ ] Two-player interaction and item transfer: no duplication/loss.
- [ ] Create/destroy across chunk boundaries and test chunk unload/reload.
- [ ] `/structory reload` and plugin/server stop: no leftover entities, tasks or listeners.
- [ ] Repeat essential cases on Folia (cross-region operations, chunk boundaries, offline/rejoin).
- [ ] Update an existing YAML-only installation without losing files; back up before comparing.
- [ ] Check addon lifecycle and callback exceptions, if addons are installed.

## Acceptance

Record server build, JVM version (`java -version`), final plugin git SHA, startup log, PASS/FAIL, and any failing stack traces. Only then change a row from *pending* to *verified*. A JUnit/Maven green build alone cannot certify server runtime compatibility.

Official server Java requirements: https://docs.papermc.io/paper/getting-started/
