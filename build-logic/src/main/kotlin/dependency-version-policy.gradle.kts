plugins {
    base
}

private val verifyDependencyVersionPolicy =
    tasks.register<VerifyDependencyVersionPolicy>(
        "verifyDependencyVersionPolicy",
    ) {
        group = "verification"
        description =
            "Checks ownership of dependency and plugin versions in the root Version Catalog."
        repository.set(layout.projectDirectory)
        buildFiles.from(
            layout.projectDirectory.asFileTree.matching {
                include(
                    "**/*.gradle",
                    "**/*.gradle.kts",
                    "**/gradle.properties",
                    "**/*.versions.toml",
                )
                exclude("**/.git/**", "**/.gradle/**", "**/.kotlin/**", "**/build/**")
            },
        )
    }

tasks.named("check") {
    dependsOn(verifyDependencyVersionPolicy)
}
