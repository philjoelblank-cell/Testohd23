set +e
show() { f=$(find . -path "*$1" | head -1); echo "### $1 -> $f"; [ -n "$f" ] && { shift; for p in "$@"; do grep -n "$p" "$f" | head -40; done; }; }
f=$(find . -name WeatherEffectRenderer.java | head -1); echo "### WEATHER $f"; cat "$f" | head -400
f=$(find . -path "*texture/DynamicTexture.java" | head -1); echo "### DYN $f"; cat "$f"
f=$(find . -path "*texture/AbstractTexture.java" | head -1); echo "### ABS $f"; cat "$f"
f=$(find . -path "*texture/TextureManager.java" | head -1); echo "### TM $f"; grep -n "public\|void reload\|ReloadableTexture" "$f" | head -60
f=$(find . -name SkyRenderer.java | head -1); echo "### SKY $f"; grep -n "Flash\|flash\|rain\|Rain\|public void\|void render" "$f" | head -60
f=$(find . -name ClientLevel.java | head -1); echo "### CL $f"; grep -n "Flash\|flash\|getSkyColor\|getRainLevel\|getThunderLevel" "$f" | head -30
f=$(find . -name Level.java | grep 'world/level/Level.java' | head -1); echo "### LV $f"; grep -n "getRainLevel\|getThunderLevel\|isRaining\|isThundering\|precipitationAt\|getPrecipitation" "$f" | head
f=$(find . -path "*biome/Biome.java" | head -1); echo "### BIO $f"; grep -n "Precipitation\|coldEnoughToSnow\|warmEnoughToRain" "$f" | head -20
f=$(find . -name SamplerCache.java | head -1); echo "### SC $f"; grep -n "public" "$f" | head -20
f=$(find . -name RenderTypes.java | head -1); echo "### RT $f"; grep -n -i "weather" -A12 "$f" | head -60
f=$(find . -name LevelRenderer.java | head -1); echo "### LR $f"; grep -n -i "weather" "$f" | head -30
