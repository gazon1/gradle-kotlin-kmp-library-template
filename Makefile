.DEFAULT_GOAL := help

KTLINT := ktlint
KOTLIN_SOURCES := '**/*.kt' '**/*.kts' '!**/build/**' '!**/generated/**' '!**/.gradle/**' \
                  '!**/.kotlin/**' '!**/node_modules/**' '!docs/public/**'

.PHONY: help setup build test android lint format detekt coverage apidocs docs api consumer \
        clean publish verify-jitpack workflows workflows-test workflows-check release-dry-run release-policy

help:
	@printf '%s\n' 'setup build test android lint format detekt coverage docs api consumer verify-jitpack' \
	  'workflows workflows-test workflows-check release-dry-run release-policy publish clean'

setup:
	mise install
	mise exec -- npm ci --ignore-scripts

build:
	./gradlew :lib:jvmJar :examples:assemble

test:
	./gradlew :lib:verifyJvmTestResults :examples:verifyTestResults koverVerify koverXmlReport koverHtmlReport

android:
	./gradlew :lib:assembleAndroidMain :lib:verifyTestAndroidHostTestResults

lint format:
	@command -v "$(KTLINT)" >/dev/null || { echo 'ktlint is required. Run make setup with mise.' >&2; exit 127; }
	$(KTLINT) $(if $(filter format,$@),--format) $(KOTLIN_SOURCES)

detekt:
	./gradlew :lib:detekt :examples:detekt :docs:detekt

coverage:
	./gradlew koverVerify koverXmlReport koverHtmlReport

docs apidocs:
	./gradlew :docs:dokkaGeneratePublicationHtml

api:
	./gradlew :lib:checkKotlinAbi

consumer:
	node scripts/check-consumer.mjs

verify-jitpack:
	node scripts/verify-jitpack.mjs

workflows:
	pkl eval --multiple-file-output-path .github/workflows .github/pkl/workflows.pkl

workflows-test:
	pkl test .github/pkl/tests/*.pkl
	node --test .github/scripts/*.test.mjs

workflows-check: workflows-test
	sh .github/scripts/check-workflows.sh
	actionlint .github/workflows/*.yml
	yamllint -c .github/yamllint.yml .github/workflows/*.yml .github/pkl/actions.lock.yml jitpack.yml

release-policy:
	npm ci --ignore-scripts
	npm test

release-dry-run:
	npm ci --ignore-scripts
	npm run release:dry-run

publish:
	./gradlew :lib:publishToMavenLocal

clean:
	./gradlew clean
