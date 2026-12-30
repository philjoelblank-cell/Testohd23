set +e
grep -rln 'max_format' --include=*.java . | head -5
for f in $(grep -rln 'max_format' --include=*.java . | head -3); do echo "### $f"; grep -n 'max_format\|min_format\|Integer.MAX_VALUE\|lastMinor\|minorRange\|PackFormat.of\|static PackFormat\|IntRange\|InclusiveRange' $f | head -30; done
f=$(find . -name PackFormat.java | head -1); echo "### $f"; sed -n 1,80p $f
