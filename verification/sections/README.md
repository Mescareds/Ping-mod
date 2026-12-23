# Section rendering checks

Use JDK 25 and PowerShell on Windows. Build the mod first. Set `JAVA_HOME` and pass absolute paths to the script.

```powershell
./verification/sections/Verify.ps1 -ModJar $jar -FabricApiJar $api -ClientClasspath $cp -Rounds 32
```

- `$jar` is the normal Ping Mod JAR produced by Gradle.
- `$api` is the Fabric API bundle for 26.3.
- `$cp` is the semicolon-separated runtime classpath for Minecraft 26.3 and its libraries, Fabric Loader 0.20.1, Mixin and dependencies. Exclude mods and use absolute paths. No account or launcher arguments are used.
- `-Rounds` selects the number of seeded mixed sections per combination of cache and six-face settings. Each combination also checks air, enclosed stone and a glass cube surrounded by air.
- `-Graphs` adds random layouts to the connectivity comparison. Fixed cases cover sparse and solid shortcuts and 768 one-block tunnels. Each graph is resolved with the cache inactive and active. All 36 face pairs and the final visited cells must match.
- `-Batches` enables an optional microbenchmark. Use an odd count such as 21 for the median. Each batch resolves 256 prebuilt graphs of one terrain pattern. After four warmup batches the two modes alternate order. Timing includes reading the 36 outputs. Allocation counters cover only the measuring thread. Graph setup and restoring the bit sets are outside the measurement.
- `-BuildBatches` measures section compilation with the recording renderer. Each batch runs 128 builds of each scene. Six warmup batches precede measurement. Region queries, snapshot reads, model lookups and renderer submissions are separate counters. The recording renderer does no lighting or GPU work, so these timings exclude those costs.

The test initializes Fabric's transformer and the block registry in a temporary directory. The two test-only mixins allow an in-memory section snapshot and a region without a live world. The real section compiler runs with a recording Fabric renderer. Every submitted position is checked against an independent scan using Minecraft's face rules. Additional cases cover resource-pack models, leaf settings and solid block states. No client entry point, window, profile, world save or GPU is required.

The cancellation test deliberately throws inside a neighbor lookup. Minecraft may log system-report warnings while wrapping that test exception. The test checks that the caller receives the cancellation and that a subsequent build cannot see stale data.

These checks measure decisions and snapshot reads. They cannot certify pixel output, hardware performance or compatibility with every renderer. The fixture lives outside the mod source sets and is excluded from production JARs.
