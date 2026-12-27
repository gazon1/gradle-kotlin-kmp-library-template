.DEFAULT_GOAL := help

KOTLIN_SOURCES := '**/*.kt' '**/*.kts' '!**/build/**' '!**/node_modules/**' '!**/public/**'

.PHONY: help setup build test android lint format detekt coverage apidocs docs api consumer \
        clean publish workflows workflows-test workflows-check release-dry-run release-policy

help:
	@printf '%s\n' 'setup build test android lint format detekt coverage docs api consumer' \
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

lint:
	ktlint $(KOTLIN_SOURCES)

format:
	ktlint --format $(KOTLIN_SOURCES)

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

workflows:
	pkl eval --multiple-file-output-path .github/workflows .github/pkl/workflows.pkl

workflows-test:
	pkl test .github/pkl/tests/*.pkl
	node --test .github/scripts/ci-gate.test.mjs

workflows-check: workflows-test
	sh .github/scripts/check-workflows.sh
	actionlint .github/workflows/*.yml
	yamllint -c .github/yamllint.yml .github/workflows/*.yml .github/pkl/actions.lock.yml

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
