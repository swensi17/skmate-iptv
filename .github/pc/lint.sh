#!/bin/bash
# lint.sh [files...]: checks files changed against origin/main (or the given ones)
cd /c/Users/swensi/Projects/skmate/b-android || exit 9
T=~/Tools/lint; rc=0
if [ $# -gt 0 ]; then F="$*"; else F=$( (git diff --name-only --diff-filter=d origin/main; git ls-files -o --exclude-standard) | grep '^app/.*\.kt$' | sort -u); fi
if [ -n "$F" ]; then
  java -Xmx512m -jar $T/ktlint --baseline=config/lint/ktlint-baseline.xml $F 2>&1 | grep -vE 'INFO|WARN|Summary' | grep -E '\.kt:' && { echo "ktlint: bad"; rc=1; }
  java -Xmx700m -jar $T/detekt.jar --input "$(echo $F | tr ' ' ',')" --baseline config/lint/detekt-baseline.xml --build-upon-default-config 2>&1 | grep -E '\.kt:' && { echo "detekt: bad"; rc=1; }
fi
export PYTHONUTF8=1
python tools/i18n/check_hardcoded_strings.py verify --bootstrap | tail -5 || rc=1; [ ${PIPESTATUS[0]} = 0 ] || rc=1
python tools/i18n/check_text_overflow.py | tail -5; [ ${PIPESTATUS[0]} = 0 ] || rc=1
python tools/i18n/check_number_locale.py | tail -5; [ ${PIPESTATUS[0]} = 0 ] || rc=1
cd engine
for s in "validate_strings.py --report text" "check_text_overflow.py" "check_number_locale.py" "check_hardcoded_strings.py verify --bootstrap"; do python tools/i18n/$s > /tmp/o.txt 2>&1 || { tail -15 /tmp/o.txt; echo "engine $s: bad"; rc=1; }; done
echo "lint rc=$rc"; exit $rc
