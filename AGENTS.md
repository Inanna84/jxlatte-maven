# AGENTS.md

Pure-Java JPEG XL decoder (WIP). Parent `com.traneptora:jxlatte:0.1.0-SNAPSHOT` (pom). Modules: `jxlatte-lib` (decoder), `jxlatte-cli` (CLI + PNG/PFM/NPY). Zero runtime deps. MIT.

## Toolchain

- **Bytecode / runtime Java 8**: `pom.xml` `project.build.targetJdk` / `maven.compiler.release` = 8. Classes and CLI target Java 8.
- **Build host JDK ≥ 21** to embed Multi-Release `module-info` (`--release 21` → `META-INF/versions/21/`). On JDK 8–20 that step is skipped (profile `jdk21-modular`).
- Build with **Maven** multimodule. Maven ≥ 3.9 (enforcer). Compiler `-Xlint`.
- CI (`.github/workflows/ci.yml`): Temurin `java: [8, 21, 25]` × Maven `3.9.16` — `mvn -B -ntp validate` then `mvn -B -ntp verify` (Surefire + Failsafe). `setup-java` `cache: maven` for `~/.m2/repository`.
- Conformance CI (`.github/workflows/conformance.yml`): **`workflow_dispatch`** and **`push` to `main` only** (not on PRs). Builds the shaded CLI (JDK 21), checks out pinned `libjxl/conformance`, downloads GCS blobs, runs `conformance.py --lax` on `main_level5.txt`, then `scripts/gate_conformance_allowlist.py` against root `conformance-allowlist.txt` (unexpected failures fail the job; allowlisted known misses are OK until #13–#20 land).
- JUnit **5.10.5** (last line supporting Java 8 runtime).

```sh
mvn clean package   # Multi-Release lib (if JDK≥21) + shaded CLI uber-JAR
mvn clean install   # also install modules locally
mvn test            # unit tests (Surefire *Test) both modules
mvn verify          # unit + integration tests (Failsafe *IT)
mvn -pl jxlatte-lib test
mvn -pl jxlatte-lib verify
mvn -pl jxlatte-cli test
mvn -pl jxlatte-cli verify
```

Jitpack: `mvn clean install -DskipTests` (openjdk21 so Multi-Release `module-info` is built).

### Artifacts

- `jxlatte-lib`: Java 8 bytecode + (when built on JDK ≥ 21) Multi-Release `META-INF/versions/21/module-info.class`, `Automatic-Module-Name: com.traneptora.jxlatte`.
- `jxlatte-cli` shaded uber-JAR: same Multi-Release `module-info` from the lib (kept when shading), `Multi-Release: true`, `Main-Class: com.traneptora.jxlatte.JXLatte`.
- Root `LICENSE` is packaged as `META-INF/LICENSE` in the binary and sources JARs (resource in the parent `pom.xml`, repeated in `jxlatte-cli/pom.xml`, which overrides `<resources>`); shading keeps only the CLI's copy.

## Layout / entrypoints

- `jxlatte-lib/.../com/traneptora/jxlatte/` — `JXLDecoder` → `JXLImage`; packages `bundle`, `color`, `entropy`, `frame`, bitstream `io`, `util`
- Options split: `JXLOptions` (lib, decoder: verbosity / parseOnly / renderVarblocks / norenderSpotColors) vs `CliOptions` (cli, paths + PNG/PFM/NPY + conformance side outputs)
- `jxlatte-cli/` — `JXLatte` (main), `io.PNGWriter`, `io.PFMWriter`, `io.NpyWriter`
- ICC (CLI classpath root): `jxlatte-cli/src/main/resources/{bt2020-d65-pq,bt709-d65-srgb}.icc.zz` via `PNGWriter.class.getResourceAsStream("/….icc.zz")`
- CLI uber-jar via `maven-shade-plugin` (embeds Multi-Release `jxlatte-lib`)
- NPY / conformance: `--format=npy` or `.npy` output; djxl-like `--icc_out` / `--metadata_out` / `--orig_icc_out` / `--preview_out` / `--norender_spotcolors` (supports `--key value`). Local run against [libjxl/conformance](https://github.com/libjxl/conformance) after `download_and_symlink.sh`:

```sh
python3 conformance/scripts/conformance.py \
  --decoder "java -jar jxlatte-cli/target/jxlatte-cli-0.1.0-SNAPSHOT.jar" \
  --corpus conformance/testcases/main_level5.txt --lax --results dump.json
python3 scripts/gate_conformance_allowlist.py dump.json conformance-allowlist.txt
```

## Tests

Convention: Surefire runs `*Test` (unit); Failsafe runs `*IT` (integration) on `verify`.

**Unit (`*Test`)** — no image I/O: helpers (`MathHelper`, `ImageBuffer`, `Bitreader`, …), color math, `NpyWriterTest` (synthetic `.npy` header/payload), etc.

**Integration (`*IT`)** — read/generate image files or goldens:

- **jxlatte-lib** `JXLDecoderSamplesIT` — decode all classpath `/samples/*.jxl` (dims/channels).
- **jxlatte-lib** `JXLImageApiIT` — API smoke on decoded samples (`art.jxl`, HDR).
- **jxlatte-cli** `PNGWriterGoldenIT` — decode subset → PNG (HDR → 16-bit, like `--png-hdr=auto`) → byte-compare `jxlatte-cli/src/test/resources/golden/*.png`.
- Samples: single copy in root `samples/`. Both modules add it as a test resource directory (`<testResources>` in their `pom.xml`), so the build copies it to `target/test-classes/samples/`; jxlatte-cli excludes `ants*.jxl`. Don't add copies under `src/test/resources/`.
- Parameterized lists are **manual**. Adding a sample: put it in root `samples/`, add it to the `Stream` in the IT class(es), and for third-party files add attribution to `samples/README.md`; for golden coverage also regen PNGs.
- Regen goldens after intentional `PNGWriter` / encode-knob changes:

```sh
mvn -pl jxlatte-cli verify -Djxlatte.regenGoldens=true
```

## Verify

```sh
mvn verify
# optional CLI smoke:
java -jar jxlatte-cli/target/jxlatte-cli-0.1.0-SNAPSHOT.jar samples/art.jxl /tmp/out.png
```

`samples/*.jxl` covers modular/VarDCT/HDR/tiled/etc. Root `/*.png` and `/*.jxl` are gitignored (local outputs).

## Versioning

Bump together when releasing: root `pom.xml` / module versions, and `JXLatte.JXLATTE_VERSION`.

## Commits (AI agents)

When an agent authors or materially assists a change, the commit message **must** end with an `Assisted-by` trailer naming the agent and model (Linux-kernel-style provenance). Do not invent a model string; if the tool hides it, use `auto`.

```text
Assisted-by: AGENT_NAME:MODEL_VERSION
```

Example:

```text
fix MathHelper edge case in ceilLog2

Assisted-by: Cursor:Composer
```

Optional specialized tools may follow the model (`Assisted-by: Cursor:Composer coccinelle`). Basic tools (git, Maven, editors) are omitted. Humans remain responsible for the change; agents must not add `Signed-off-by` / DCO tags.

**Pure vibe coding is rejected.** Commits and PRs that an agent produced without a human reviewing the diff beforehand will not be accepted. The submitter must have inspected the changes and stand behind them.
