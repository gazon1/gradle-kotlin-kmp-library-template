set working-directory := '../..'
set positional-arguments

[doc('Run JVM and example tests and check production coverage')]
jvm:
    python3 -m unittest scripts/test_setup_gradle_home.py scripts/test_gw.py
    gradle --no-configuration-cache -PciProfileLanes verifyJvmProfile verifyRegressions

[doc('Check Kotlin formatting with ktlint')]
lint: _ktlint

[doc('Format Kotlin sources with ktlint')]
format: (_ktlint '--format')

[private]
_ktlint *options:
    @command -v "${KTLINT:-ktlint}" >/dev/null || { echo 'ktlint is required. Run just setup with mise.' >&2; exit 127; }
    "${KTLINT:-ktlint}" "$@" '**/*.kt' '**/*.kts' '!**/build/**' '!**/generated/**' '!**/.gradle/**' \
        '!**/.kotlin/**' '!**/node_modules/**' '!docs/public/**'

[doc('Analyze Kotlin sources with Detekt')]
detekt:
    gradle :lib:detekt :examples:detekt :docs:detekt

[doc('Verify production coverage and generate reports')]
coverage:
    gradle koverVerify koverXmlReport koverHtmlReport
