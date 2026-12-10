set +e
f(){ find . -name "$1.java" | head -1; }
echo "### IWM"; grep -v "^import" $(f InputWithModifiers) | head -80
echo "### IC"; grep -nE "KEY_(ESCAPE|RETURN|KP_ENTER|NUMPADENTER|RIGHT|LEFT|1|8|K) |MOUSE_BUTTON_LEFT" $(f InputConstants) | head -20
