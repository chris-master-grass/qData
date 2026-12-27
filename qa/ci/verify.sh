#!/usr/bin/env bash
set -euo pipefail
python3 -B qa/ci/test_scope.py
python3 -B qa/ci/test_migrations.py
sha256sum --check qa/ci/fixtures.sha256
python3 -B qa/release/test_signoff.py
python3 -B qa/release/test_project_data.py
mvn -B -DskipTests -Dmaven.test.skip=false -pl qdata-server,qdata-service-quality -am install
mvn -B -DskipTests -Dmaven.test.skip=false -f qdata-service-ai/pom.xml verify
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
curl --fail --silent --show-error --retry 3 -o "$tmp/junit.jar" https://repo.maven.apache.org/maven2/org/junit/platform/junit-platform-console-standalone/1.12.2/junit-platform-console-standalone-1.12.2.jar
echo "329bd10288875a74d04c9ca6b7c9889c265ddf87b21a9ea42a7f7392f391472a  $tmp/junit.jar" | sha256sum --check
python3 -B qa/ci/java.py "$tmp/junit.jar"
npm --prefix qdata-ui ci
npm --prefix qdata-ui run build:prod
npm --prefix qa/release/browser ci
qa/release/browser/node_modules/.bin/playwright install --with-deps chromium
node --test qa/*/*.test.mjs qa/release/panels.mjs
python3 -Bu qa/release/rehearse.py
python3 -Bu qa/release/live.py --browser
