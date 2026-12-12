# Real Minecraft integration tests (Free + Premium)

The harness is a separate **test-only plugin**. It is not a dependency or resource of either distributable Structory JAR.

## CI matrix

Every main push and pull request runs Paper, Folia and Spigot **26.3** on Java 25. The manually selected full matrix also checks 1.19.4 (17), 1.20.6 and 1.21.11 (21), 26.1.2 and 26.2 (25) on all three platforms. Historical Folia releases may be alpha/beta; the runner records the actual channel and fails explicitly if the target has no downloadable build. A separate unsupported future version is not certified by these tests.

Paper/Folia come from the official Fill v3 API (SHA-256 verified); Spigot is built with official BuildTools. The build downloads and server versions are recorded in CI. The run is a localhost-only offline-mode disposable world, not a production server; the harness refuses to enable without its test flag. No server JAR or test-world archive is published as a GitHub release or Actions artifact. Server logs are printed on failures.

## What is actually exercised

- Two real protocol clients (E2EAlice OP and E2EBob non-OP), connection, command routing, preview inventory opening, GUI click/cursor behavior, permission denial.
- Real-world blocks: incomplete structure rejection and successful creation through the Bukkit PlayerInteractEvent listener (server-side injected event with a real Player, not a client ray-tracing assertion).
- Physical recipe slots: real inventory debit, wrong recipe rejection, replacement/refund, valid consumption, exact reward count, repeated craft / no duplicate outputs.
- Premium: Copper Generator layout, versioned JSON extraction, live BlockDisplay entity and model uniqueness, private altar authorization, virtual preview isolation and funded commit, no world reward, stale-session and auto authorization replay, full-inventory rollback, disconnect/reconnect cleanup.
- Real scheduler/platform checks with players separated by 512 blocks, reload and a clean stop/restart preserving registered instances; modified generator JSON must survive reload and restart.
- Startup, exceptions, failure to enable and region-thread errors are fail-closed. Test stage timeout or bot error is a failure, never an implicit pass.

The headless client dependency is the exact npm version of the community Mineflayer fork supporting protocol 26.3; its upstream support is not guaranteed. Install scripts are disabled, checkout credentials are not persisted, clients run only on loopback. Transitive packages should be locked after the first validated installation. A bot protocol incompatibility is reported as a test infrastructure failure, not a Structory compatibility pass.

## Run locally

Build the actual shaded Free or Premium JAR and compile this independent harness on Java 21:

```sh
mvn -B -f integration/minecraft/pom.xml package
npm --prefix integration/minecraft install --ignore-scripts --no-audit --no-fund
# switch to the JVM required by the target server
python3 integration/minecraft/run.py --edition free --platform paper --version 26.3 \
  --plugin structory-free/target/Structory-Free-26.2-SNAPSHOT.jar \
  --harness integration/minecraft/target/Structory-E2E.jar
```

Premium uses the same pinned harness checkout with `--edition premium` and its own shaded JAR.

## Not certified by this suite alone

Visual appearance/pixels, complete third-party integration permutations, crash durability (hard process kill, database/cluster failures), every custom recipe/animation, actual mouse ray-tracing of world interactions, full concurrency stress testing and every edge case in the existing manual matrices. The first run must be reviewed and any failed cases fixed rather than marked as passing. Do not tag a stable release just because source-level tests pass.
