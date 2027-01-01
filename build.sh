#!/usr/bin/env bash
# 배포할 파일을 dist/에 모은다. 실거래가 자료는 collector가 dist/data에 따로 넣는다.
set -euo pipefail
cd "$(dirname "$0")"
mvn -q -B install
rm -rf dist
mkdir dist
cp -r site/* dist/
cp web/target/js/engine.js dist/
