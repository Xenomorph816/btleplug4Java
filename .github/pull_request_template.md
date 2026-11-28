## Description

<!-- Provide a clear and concise description of the changes proposed in this pull request. -->
<!-- Explain *why* the change is necessary and *what* was modified or added. -->

Fixes # <!-- Issue number if applicable, e.g. Fixes #123 -->

## Type of Change

<!-- Mark the appropriate box with an [x] -->

- [ ] **Bug fix** (non-breaking change that fixes an issue)
- [ ] **New feature** (non-breaking change that adds functionality)
- [ ] **Breaking change** (fix or feature that would cause existing functionality to not work as expected)
- [ ] **Refactoring / Performance** (code restructuring or optimization without API changes)
- [ ] **Documentation** (updates to README, Javadoc, guides, or comments)
- [ ] **CI / Build system** (Gradle, Cargo, GitHub Actions, dependency updates)

## Components Modified

- [ ] Java Layer (`src/main/java/org/btleplug4Java/`)
- [ ] Rust FFI Layer (`rust-ffi/`)
- [ ] Precompiled Native Binaries (`src/main/resources/<os>-<arch>/`)
- [ ] Unit / Integration Tests (`src/test/java/`, `rust-ffi/tests/`)
- [ ] Build Configuration (`build.gradle`, `Cargo.toml`, etc.)
- [ ] Documentation / Examples

## Testing & Verification

<!-- Describe how you verified your changes. -->
<!-- Detail testing performed, including BLE hardware and operating systems tested. -->

### Operating Systems Tested
- [ ] Windows (x86-64)
- [ ] macOS Apple Silicon (`darwin-aarch64`)
- [ ] macOS Intel (`darwin-x86-64`)
- [ ] Linux x86-64 (`linux-x86-64`)
- [ ] Linux ARM (`linux-aarch64`)

### Hardware Details
- **Bluetooth Controller / Host Adapter:** <!-- e.g. Intel AX210, Broadcom, etc. -->
- **Target BLE Device(s):** <!-- e.g. Polar H10, nRF52 Development Kit, custom sensor, etc. -->

### Test Suite Execution
- [ ] `./gradlew test` passes locally.
- [ ] (If modifying Rust) `cargo test` passes in `rust-ffi/`.
- [ ] (If modifying Rust) `cargo fmt --check` passes without errors.
- [ ] (If modifying Rust) `cargo clippy --all-targets -- -D warnings` runs cleanly.
- [ ] (If updating precompiled binaries) `./gradlew copyNativeLib` was run for the target platform.

## AI Assistance Disclosure

<!-- In accordance with the repository's Contributing guidelines: -->
<!-- "If AI was used to assist in the creation of the code beyond basic code completion please list the provider, model, and version used." -->

- [ ] No AI assistance was used beyond standard code completion.
- [ ] AI was used to assist in authoring this code:
  - **Provider / Tool:** <!-- e.g. Google DeepMind / Antigravity, OpenAI / ChatGPT, Anthropic / Claude, etc. -->
  - **Model & Version:** <!-- e.g. Gemini 2.5 Flash, Claude 3.5 Sonnet, etc. -->
  - **Scope of Assistance:** <!-- Briefly describe which parts were AI-assisted -->

## Checklist

- [ ] My code conforms to the code style and formatting standards of this project.
- [ ] I have reviewed the [Code of Conduct](https://github.com/xenomorph816/btleplug4java/blob/main/CODE_OF_CONDUCT.md).
- [ ] I have performed a self-review of my code.
- [ ] I have commented my code, particularly in complex or safety-critical sections (e.g. FFI / JNA bindings, Tokio async bridges, native memory management).
- [ ] I have added or updated tests covering my changes.
- [ ] I have updated the documentation / Javadocs where appropriate.
- [ ] My changes produce no new compiler warnings or Clippy warnings.
