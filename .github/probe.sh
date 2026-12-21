set +e
f(){ find . -name "$1.java" | head -1; }
echo "### TT"; grep -n "public " $(f TextureTarget) $(f RenderTarget)
echo "### SC"; grep -n "public " $(find . -name "SamplerCache.java") 
echo "### RS"; grep -n "SamplerCache\|getDynamicUniforms\|bindDefaultUniforms\|getGlobalSettings" $(f RenderSystem)
echo "### DU"; grep -n "writeTransform" -A6 $(f DynamicUniforms)
echo "### CE"; grep -n "createRenderPass\|copyTexture\|clearColor" -A3 $(f CommandEncoder)
echo "### GD"; grep -n "precompilePipeline\|createTexture(" $(f GpuDevice); grep -n "isValid" $(f CompiledRenderPipeline)
echo "### BUILD"; grep -n "public RenderPipeline.Builder" $(f RenderPipeline)
echo "### RP"; sed -n '/interface RenderPass/,$p' $(f RenderPass) | grep -n "void "
echo "### SR"; sed -n '/public void renderSunMoonAndStars/,/^    }/p' $(f SkyRenderer); grep -n "addSkyPass" -A60 $(f LevelRenderer) | sed -n '/private void addSkyPass/,/^[0-9]*-    }/p'
echo "### GL"; find . -path "*shaders/include*"; J=$(find ~/.gradle /home/runner/work -name "*client*.jar" | head -5); echo $J
for j in $J; do unzip -p $j assets/minecraft/shaders/include/dynamictransforms.glsl && break; done
for j in $J; do unzip -p $j assets/minecraft/shaders/include/projection.glsl && break; done
