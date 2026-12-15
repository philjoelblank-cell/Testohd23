set +e
f(){ find . -name "$1.java" | head -1; }
echo "### PIPE"; grep -n "END_SKY = \|SKY = \|SUNRISE_SUNSET = \|CELESTIAL = \|STARS = " -A9 $(f RenderPipelines) | grep -n "=\|Depth\|depth\|Blend\|withLocation" | head -40
echo "### LR"; grep -n "addSkyPass\|addMainPass\|addCloudsPass\|addParticlesPass\|addWeatherPass\|private void add.*Pass" $(f LevelRenderer) | head -20
echo "### LR2"; grep -n "this.addSkyPass\|this.addMainPass\|this.addCloudsPass" $(f LevelRenderer) | head
echo "### SR"; grep -n "public void render\|renderSunMoonAndStars\|renderSkyDisc\|renderEndSky\|createRenderPass" $(f SkyRenderer) | head -20
echo "### DEPTH"; grep -rn "reverse\|REVERSED\|depthFar\|clearDepth" $(f RenderTarget) | head -5
