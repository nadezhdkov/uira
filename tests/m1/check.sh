#!/bin/sh
# Validates the shape of the M1 acceptance corpus. It does not compile anything: the compiler that runs it arrives with M1.
#   ok/<case>/       *.uira, expected.out; optional expected.exit (default 0) and expected.stderr (a fragment stderr must contain)
#   bad/<case>/      *.uira, expect: one `CODE file:line` per line; the compiler must print exactly these errors
# Every .uira starts with a `// case:` line (ok) or is covered by `expect` (bad); every code is defined in docs/language/error-codes.md.
here=$(cd "$(dirname "$0")" && pwd)
cd "${1:-$here}" || exit 2
codes=$here/../../docs/language/error-codes.md
fail=0
err() { echo "corpus: $*"; fail=1; }

for d in ok/*/; do
    n=$(basename "$d")
    [ -n "$(find "$d" -name '*.uira')" ] || err "ok/$n has no .uira file"
    [ -f "$d/expected.out" ] || err "ok/$n has no expected.out"
    for f in $(find "$d" -name '*.uira'); do
        head -1 "$f" | grep -q '^package \|^// case:' || err "$f must start with '// case:' or 'package'"
    done
    grep -rq '^// case: ' "$d" || err "ok/$n has no '// case:' line"
    if [ -f "$d/expected.exit" ]; then grep -qx '[0-9]\+' "$d/expected.exit" || err "ok/$n/expected.exit is not a number"; fi
    if [ -f "$d/expected.stderr" ] && [ ! -f "$d/expected.exit" ]; then err "ok/$n has expected.stderr but no expected.exit"; fi
done

for d in bad/*/; do
    n=$(basename "$d")
    [ -f "$d/expect" ] || { err "bad/$n has no expect"; continue; }
    while read -r code where; do
        [ -n "$code" ] || continue
        grep -q "^| $code |" "$codes" || err "bad/$n expects $code, which is not in $codes"
        file=${where%%:*}
        [ -f "$d/$file" ] || err "bad/$n expects an error in $file, which does not exist"
        case "$where" in *:[0-9]*) ;; *) err "bad/$n: '$where' is not file:line" ;; esac
    done < "$d/expect"
done

echo "corpus: $(ls -d ok/*/ | wc -l) programs that run, $(ls -d bad/*/ | wc -l) programs that must be rejected"
[ $fail -eq 0 ] && echo "corpus: well formed"
exit $fail
