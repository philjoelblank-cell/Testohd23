set +e
echo "### ET"; grep -rn "END_CRYSTAL\s*=" --include=*.java . | head -5
