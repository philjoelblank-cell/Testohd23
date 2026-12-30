set +e
echo "### SharedConstants"; f=$(find . -name SharedConstants.java | head -1); grep -n 'RESOURCE_PACK_FORMAT\|DATA_PACK_FORMAT\|PackFormat\|WORLD_VERSION\|VERSION_STRING' "$f" | head -12
echo "### PackFormat users"; grep -rn 'class PackFormat\|record PackFormat' --include=*.java . | head -3
cd ..
for j in $(find ~/.gradle .gradle -name '*.jar' 2>/dev/null | grep -i 'minecraft' | grep -v sources); do
  if unzip -l "$j" 2>/dev/null | grep -q ' version.json'; then echo "JAR $j"; unzip -p "$j" version.json | tr -d '\n ' | cut -c1-600; echo; break; fi
done
