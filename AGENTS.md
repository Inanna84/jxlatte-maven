# AGENTS.md

Pure-Java JPEG XL decoder (WIP). Parent `com.traneptora:jxlatte:0.1.0-SNAPSHOT` (pom). Modules: `jxlatte-lib` (decoder), `jxlatte-cli` (CLI + PNG/PFM). Zero runtime deps. MIT.

## Toolchain

- **Java 21** required: `pom.xml` `java-release.version`, `jitpack.yml` openjdk21.
- Build with **Maven** multimodule. Maven ≥ 3.3 (enforcer). Compiler `-Xlint`.
- CI (`.github/workflows/ci.yml`): `mvn -B verify` on Temurin matrix `java: [8, 25]` × Maven `3.9.3`/`3.9.16`. That matrix **conflicts** with the Java 21 release requirement (JDK 8 cannot compile `--release 21`); treat **21** as the local/dev truth.

```sh
mvn clean package   # lib + shaded CLI uber-JAR
mvn clean install   # also install both modules locally
mvn test            # JUnit 5 both modules
mvn -pl jxlatte-lib test
mvn -pl jxlatte-cli test
```

Jitpack: `mvn clean install -DskipTests`.

## Layout / entrypoints

- `jxlatte-lib/.../com/traneptora/jxlatte/` — `JXLDecoder` → `JXLImage`; packages `bundle`, `color`, `entropy`, `frame`, bitstream `io`, `util`
- `jxlatte-cli/` — `JXLatte` (main), `io.PNGWriter`, `io.PFMWriter`
- ICC (CLI classpath root): `jxlatte-cli/src/main/resources/{bt2020-d65-pq,bt709-d65-srgb}.icc.zz` via `PNGWriter.class.getResourceAsStream("/….icc.zz")`
- CLI uber-jar via `maven-shade-plugin` (embeds `jxlatte-lib`)

## Tests

- **jxlatte-lib** `JXLDecoderSamplesTest` — decode all classpath `/samples/*.jxl` (dims/channels). Resources: `jxlatte-lib/src/test/resources/samples/` (mirror of root `samples/`).
- **jxlatte-cli** `PNGWriterGoldenTest` — decode subset → PNG (HDR → 16-bit, like `--png-hdr=auto`) → byte-compare `jxlatte-cli/src/test/resources/golden/*.png`. Samples under `jxlatte-cli/src/test/resources/samples/` (subset; excludes `ants*.jxl`).
- Sample trees and parameterized lists are **manual**, not copied by the build. Adding a sample: update root `samples/`, the relevant `src/test/resources/samples/`, and the `Stream` in the test class(es); for golden coverage also regen PNGs.
- Regen goldens after intentional `PNGWriter` / encode-knob changes:

```sh
mvn -pl jxlatte-cli test -Djxlatte.regenGoldens=true
```

## Verify

```sh
mvn test
# optional CLI smoke:
java -jar jxlatte-cli/target/jxlatte-cli-0.1.0-SNAPSHOT.jar samples/art.jxl /tmp/out.png
```

`samples/*.jxl` covers modular/VarDCT/HDR/tiled/etc. Root `/*.png` and `/*.jxl` are gitignored (local outputs).

## Versioning

Bump together when releasing: root `pom.xml` / module versions, and `JXLatte.JXLATTE_VERSION`.
