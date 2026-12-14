set +e
f(){ find . -name "$1.java" | head -1; }
echo "### SS"; grep -n "(\"" $(f SoundSource) | head -14
echo "### ATSI"; grep -n "protected\|public" $(f AbstractTickableSoundInstance) | head
echo "### ASI"; grep -n "protected [a-zA-Z.]* [a-z]*;\|protected [a-zA-Z.]* [a-z]* =\|protected AbstractSoundInstance(" $(f AbstractSoundInstance) | head -20
echo "### PAUSE"; grep -rn "pauseAllExcept" --include=Minecraft.java . | head -3
echo "### MM"; grep -n "public void stopPlaying" $(f MusicManager)
