package com.enchantcraft.enchants;

import org.bukkit.Material;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class CustomEnchant {

    private final String id;
    private final String displayName;
    private final TargetType targetType;
    private final String description;
    private final String trigger;
    private final double chance;
    private final int cooldown;
    private final int maxLevel;
    private final boolean activeSkill;
    private final List<String> actions;

    public CustomEnchant(
            String id,
            String displayName,
            String target,
            String description,
            String trigger,
            double chance,
            int cooldown,
            int maxLevel,
            boolean activeSkill,
            List<String> actions
    ) {
        this.id = id;
        this.displayName = displayName;
        this.targetType = TargetType.fromString(target);
        this.description = description;
        this.trigger = trigger != null ? trigger.toUpperCase(Locale.ROOT) : "PASSIVE";
        this.chance = chance;
        this.cooldown = cooldown;
        this.maxLevel = Math.max(1, maxLevel);
        this.activeSkill = activeSkill;
        this.actions = actions != null ? List.copyOf(actions) : Collections.emptyList();
    }

    public CustomEnchant(String id, String displayName, String target, String description, int maxLevel) {
        this(id, displayName, target, description, "PASSIVE", 1.0, 0, maxLevel, false, Collections.emptyList());
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public TargetType getTargetType() {
        return targetType;
    }

    public String getDescription() {
        return description;
    }

    public String getTrigger() {
        return trigger;
    }

    public double getChance() {
        return chance;
    }

    public int getCooldown() {
        return cooldown;
    }

    public int getMaxLevel() {
        return maxLevel;
    }

    public boolean isActiveSkill() {
        return activeSkill;
    }

    public List<String> getActions() {
        return actions;
    }

    public enum TargetType {
        SWORD("Kiếm"),
        AXE("Rìu"),
        MACE("Chùy"),
        AXE_MACE("Rìu / Chùy"),
        SWORD_AXE("Kiếm / Rìu"),
        BOW("Cung / Nỏ"),
        TRIDENT("Đinh Ba"),
        FISHING_ROD("Cần Câu"),
        WEAPON("Vũ Khí Cận Chiến"),
        WEAPON_BOW("Vũ Khí & Cung"),
        PICKAXE("Cúp"),
        SHOVEL("Xẻng"),
        HOE("Cuốc"),
        PICKAXE_SHOVEL("Cúp / Xẻng"),
        SWORD_PICKAXE("Kiếm / Cúp"),
        TOOL("Công Cụ Đào"),
        WEAPON_TOOL("Vũ Khí & Công Cụ"),
        HELMET("Mũ"),
        CHESTPLATE("Áo Giáp"),
        LEGGINGS("Quần Giáp"),
        BOOTS("Giày"),
        HELMET_CHESTPLATE("Mũ / Áo Giáp"),
        LEGGINGS_BOOTS("Quần / Giày"),
        ARMOR("Giáp"),
        ALL("Tất Cả Trang Bị");

        private final String label;

        TargetType(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }

        public static TargetType fromString(String raw) {
            if (raw == null || raw.isBlank()) return ALL;
            try {
                return TargetType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                return ALL;
            }
        }

        public boolean matches(Material mat) {
            if (mat == null || mat.isAir()) return false;
            String n = mat.name();

            boolean isSword = n.endsWith("_SWORD");
            boolean isAxe = n.endsWith("_AXE");
            boolean isMace = mat == Material.MACE;
            boolean isBow = mat == Material.BOW || mat == Material.CROSSBOW;
            boolean isTrident = mat == Material.TRIDENT;
            boolean isRod = mat == Material.FISHING_ROD;

            boolean isPickaxe = n.endsWith("_PICKAXE");
            boolean isShovel = n.endsWith("_SHOVEL");
            boolean isHoe = n.endsWith("_HOE");
            boolean isTool = isPickaxe || isShovel || isHoe || isAxe || mat == Material.SHEARS;

            boolean isHelmet = n.endsWith("_HELMET") || mat == Material.TURTLE_HELMET || mat == Material.CARVED_PUMPKIN;
            boolean isChestplate = n.endsWith("_CHESTPLATE") || mat == Material.ELYTRA;
            boolean isLeggings = n.endsWith("_LEGGINGS");
            boolean isBoots = n.endsWith("_BOOTS");
            boolean isArmor = isHelmet || isChestplate || isLeggings || isBoots;

            boolean isWeapon = isSword || isAxe || isMace || isTrident;

            return switch (this) {
                case SWORD -> isSword;
                case AXE -> isAxe;
                case MACE -> isMace;
                case AXE_MACE -> isAxe || isMace;
                case SWORD_AXE -> isSword || isAxe;
                case BOW -> isBow;
                case TRIDENT -> isTrident;
                case FISHING_ROD -> isRod;
                case WEAPON -> isWeapon;
                case WEAPON_BOW -> isWeapon || isBow;
                case PICKAXE -> isPickaxe;
                case SHOVEL -> isShovel;
                case HOE -> isHoe;
                case PICKAXE_SHOVEL -> isPickaxe || isShovel;
                case SWORD_PICKAXE -> isSword || isPickaxe;
                case TOOL -> isTool;
                case WEAPON_TOOL -> isWeapon || isTool;
                case HELMET -> isHelmet;
                case CHESTPLATE -> isChestplate;
                case LEGGINGS -> isLeggings;
                case BOOTS -> isBoots;
                case HELMET_CHESTPLATE -> isHelmet || isChestplate;
                case LEGGINGS_BOOTS -> isLeggings || isBoots;
                case ARMOR -> isArmor;
                case ALL -> isWeapon || isTool || isArmor || isBow || isRod || mat == Material.SHIELD;
            };
        }
    }
}
