package fixture

@RequiresOptIn
internal annotation class BeforeProfile

@RequiresOptIn
internal annotation class AfterProfile

@BeforeProfile
@AfterProfile
internal fun requiresBothCompilerArguments() = Unit

internal fun useCompilerArguments() = requiresBothCompilerArguments()
