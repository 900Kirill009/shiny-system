#!/bin/sh
# Восстанавливает зафиксированную копию OpenAPI-спеки LMS из upstream.
#
# Сам файл спеки (106 КБ, сторонний текст) в репозиторий не вложен:
# он скачивается по пину из spec/SOURCE.md и проверяется по SHA-256.
# Без него не проходит SpecContractTest.
#
#   sh spec/fetch_spec.sh
set -eu

REPO=cu-devs-collective/open-cu-services-openapi
COMMIT=081bf92f4d904901fd6b83dec53248747f2d70a8
SHA=f61b962cfae9dce7135cf9c1fbcbd75a9b79d5dc160f1948c622eb5f23d6d34f
URL="https://raw.githubusercontent.com/$REPO/$COMMIT/spec/lmsapi/lmsapi.re.openapi.yaml"

DIR=$(dirname "$0")
OUT="$DIR/lmsapi.re.openapi.yaml"

curl -fsSL "$URL" -o "$OUT"
echo "$SHA  $OUT" | sha256sum -c -
