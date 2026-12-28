# Configuration architecture

For first-run project setup, see the [template customization guide](customizing-template.md).

The repository's Pkl workspace lives in `config/`. `config/PklProject` is its single
project descriptor and pins evaluator settings. Configuration is divided by owner:

| Domain | Canonical source | Output or consumer |
| --- | --- | --- |
| Environment contract | `config/env/Environment.pkl` | Shared types and explicitly passed inputs imported by library configuration |
| Library template | `config/library/Library.pkl` and `config/tools/ProfileOutput.pkl` | `gradle/library-profile.txt`, read by Gradle settings and verification tasks |
| CI workflows | `config/workflows/*.pkl` and `actions.lock.yml` | Generated `.github/workflows/*.yml`; GitHub consumes the YAML |
| Dependency versions | `gradle/libs.versions.toml` | Gradle version catalog; intentionally native and authoritative |
| Tool versions | `mise.toml` and `mise.lock` | Mise; intentionally native and authoritative |
| Gradle runtime and project defaults | Wrapper properties and `gradle.properties` | Gradle; intentionally native because Gradle consumes these interfaces directly |
| Compiler, API, publication and quality policy | `build-logic/`, module build scripts, `detekt.yml`, `.editorconfig` | Gradle and quality tools; intentionally native executable policy |
| Android SDK packages | Version catalog, read by `.just/gradle/mod.just` | Android CLI; command derives package versions from the catalog |
| Release behavior | `release.config.mjs`, `scripts/`, `package.json`, and release workflow source | Node and GitHub Actions; intentionally native executable/tool contracts |
| Local Android SDK path | `ANDROID_HOME` / `ANDROID_SDK_ROOT` consumed by Just | Machine-local input; never checked into Pkl or generated files |
| Local command names | `justfile` and `.just/` | Just; intentionally native and authoritative |

## Domains and imports

`env` contains reusable input types and contracts. `library` imports those types and owns
settings specific to this reusable library template. The dependency direction is from a
configuration domain to shared environment types; shared types must not import a domain.
Workflow modules are a separate domain because their output and consumer are GitHub Actions.
They use the repository's existing Pkl CLI and `just workflows` commands.

Add domain modules beside the existing domain directories. Give each entry point a clear
name, keep schema and values together, and import only shared contracts or narrower domains.
Modules may read only inputs declared by their owner. `library` declares one public input,
`LIBRARY_PROFILE`; all other process variables and system properties are absent from its
contract. Keep generated files outside authoritative Pkl source folders.

## Add a typed value

The library profile is the complete small example. `Environment.LibraryProfile` restricts
the allowed values to `jvm` and `android-jvm`. `Environment.Inputs.libraryProfile` supplies
the default and accepts the explicitly passed `LIBRARY_PROFILE` input. `Library.pkl`
consumes that typed value, and `ProfileOutput.pkl` renders the native text file Gradle reads.
The external Kotlin codegen plugin remains gated because its generated public classes fail
this template's strict Kotlin explicit API mode; see the [plugin readiness record](pkl-plugin-readiness.md).

To add a value, define its type and default in `Environment.Inputs` when it is reusable,
or in `Library.pkl` when it belongs only to this template. Then consume it in that domain's
entry point and update the domain's generated/native output only when there is a concrete
consumer. Pkl reports an error naming the field if an explicit override does not satisfy
its declared type.

```pkl
class Inputs {
  local profileInput = read?("env:LIBRARY_PROFILE") ?? ""
  libraryProfile: LibraryProfile = if (profileInput.isEmpty) "jvm" else profileInput as LibraryProfile
}
```

Generate the default or an explicit profile with the pinned toolchain:

```sh
just config
just config android-jvm
just config-check
just workflows
just workflows-check
```

`just config-check` checks the checked-in default, proves an undeclared process environment
variable has no effect, verifies the explicit override and rejects invalid profile fixtures. The
workflow drift check regenerates to a temporary directory and compares the generated YAML.
Gradle's catalog, workflow YAML and other native interfaces remain generated or authoritative
according to the table above; this workspace does not add runtime Pkl loading to library code.

## Overrides and secrets

Overrides use the named `LIBRARY_PROFILE` input passed by `just config android-jvm`. That command
passes the value to Pkl explicitly and writes the validated result to
`gradle/library-profile.txt`, which Gradle settings and verification tasks read. There is no
implicit access to other process variables or system properties. A Gradle task that later needs
another Pkl value should declare that public value as a provider-backed input; it must not
forward the full environment. Invalid profile values fail Pkl evaluation.

Never commit credentials, tokens, private keys or machine-specific paths to Pkl sources or
generated artifacts. Pkl configuration in this repository describes public template settings;
secret names belong in CI or consumer documentation only, and secret values stay in the
consumer's secret store.

Downstream template users can add a separate domain under `config/` and make it import shared
environment contracts. It should not edit unrelated domains. Add its entry point to the local
validation command and to CI drift checks when it owns generated output.
