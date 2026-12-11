package com.enchantcraft.gui;

import com.enchantcraft.managers.ForbiddenManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.File;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class DoDenGuiManager implements Listener {

    private final JavaPlugin plugin;
    private final ForbiddenManager forbiddenManager;
    private final NamespacedKey customEnchantsKey;

    private FileConfiguration doDenConfig;
    private FileConfiguration enchantsConfig;

    private static final int INPUT_SLOT = 11;
    private static final int SPIN_SLOT = 13;
    private static final int OUTPUT_SLOT = 15;

    private final Set<UUID> spinningPlayers = new HashSet<>();

    // Bể toàn bộ trang bị trong game chia 3 nhóm
    private static final List<Material> COMMON_GEAR = List.of(
            Material.LEATHER_HELMET, Material.LEATHER_CHESTPLATE, Material.LEATHER_LEGGINGS, Material.LEATHER_BOOTS,
            Material.WOODEN_SWORD, Material.WOODEN_AXE, Material.WOODEN_PICKAXE, Material.WOODEN_SHOVEL, Material.WOODEN_HOE,
            Material.STONE_SWORD, Material.STONE_AXE, Material.STONE_PICKAXE, Material.STONE_SHOVEL, Material.STONE_HOE,
            Material.GOLDEN_HELMET, Material.GOLDEN_CHESTPLATE, Material.GOLDEN_LEGGINGS, Material.GOLDEN_BOOTS,
            Material.GOLDEN_SWORD, Material.GOLDEN_AXE, Material.GOLDEN_PICKAXE, Material.GOLDEN_SHOVEL,
            Material.CHAINMAIL_HELMET, Material.CHAINMAIL_CHESTPLATE, Material.CHAINMAIL_LEGGINGS, Material.CHAINMAIL_BOOTS,
            Material.IRON_HELMET, Material.IRON_CHESTPLATE, Material.IRON_LEGGINGS, Material.IRON_BOOTS,
            Material.IRON_SWORD, Material.IRON_AXE, Material.IRON_PICKAXE, Material.IRON_SHOVEL, Material.IRON_HOE
    );

    private static final List<Material> HIGH_GEAR = List.of(
            Material.DIAMOND_HELMET, Material.DIAMOND_CHESTPLATE, Material.DIAMOND_LEGGINGS, Material.DIAMOND_BOOTS,
            Material.DIAMOND_SWORD, Material.DIAMOND_AXE, Material.DIAMOND_PICKAXE, Material.DIAMOND_SHOVEL, Material.DIAMOND_HOE,
            Material.NETHERITE_HELMET, Material.NETHERITE_CHESTPLATE, Material.NETHERITE_LEGGINGS, Material.NETHERITE_BOOTS,
            Material.NETHERITE_SWORD, Material.NETHERITE_AXE, Material.NETHERITE_PICKAXE, Material.NETHERITE_SHOVEL, Material.NETHERITE_HOE
    );

    private static final List<Material> SPECIAL_GEAR = List.of(
            Material.TRIDENT,
            Material.MACE,
            Material.ELYTRA,
            Material.SHIELD,
            Material.BOW,
            Material.CROSSBOW,
            Material.TURTLE_HELMET
    );

    public DoDenGuiManager(JavaPlugin plugin, ForbiddenManager forbiddenManager) {
        this.plugin = plugin;
        this.forbiddenManager = forbiddenManager;
        this.customEnchantsKey = new NamespacedKey(plugin, "custom_enchants");
        reloadConfigs();
    }

    public void reloadConfigs() {
        File doDenFile = new File(plugin.getDataFolder(), "doden.yml");
        if (!doDenFile.exists()) {
            plugin.saveResource("doden.yml", false);
        }
        this.doDenConfig = YamlConfiguration.loadConfiguration(doDenFile);

        File enchFile = new File(plugin.getDataFolder(), "enchants.yml");
        if (!enchFile.exists()) {
            plugin.saveResource("enchants.yml", false);
        }
        this.enchantsConfig = YamlConfiguration.loadConfiguration(enchFile);
    }

    // Tự động bắt lệnh /ce doden và /doden mà không cần sửa file lệnh cũ
    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        String msg = event.getMessage().trim().toLowerCase(Locale.ROOT);
        if (msg.equals("/ce doden") || msg.equals("/enchantcraft:ce doden")
                || msg.equals("/doden") || msg.equals("/enchantcraft:doden")) {
            event.setCancelled(true);
            openDoDenGui(event.getPlayer());
        }
    }

    public static boolean isAnyEquipment(Material mat) {
        if (mat == null || mat.isAir()) return false;
        String name = mat.name();
        return name.endsWith("_HELMET") || name.endsWith("_CHESTPLATE")
                || name.endsWith("_LEGGINGS") || name.endsWith("_BOOTS")
                || name.endsWith("_SWORD") || name.endsWith("_AXE")
                || name.endsWith("_PICKAXE") || name.endsWith("_SHOVEL")
                || name.endsWith("_HOE") || mat == Material.TRIDENT
                || mat == Material.MACE || mat == Material.ELYTRA
                || mat == Material.SHIELD || mat == Material.BOW
                || mat == Material.CROSSBOW || mat == Material.FISHING_ROD
                || mat == Material.SHEARS || mat == Material.FLINT_AND_STEEL
                || mat == Material.TURTLE_HELMET || mat == Material.BRUSH;
    }

    public void openDoDenGui(Player player) {
        String rawTitle = doDenConfig.getString("doden.gui_title", "&4&lSÒNG BẠC ĐỎ ĐEN");
        Component title = LegacyComponentSerializer.legacyAmpersand().deserialize(rawTitle);
        Inventory inv = Bukkit.createInventory(new DoDenHolder(), 27, title);

        ItemStack glass = createGuiItem(Material.BLACK_STAINED_GLASS_PANE, Component.text(" "), List.of());
        ItemStack redGlass = createGuiItem(Material.RED_STAINED_GLASS_PANE, Component.text("♦ ĐỎ ĐEN ♦", NamedTextColor.RED), List.of());

        for (int i = 0; i < 27; i++) {
            inv.setItem(i, (i % 2 == 0) ? redGlass : glass);
        }

        inv.setItem(INPUT_SLOT, null);

        inv.setItem(SPIN_SLOT, createGuiItem(
                Material.NETHER_STAR,
                Component.text("🎲 QUAY ĐỎ ĐEN NGAY!", NamedTextColor.GOLD, TextDecoration.BOLD),
                List.of(
                        Component.text("Đặt 1 trang bị bất kỳ vào ô bên trái", NamedTextColor.GRAY),
                        Component.text("(Giày da, kiếm gỗ, đinh ba, giáp...)", NamedTextColor.YELLOW),
                        Component.text("Để đổi ngẫu nhiên trang bị hoặc Sách Hiếm!", NamedTextColor.AQUA)
                )
        ));

        inv.setItem(OUTPUT_SLOT, null);

        player.openInventory(inv);
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof DoDenHolder)) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        if (spinningPlayers.contains(player.getUniqueId())) {
            event.setCancelled(true);
            return;
        }

        int rawSlot = event.getRawSlot();
        if (rawSlot >= 27) {
            if (event.isShiftClick()) {
                ItemStack clicked = event.getCurrentItem();
                ItemStack inSlot = event.getInventory().getItem(INPUT_SLOT);
                if (clicked != null && isAnyEquipment(clicked.getType()) && (inSlot == null || inSlot.getType().isAir())) {
                    event.setCancelled(true);
                    ItemStack single = clicked.clone();
                    single.setAmount(1);
                    event.getInventory().setItem(INPUT_SLOT, single);
                    if (clicked.getAmount() > 1) {
                        clicked.setAmount(clicked.getAmount() - 1);
                    } else {
                        event.setCurrentItem(null);
                    }
                } else {
                    event.setCancelled(true);
                }
            }
            return;
        }

        if (rawSlot == INPUT_SLOT || rawSlot == OUTPUT_SLOT) {
            return;
        }

        event.setCancelled(true);

        if (rawSlot == SPIN_SLOT) {
            ItemStack betItem = event.getInventory().getItem(INPUT_SLOT);
            ItemStack existingReward = event.getInventory().getItem(OUTPUT_SLOT);

            if (existingReward != null && !existingReward.getType().isAir()) {
                player.sendMessage(Component.text("⚠ Hãy nhận phần thưởng ở ô bên phải trước khi quay tiếp!", NamedTextColor.YELLOW));
                return;
            }
            if (betItem == null || !isAnyEquipment(betItem.getType())) {
                player.sendMessage(Component.text("⚠ Vui lòng đặt 1 trang bị hợp lệ (giáp, kiếm, công cụ, đinh ba...) vào ô bên trái!", NamedTextColor.RED));
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                return;
            }

            if (betItem.getAmount() > 1) {
                betItem.setAmount(betItem.getAmount() - 1);
            } else {
                event.getInventory().setItem(INPUT_SLOT, null);
            }

            startSpinAnimation(player, event.getInventory());
        }
    }

    private void startSpinAnimation(Player player, Inventory inv) {
        UUID uuid = player.getUniqueId();
        spinningPlayers.add(uuid);
        int totalTicks = doDenConfig.getInt("doden.spin_ticks", 26);

        new BukkitRunnable() {
            int tick = 0;

            @Override
            public void run() {
                if (!player.isOnline() || !(player.getOpenInventory().getTopInventory().getHolder() instanceof DoDenHolder)) {
                    spinningPlayers.remove(uuid);
                    ItemStack finalReward = rollFinalReward();
                    giveOrDrop(player, finalReward);
                    cancel();
                    return;
                }

                tick++;
                if (tick < totalTicks) {
                    ItemStack preview = rollPreviewItem();
                    inv.setItem(OUTPUT_SLOT, preview);
                    player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.8f, 0.8f + (tick * 0.04f));
                } else {
                    spinningPlayers.remove(uuid);
                    ItemStack finalReward = rollFinalReward();
                    inv.setItem(OUTPUT_SLOT, finalReward);
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.3f);
                    player.sendMessage(Component.text("🎰 Chúc mừng! Bạn quay trúng: ", NamedTextColor.GOLD)
                            .append(finalReward.displayName()));
                    cancel();
                }
            }
        }.runTaskTimer(plugin, 1L, 2L);
    }

    private ItemStack rollPreviewItem() {
        int pick = ThreadLocalRandom.current().nextInt(4);
        return switch (pick) {
            case 0 -> new ItemStack(COMMON_GEAR.get(ThreadLocalRandom.current().nextInt(COMMON_GEAR.size())));
            case 1 -> new ItemStack(HIGH_GEAR.get(ThreadLocalRandom.current().nextInt(HIGH_GEAR.size())));
            case 2 -> new ItemStack(SPECIAL_GEAR.get(ThreadLocalRandom.current().nextInt(SPECIAL_GEAR.size())));
            default -> new ItemStack(Material.ENCHANTED_BOOK);
        };
    }

    private ItemStack rollFinalReward() {
        double wCommon = doDenConfig.getDouble("doden.weights.common_gear", 45.0);
        double wHigh = doDenConfig.getDouble("doden.weights.high_gear", 22.0);
        double wSpecial = doDenConfig.getDouble("doden.weights.special_gear", 13.0);
        double wBook = doDenConfig.getDouble("doden.weights.enchant_book", 20.0);
        double total = wCommon + wHigh + wSpecial + wBook;

        double r = ThreadLocalRandom.current().nextDouble() * total;
        if (r < wCommon) {
            return new ItemStack(COMMON_GEAR.get(ThreadLocalRandom.current().nextInt(COMMON_GEAR.size())));
        }
        r -= wCommon;
        if (r < wHigh) {
            return new ItemStack(HIGH_GEAR.get(ThreadLocalRandom.current().nextInt(HIGH_GEAR.size())));
        }
        r -= wHigh;
        if (r < wSpecial) {
            return new ItemStack(SPECIAL_GEAR.get(ThreadLocalRandom.current().nextInt(SPECIAL_GEAR.size())));
        }
        return rollRandomEnchantBook();
    }

    private ItemStack rollRandomEnchantBook() {
        ConfigurationSection enchSec = enchantsConfig.getConfigurationSection("enchants");
        ConfigurationSection tierWeightSec = doDenConfig.getConfigurationSection("doden.book_tier_weights");
        if (enchSec == null || tierWeightSec == null) {
            return new ItemStack(Material.DIAMOND_SWORD);
        }

        Map<String, List<String>> byTier = new HashMap<>();
        for (String id : enchSec.getKeys(false)) {
            if (forbiddenManager.isForbidden(id) && forbiddenManager.hasOwner(id)) {
                continue;
            }
            String tier = enchSec.getString(id + ".tier", "THUONG");
            byTier.computeIfAbsent(tier, k -> new ArrayList<>()).add(id);
        }

        double totalWeight = 0.0;
        Map<String, Double> validWeights = new LinkedHashMap<>();
        for (String tier : tierWeightSec.getKeys(false)) {
            if (byTier.containsKey(tier) && !byTier.get(tier).isEmpty()) {
                double w = tierWeightSec.getDouble(tier, 0.0);
                if (w > 0) {
                    validWeights.put(tier, w);
                    totalWeight += w;
                }
            }
        }

        if (validWeights.isEmpty()) {
            return new ItemStack(Material.TRIDENT);
        }

        double roll = ThreadLocalRandom.current().nextDouble() * totalWeight;
        String chosenTier = validWeights.keySet().iterator().next();
        for (Map.Entry<String, Double> entry : validWeights.entrySet()) {
            roll -= entry.getValue();
            if (roll <= 0) {
                chosenTier = entry.getKey();
                break;
            }
        }

        List<String> candidates = byTier.get(chosenTier);
        String chosenId = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        int maxLv = Math.max(1, enchSec.getInt(chosenId + ".max_level", 1));
        int rolledLv = ThreadLocalRandom.current().nextInt(1, maxLv + 1);
        String displayName = enchSec.getString(chosenId + ".name", chosenId);
        String desc = enchSec.getString(chosenId + ".description", "");

        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text("Sách Phù Phép: " + displayName + " " + toRoman(rolledLv), NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
            meta.lore(List.of(
                    Component.text("Bậc: " + chosenTier, NamedTextColor.GOLD),
                    Component.text(desc, NamedTextColor.GRAY)
            ));
            meta.getPersistentDataContainer().set(customEnchantsKey, PersistentDataType.STRING, chosenId + ":" + rolledLv);
            book.setItemMeta(meta);
        }
        return book;
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof DoDenHolder)) return;
        if (!(event.getPlayer() instanceof Player player)) return;

        ItemStack in = event.getInventory().getItem(INPUT_SLOT);
        if (in != null && !in.getType().isAir()) {
            giveOrDrop(player, in);
        }
        ItemStack out = event.getInventory().getItem(OUTPUT_SLOT);
        if (out != null && !out.getType().isAir()) {
            giveOrDrop(player, out);
        }
    }

    private void giveOrDrop(Player player, ItemStack item) {
        Map<Integer, ItemStack> left = player.getInventory().addItem(item);
        for (ItemStack drop : left.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), drop);
        }
    }

    private ItemStack createGuiItem(Material mat, Component name, List<Component> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(name);
            if (!lore.isEmpty()) meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }

    private String toRoman(int n) {
        return switch (n) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            default -> String.valueOf(n);
        };
    }

    public static class DoDenHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }
}
