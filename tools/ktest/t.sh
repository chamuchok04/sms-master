#!/bin/bash
# Runs the pure-Kotlin unit tests (core/ + src/test) with the Kotlin compiler that ships inside Gradle,
# using a tiny JUnit stand-in (shim/). For when the Android build tools aren't installed.
HERE="$(cd "$(dirname "$0")" && pwd)"; S="$HERE/../../src"; L=/opt/gradle-8.14.9/lib; OUT=$(mktemp -d)
bash "$HERE/kc.sh" -nowarn -d "$OUT" "$S"/main/kotlin/acm/core/*.kt "$S"/test/kotlin/*.kt "$HERE"/shim/*.kt 2>&1 | grep -v JAVA_TOOL
CLS=$(cd "$OUT" && ls *Test.class | sed 's/.class//' | tr '\n' ' ')
java -cp "$OUT:$L/kotlin-stdlib-2.0.21.jar" RunKt $CLS 2>&1 | grep -v JAVA_TOOL
rm -rf "$OUT"
