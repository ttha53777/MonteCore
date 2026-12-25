#!/usr/bin/env bash
# Unzips the command-line tool, as a user would, and checks that it prints the report in the README.
# Usage: ./gradlew :cli:distZip && cli/test-zip.sh
set -euo pipefail
cd "$(dirname "$0")/.."

temp=$(mktemp -d)
trap 'rm -rf "$temp"' EXIT
version=$(sed -n 's/^version = "\(.*\)"$/\1/p' cli/build.gradle.kts)
zip=cli/build/distributions/montecore-$version.zip
if [[ "${OS:-}" == Windows_NT ]]; then
  command=bin/montecore.bat
  powershell -NoProfile -Command \
    "Expand-Archive -LiteralPath '$(cygpath -w "$zip")' -DestinationPath '$(cygpath -w "$temp")'"
else
  command=bin/montecore
  unzip -q "$zip" -d "$temp"
fi

# Windows may print ± in another encoding, so only ASCII is compared.
ascii() {
  LC_ALL=C tr -cd '\12\40-\176'
}
sed -n '/^Portfolio on/,/^```/p' README.md | sed '/^```/d' | ascii > "$temp/expected"

cd "$temp/montecore-$version"
test -s LICENSE
"$command" risk examples/portfolio.json --prices examples/prices.csv | ascii > "$temp/actual"
diff "$temp/expected" "$temp/actual"
[[ "$("$command" --version | ascii)" == "montecore $version" ]]
echo "montecore-$version.zip works"
