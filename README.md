# jxlatte
Work-in-progress pure java JPEG XL decoder

Maven multimodule layout:

- **`jxlatte-lib`** — decoder library (`JXLDecoder`, `JXLImage`, …)
- **`jxlatte-cli`** — CLI (`JXLatte`) plus PNG/PFM/NPY writers and ICC resources

## Compiling

Build with Maven:

```sh
mvn clean install
```

The library artifact will be installed to the local repository, and then you can reference it in your project like this

Maven
```xml
<dependency>
  <groupId>com.traneptora</groupId>
  <artifactId>jxlatte-lib</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
```
Gradle
```groovy
implementation 'com.traneptora:jxlatte-lib:0.1.0-SNAPSHOT'
```
Gradle(Kotlin)
```kotlin
implementation("com.traneptora:jxlatte-lib:0.1.0-SNAPSHOT")
```

For PNG/PFM/NPY writers (`PNGWriter`, `PFMWriter`, `NpyWriter`), depend on `jxlatte-cli` as well (or instead, if you only need the CLI JAR).

Decoder options (`JXLOptions` in `jxlatte-lib`) are separate from CLI I/O options (`CliOptions` in `jxlatte-cli`).

## Running
JXLatte can be executed just like any normal jar file:

```sh
java -jar jxlatte-cli/target/jxlatte-cli-0.1.0-SNAPSHOT.jar samples/art.jxl output.png
java -jar jxlatte-cli/target/jxlatte-cli-0.1.0-SNAPSHOT.jar samples/art.jxl output.npy \
  --icc_out decoded.icc --metadata_out meta.json --norender_spotcolors
```

NPY side flags (`--icc_out`, `--metadata_out`, `--orig_icc_out`, `--preview_out`, `--norender_spotcolors`) match the djxl-style contract expected by `libjxl/conformance/scripts/conformance.py` (`--key value` form is supported).

The library can also be used from application code:

```java
InputStream input = someInputStream;
OutputStream output = someOutputStream;
JXLDecoder decoder = new JXLDecoder(input);
JXLImage image = decoder.decode();
PNGWriter writer = new PNGWriter(image);
writer.write(output);
```

## Features

Supported features:

- All static Modular images
  - All lossless images
  - All JXL Art
  - All Lossy Modular images
- All static VarDCT Images
  - All JPEG reconstructions
  - Other static VarDCT images
  - Varblock Visualization
- Output:
  - PNG
    - SDR
    - HDR
  - PFM
  - NPY (NumPy float64, multi-frame; usable with [libjxl/conformance](https://github.com/libjxl/conformance))

Features not yet supported at this time:

- Progressive decoding (passes are fully decoded; no incremental flush / preview)
- Region-of-interest decoding (TOC is present; groups are not decoded selectively)
- Animation (animation header is parsed; frames with non-zero duration are not emitted)
- Streaming / event-driven decode API (`decode()` is monolithic)
- Container metadata boxes: Exif, XMP, JUMBF, and Brotli-compressed `brob`

## Contributing

Bug reports, feature ideas, and pull requests are welcome. Keep changes focused and prefer small PRs.

### Toolchain

- **Runtime / bytecode**: Java 8 (`maven.compiler.release` = 8)
- **Build host**: JDK ≥ 21 recommended (embeds Multi-Release `module-info`; on JDK 8–20 that step is skipped)
- **Maven** ≥ 3.9
- Zero runtime dependencies; keep it that way unless discussed first

```sh
mvn clean verify   # unit (*Test) + integration (*IT) + package
```

CI runs Temurin Java 8 / 21 / 25 × Maven 3.9.16 (`mvn verify`).

### Formatting

Java sources are formatted with [`formatter-maven-plugin`](https://github.com/revelc/formatter-maven-plugin) using `eclipse_formatter.xml` (CRLF line endings). On JDK &gt; 8, `validate` runs during the build; on JDK 8 it is skipped.

```sh
mvn formatter:format     # rewrite sources to match the formatter profile
mvn formatter:validate   # fail if any .java file is out of format
```

Format before committing; `mvn verify` on JDK 21+ will reject unformatted code.

### Tests

- Unit tests (`*Test`, Surefire): helpers, math, bitstream — no image I/O
- Integration tests (`*IT`, Failsafe): decode samples, API smoke, PNG goldens

```sh
mvn test                              # unit only
mvn verify                            # unit + integration
mvn -pl jxlatte-lib verify
mvn -pl jxlatte-cli verify
```

### Adding a sample

Sample trees and parameterized lists are **manual** (not copied by the build):

1. Add the `.jxl` under root `samples/`
2. Mirror it into the relevant `src/test/resources/samples/` (`jxlatte-lib` and/or `jxlatte-cli`)
3. Update the `Stream` / parameterized list in the IT class(es)
4. For PNG golden coverage, regenerate goldens after intentional encode/output changes:

```sh
mvn -pl jxlatte-cli verify -Djxlatte.regenGoldens=true
```

### Commit messages (AI assistance)

If an AI agent authored or materially assisted the change, the commit message **must** end with an `Assisted-by` trailer that names the agent and the model used (similar to the Linux kernel provenance tag). Do not invent a model name; if the tool does not expose it, use `auto`.

```text
Assisted-by: AGENT_NAME:MODEL_VERSION
```

Example:

```text
Fix MathHelper edge case in ceilLog2

Assisted-by: Cursor:Composer
```

Humans remain responsible for the contribution; agents must not add `Signed-off-by`.

**Pure vibe coding is rejected.** Commits and pull requests produced by an agent without a human inspecting the changes beforehand will not be accepted. Review the diff yourself and stand behind what you submit.

### Before opening a PR

- Run `mvn verify` locally
- Match existing style (packages under `com.traneptora.jxlatte`, Java 8 APIs only)
- Include or update tests when behavior changes
- Do not bump version / `JXLatte.JXLATTE_VERSION` unless the change is a release
- If AI-assisted, include the `Assisted-by` trailer on each relevant commit
- Have a human review the diff before opening the PR (no unreviewed agent-only submissions)
