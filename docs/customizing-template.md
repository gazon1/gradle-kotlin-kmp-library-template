# Customize a new library

After creating a repository from this template, update the sample coordinates and names in
`gradle.properties`, the `lib/` source packages, and the module build files. Select the library
profile by running `just config jvm` or `just config android-jvm`; `gradle/library-profile.txt`
is generated and should not be edited by hand. See the [configuration guide](configuration.md)
for the Pkl workspace, domain ownership, validation and authoring examples.

Run `just config-check`, `just workflows-check`, and the build and consumer checks listed in the
README after customizing the template. Keep dependencies in the Gradle version catalog, tool
versions in Mise, and secrets in the consuming repository's secret store.
