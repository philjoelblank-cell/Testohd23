set +e
f(){ find . -name "$1.java" | head -1; }
echo "### POSESTACK"; grep -n "public void [a-zA-Z]*(" $(f PoseStack) | head -40
echo "### NAMETAG"; grep -rn "orientation" $(f EntityRenderer) | head -5
