set +e
grep -rn "preferredGraphicsBackend" --include=*.java . | head -5
f=$(grep -rln "enum PreferredGraphicsBackend\|enum GraphicsBackend" --include=*.java . | head -2); echo "$f"; for x in $f; do grep -n "(\"" $x | head -8; done
