package de.testo.packmixer;

import java.util.LinkedHashMap;
import java.util.Map;

/** Diamond-only armor packs also dress netherite armor; packs with their own netherite armor stay as they are. */
public class ArmorFallbackCheck {
    static void require(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] args) throws Exception {
        Map<String, byte[]> onlyDiamond = new LinkedHashMap<>();
        for (String p : new String[]{"textures/item/diamond_helmet.png", "textures/item/diamond_chestplate.png",
                "textures/item/diamond_leggings.png", "textures/item/diamond_boots.png",
                "textures/entity/equipment/humanoid/diamond.png", "textures/entity/equipment/humanoid_leggings/diamond.png"})
            onlyDiamond.put(p, p.getBytes());
        onlyDiamond.put("textures/item/diamond_chestplate.png.mcmeta", "{\"animation\":{}}".getBytes());
        var out = DefaultCategories.netheriteFromDiamond(onlyDiamond);
        for (String p : new String[]{"textures/item/netherite_helmet.png", "textures/item/netherite_chestplate.png",
                "textures/item/netherite_leggings.png", "textures/item/netherite_boots.png",
                "textures/entity/equipment/humanoid/netherite.png", "textures/entity/equipment/humanoid_leggings/netherite.png"})
            require(out.containsKey(p) && new String(out.get(p)).equals(p.replace("netherite", "diamond")), "netherite gets diamond: " + p);
        require(out.containsKey("textures/item/netherite_chestplate.png.mcmeta"), "animation comes along");
        require(out.size() == onlyDiamond.size() * 2, "nothing else: " + out.size());

        Map<String, byte[]> own = new LinkedHashMap<>(onlyDiamond);
        own.put("textures/entity/equipment/humanoid/netherite.png", new byte[]{1});
        require(DefaultCategories.netheriteFromDiamond(own).equals(own), "own netherite stays");
        require(DefaultCategories.netheriteFromDiamond(new LinkedHashMap<>()).isEmpty(), "no armor: nothing");
        System.out.println("ARMOR PASS diamond-only pack dresses netherite, own netherite stays");
    }
}
