package com.enchantcraft;

import com.destroystokyo.paper.event.player.PlayerJumpEvent;
import com.enchantcraft.enchants.CustomEnchant;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.File;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class EnchantManager implements Listener {

    private final EnchantCraftPlugin plugin;

    private final Map<String, CustomEnchant> enchants = new LinkedHashMap<>();
    private final Map<String, String> enchantTierMap = new HashMap<>();
    private final Set<String> forbiddenIds = new HashSet<>(Set.of(
            "vu_dieu_nguyen_tu", "van_kiem_trieu_lai", "thich_nghi", "mat_kiem_soat"
    ));
    private final Map<String, GachaTier> gachaTiers = new LinkedHashMap<>();

    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();
    private final Set<UUID> miningGuard = new HashSet<>();
    private final Map<UUID, List<ItemStack>> soulboundPending = new HashMap<>();
    private final Map<UUID, Long> turtleInvulnUntil = new HashMap<>();

    // Trạng thái các phù phép đặc biệt
    private final Map<UUID, Long> stunnedUntil = new HashMap<>();
    private final Map<UUID, Long> cloudFlightUntil = new HashMap<>();
    private final Map<UUID, Long> cloudFallSafeUntil = new HashMap<>();
    private final Map<UUID, Long> canMonUntil = new HashMap<>();

    private final NamespacedKey enchantsDataKey;
    private final NamespacedKey bookDataKey;
    private final NamespacedKey atomicTntKey;
    private final NamespacedKey specialProjKey;
    private final NamespacedKey gaiaHealthKey;
    private final NamespacedKey sovereignHealthKey;

    private static final int MAX_ENCHANTS_PER_ITEM = 6;
    private static final String TITLE_GACHA = "§8§lKHO BÁU PHÙ PHÉP";

    private static class GachaTier {
        final String id;
        final String displayName;
        final Material icon;
        final int slot;
        final int costLevels;
        final boolean broadcast;
        final List<String> lore;
        final List<String> pool;

        GachaTier(String id, String displayName, Material icon, int slot, int costLevels,
                  boolean broadcast, List<String> lore, List<String> pool) {
            this.id = id;
            this.displayName = displayName;
            this.icon = icon;
            this.slot = slot;
            this.costLevels = costLevels;
            this.broadcast = broadcast;
            this.lore = lore;
            this.pool = pool;
        }
    }

    public EnchantManager(EnchantCraftPlugin plugin) {
        this.plugin = plugin;
        this.enchantsDataKey = new NamespacedKey(plugin, "custom_enchants");
        this.bookDataKey = new NamespacedKey(plugin, "enchant_book_data");
        this.atomicTntKey = new NamespacedKey(plugin, "atomic_tnt_caster");
        this.specialProjKey = new NamespacedKey(plugin, "special_proj_type");
        this.gaiaHealthKey = new NamespacedKey(plugin, "gaia_max_health");
        this.sovereignHealthKey = new NamespacedKey(plugin, "sovereign_max_health");
    }

    // =========================================================================
    // TẢI DỮ LIỆU TỪ ENCHANTS.YML & ĐỒNG BỘ CUSTOM MODEL DATA RSP
    // =========================================================================

    public void loadEnchants() {
        enchants.clear();
        enchantTierMap.clear();
        gachaTiers.clear();

        File file = new File(plugin.getDataFolder(), "enchants.yml");
        if (!file.exists() && plugin.getResource("enchants.yml") != null) {
            plugin.saveResource("enchants.yml", true);
        }
        FileConfiguration cfg = YamlConfiguration.loadConfiguration(file);

        ConfigurationSection enchantsSec = cfg.getConfigurationSection("enchants");
        if (enchantsSec != null) {
            for (String key : enchantsSec.getKeys(false)) {
                ConfigurationSection s = enchantsSec.getConfigurationSection(key);
                if (s == null) continue;
                try {
                    String id = key.toLowerCase();
                    String displayName = s.getString("display_name", key);
                    CustomEnchant.TargetType target = CustomEnchant.TargetType.valueOf(
                            s.getString("target", "ALL").toUpperCase()
                    );
                    String description = s.getString("description", "");
                    CustomEnchant.TriggerType trigger = CustomEnchant.TriggerType.valueOf(
                            s.getString("trigger", "ATTACK").toUpperCase()
                    );
                    double chance = s.getDouble("chance", 1.0);
                    int cooldown = s.getInt("cooldown", 0);
                    int maxLevel = s.getInt("max_level", 1);
                    boolean activeSkill = s.getBoolean("active_skill", false);
                    List<String> actions = s.getStringList("actions");

                    if (s.getBoolean("forbidden", false)) {
                        forbiddenIds.add(id);
                    }

                    enchants.put(id, new CustomEnchant(
                            id, displayName, target, description, trigger,
                            chance, cooldown, maxLevel, activeSkill, actions
                    ));
                } catch (Exception ex) {
                    plugin.getLogger().warning("Loi khi doc phu phep '" + key + "': " + ex.getMessage());
                }
            }
        }

        ConfigurationSection tiersSec = cfg.getConfigurationSection("random_tiers");
        if (tiersSec == null) tiersSec = cfg.getConfigurationSection("gacha-tiers");

        if (tiersSec != null) {
            int defaultSlot = 10;
            for (String tierKey : tiersSec.getKeys(false)) {
                ConfigurationSection t = tiersSec.getConfigurationSection(tierKey);
                if (t == null) continue;
                String tierId = tierKey.toLowerCase();
                String name = t.getString("display_name", "&fGói " + tierKey);
                Material icon = Material.matchMaterial(t.getString("icon", "ENCHANTED_BOOK").toUpperCase());
                if (icon == null) icon = Material.ENCHANTED_BOOK;
                int slot = t.getInt("slot", defaultSlot);
                int cost = t.getInt("cost_levels", 25);
                boolean broadcast = t.getBoolean("broadcast", false);
                List<String> lore = t.getStringList("lore");
                List<String> pool = t.getStringList("pool");
                if (pool.isEmpty()) pool = t.getStringList("enchants");

                for (String entry : pool) {
                    if (!entry.startsWith("TIER:")) {
                        enchantTierMap.put(entry.toLowerCase(), tierId);
                    }
                }

                gachaTiers.put(tierId, new GachaTier(
                        tierId, name, icon, slot, cost, broadcast, lore, pool
                ));
                defaultSlot++;
            }
        }
    }

    private int resolveBookCustomModelData(String id) {
        if (id == null) return 1001;
        String key = id.toLowerCase();
        return switch (key) {
            case "vu_dieu_nguyen_tu" -> 2001;
            case "van_kiem_trieu_lai" -> 2002;
            case "thich_nghi" -> 2003;
            case "mat_kiem_soat" -> 2004;
            default -> {
                String tier = enchantTierMap.getOrDefault(key, "thuong");
                yield switch (tier) {
                    case "hiem" -> 1002;
                    case "su_thi" -> 1003;
                    case "huyen_thoai" -> 1004;
                    case "truyen_thuyet" -> 1005;
                    case "vo_song" -> 1006;
                    case "thuong_co" -> 1007;
                    default -> 1001;
                };
            }
        };
    }

    // =========================================================================
    // QUẢN LÝ SÁCH & DỮ LIỆU PHÙ PHÉP TRÊN TRANG BỊ
    // =========================================================================

    public CustomEnchant getEnchant(String id) {
        return id == null ? null : enchants.get(id.toLowerCase());
    }

    public Collection<CustomEnchant> getAllEnchants() {
        return Collections.unmodifiableCollection(enchants.values());
    }

    public boolean isForbiddenEnchant(String id) {
        return id != null && forbiddenIds.contains(id.toLowerCase());
    }

    public String getForbiddenKeyOnItem(ItemStack stack) {
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) return null;
        PersistentDataContainer pdc = stack.getItemMeta().getPersistentDataContainer();

        String bookRaw = pdc.get(bookDataKey, PersistentDataType.STRING);
        if (bookRaw != null && bookRaw.contains(":")) {
            String bId = bookRaw.split(":")[0].toLowerCase();
            if (isForbiddenEnchant(bId)) return bId;
        }

        for (String id : getItemEnchants(stack).keySet()) {
            if (isForbiddenEnchant(id)) return id;
        }
        return null;
    }

    public ItemStack createEnchantBook(String id, int level) {
        CustomEnchant ce = getEnchant(id);
        if (ce == null) return null;

        int safeLevel = Math.min(ce.getMaxLevel(), Math.max(1, level));
        boolean isForbidden = isForbiddenEnchant(ce.getId());

        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        if (meta == null) return book;

        String titlePrefix = isForbidden ? "§4§l[Cấm Kỵ] " : "§d§lSách Phù Phép: ";
        meta.setDisplayName(titlePrefix + (isForbidden ? "§c§l" : "§e") + formatEnchantTitle(ce, safeLevel));

        List<String> lore = new ArrayList<>();
        lore.add("§7Trang bị: §f" + ce.getTargetType().getLabel());
        lore.add("§7Cấp độ: §b" + safeLevel + " §8/ §7" + ce.getMaxLevel());
        lore.add("§7Công dụng: §f" + ce.getDescription());
        lore.add("");
        if (isForbidden) {
            lore.add("§4★ Tuyệt học độc bản toàn máy chủ");
            lore.add("§a✔ Được bảo vệ không nổ trang bị khi ép");
        } else {
            lore.add("§e▶ Chuột phải vào trang bị (hoặc dùng Cái Đe) để ép");
        }
        meta.setLore(lore);
        meta.addEnchant(Enchantment.UNBREAKING, 1, true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);

        // Ánh xạ model sách trong EnchantCraft-RSP.zip
        meta.setCustomModelData(resolveBookCustomModelData(ce.getId()));

        meta.getPersistentDataContainer().set(bookDataKey, PersistentDataType.STRING, ce.getId() + ":" + safeLevel);
        book.setItemMeta(meta);
        return book;
    }

    public Map<String, Integer> getItemEnchants(ItemStack item) {
        Map<String, Integer> map = new LinkedHashMap<>();
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return map;
        String raw = item.getItemMeta().getPersistentDataContainer().get(enchantsDataKey, PersistentDataType.STRING);
        if (raw == null || raw.isEmpty()) return map;

        for (String entry : raw.split(";")) {
            String[] parts = entry.split(":");
            if (parts.length == 2) {
                try {
                    map.put(parts[0].toLowerCase(), Integer.parseInt(parts[1]));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return map;
    }

    public int countCustomEnchants(ItemStack item) {
        return getItemEnchants(item).size();
    }

    public int getEnchantLevel(ItemStack item, String id) {
        if (id == null) return 0;
        return getItemEnchants(item).getOrDefault(id.toLowerCase(), 0);
    }

    public boolean hasArmorEnchant(Player player, String id) {
        EntityEquipment eq = player.getEquipment();
        if (eq == null) return false;
        for (ItemStack armor : eq.getArmorContents()) {
            if (getEnchantLevel(armor, id) > 0) return true;
        }
        return false;
    }

    public int getMaxArmorEnchantLevel(Player player, String id) {
        EntityEquipment eq = player.getEquipment();
        if (eq == null) return 0;
        int max = 0;
        for (ItemStack armor : eq.getArmorContents()) {
            int lvl = getEnchantLevel(armor, id);
            if (lvl > max) max = lvl;
        }
        return max;
    }

    public void applyEnchant(ItemStack item, String id, int level) {
        if (item == null || item.getType().isAir()) return;
        Map<String, Integer> map = getItemEnchants(item);
        map.put(id.toLowerCase(), Math.max(1, level));
        saveItemEnchants(item, map);
    }

    public void removeEnchant(ItemStack item, String id) {
        if (item == null || item.getType().isAir()) return;
        Map<String, Integer> map = getItemEnchants(item);
        if (map.remove(id.toLowerCase()) != null) {
            saveItemEnchants(item, map);
        }
    }

    public void clearAllCustomEnchants(ItemStack item) {
        if (item == null || item.getType().isAir()) return;
        saveItemEnchants(item, Collections.emptyMap());
    }

    private void saveItemEnchants(ItemStack item, Map<String, Integer> map) {
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return;

        List<String> preservedLore = new ArrayList<>();
        if (meta.hasLore() && meta.getLore() != null) {
            for (String line : meta.getLore()) {
                if (!line.startsWith("§8[EC] ")) {
                    preservedLore.add(line);
                }
            }
        }

        if (map.isEmpty()) {
            meta.getPersistentDataContainer().remove(enchantsDataKey);
            meta.setLore(preservedLore.isEmpty() ? null : preservedLore);
            item.setItemMeta(meta);
            return;
        }

        List<String> encoded = new ArrayList<>();
        List<String> newLore = new ArrayList<>();

        for (Map.Entry<String, Integer> entry : map.entrySet()) {
            String id = entry.getKey();
            int lvl = entry.getValue();
            encoded.add(id + ":" + lvl);

            CustomEnchant ce = getEnchant(id);
            if (ce != null) {
                String prefix = isForbiddenEnchant(id) ? "§8[EC] §4§l[Cấm Kỵ] " : "§8[EC] §7";
                newLore.add(prefix + formatEnchantTitle(ce, lvl));
            }
        }

        newLore.addAll(preservedLore);
        meta.getPersistentDataContainer().set(enchantsDataKey, PersistentDataType.STRING, String.join(";", encoded));
        meta.setLore(newLore);
        if (map.containsKey("kiem_than")) {
            meta.setUnbreakable(true);
        }
        if (!meta.hasEnchants()) {
            meta.addEnchant(Enchantment.UNBREAKING, 1, true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);
        }
        item.setItemMeta(meta);
    }

    private String formatEnchantTitle(CustomEnchant ce, int level) {
        if (ce.getMaxLevel() <= 1) return ce.getDisplayName();
        return ce.getDisplayName() + " " + toRoman(level);
    }

    private String toRoman(int num) {
        return switch (num) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            case 6 -> "VI";
            case 7 -> "VII";
            case 8 -> "VIII";
            case 9 -> "IX";
            case 10 -> "X";
            default -> String.valueOf(num);
        };
    }

    // =========================================================================
    // GIAO DIỆN QUAY SÁCH NGẪU NHIÊN
    // =========================================================================

    public void openRandomGui(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE_GACHA);

        for (GachaTier tier : gachaTiers.values()) {
            if (tier.slot < 0 || tier.slot >= 27) continue;
            ItemStack icon = new ItemStack(tier.icon);
            ItemMeta meta = icon.getItemMeta();
            if (meta != null) {
                meta.displayName(LegacyComponentSerializer.legacyAmpersand().deserialize(tier.displayName)
                        .decoration(TextDecoration.ITALIC, false));

                List<Component> lore = new ArrayList<>();
                lore.add(Component.text("Chi phí mở: ", NamedTextColor.GRAY)
                        .append(Component.text(tier.costLevels + " cấp độ XP", NamedTextColor.YELLOW))
                        .decoration(TextDecoration.ITALIC, false));
                lore.add(Component.text("Cấp độ sách: ", NamedTextColor.GRAY)
                        .append(Component.text("Ngẫu nhiên (I → Tối đa)", NamedTextColor.LIGHT_PURPLE))
                        .decoration(TextDecoration.ITALIC, false));
                if (!tier.lore.isEmpty()) {
                    lore.add(Component.empty());
                    for (String line : tier.lore) {
                        lore.add(LegacyComponentSerializer.legacyAmpersand().deserialize(line)
                                .decoration(TextDecoration.ITALIC, false));
                    }
                }
                lore.add(Component.empty());
                lore.add(Component.text("▶ Bấm để quay nhận sách ngẫu nhiên", NamedTextColor.GREEN)
                        .decoration(TextDecoration.ITALIC, false));

                meta.lore(lore);
                meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
                icon.setItemMeta(meta);
            }
            inv.setItem(tier.slot, icon);
        }

        ItemStack back = new ItemStack(Material.ARROW);
        ItemMeta backMeta = back.getItemMeta();
        if (backMeta != null) {
            backMeta.setDisplayName("§7« Quay lại Menu /ce");
            back.setItemMeta(backMeta);
        }
        inv.setItem(22, back);

        player.openInventory(inv);
    }

    @EventHandler
    public void onRandomGuiClick(InventoryClickEvent event) {
        if (!event.getView().getTitle().equals(TITLE_GACHA)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int slot = event.getRawSlot();
        if (slot < 0 || slot >= 27) return;

        if (slot == 22) {
            plugin.getCentralGuiManager().openMainHub(player);
            return;
        }

        GachaTier tier = null;
        for (GachaTier t : gachaTiers.values()) {
            if (t.slot == slot) {
                tier = t;
                break;
            }
        }
        if (tier == null) return;

        if (player.getLevel() < tier.costLevels) {
            player.sendMessage(Component.text("Bạn cần tối thiểu " + tier.costLevels + " cấp độ XP để mở gói này!", NamedTextColor.RED));
            return;
        }

        String chosenEnchantId = pickFromPool(player, tier.pool, 0);
        CustomEnchant chosenEnchant = getEnchant(chosenEnchantId);
        if (chosenEnchant == null) {
            player.sendMessage(Component.text("Hiện không còn cuốn sách khả dụng nào trong gói quay này!", NamedTextColor.RED));
            return;
        }

        int rolledLevel = (chosenEnchant.getMaxLevel() > 1)
                ? ThreadLocalRandom.current().nextInt(1, chosenEnchant.getMaxLevel() + 1)
                : 1;

        player.setLevel(player.getLevel() - tier.costLevels);
        player.getInventory().addItem(createEnchantBook(chosenEnchant.getId(), rolledLevel));
        player.closeInventory();

        if (isForbiddenEnchant(chosenEnchant.getId())) {
            plugin.getForbiddenManager().claimForbidden(player, chosenEnchant.getId());
        }

        Component tierNameComp = LegacyComponentSerializer.legacyAmpersand().deserialize(tier.displayName);
        player.sendMessage(Component.text("Bạn đã mở ", NamedTextColor.GREEN)
                .append(tierNameComp)
                .append(Component.text(" và nhận được sách ", NamedTextColor.GREEN))
                .append(Component.text(formatEnchantTitle(chosenEnchant, rolledLevel), NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD))
                .append(Component.text("!", NamedTextColor.GREEN)));

        if (tier.broadcast) {
            playSoundSafe(player, "ui.toast.challenge_complete", 1.0f);
            player.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, player.getLocation().add(0, 1, 0), 25, 0.5, 0.5, 0.5, 0.2);
            Bukkit.broadcast(Component.text("★ ", NamedTextColor.GOLD)
                    .append(Component.text(player.getName(), NamedTextColor.YELLOW, TextDecoration.BOLD))
                    .append(Component.text(" vừa mở ", NamedTextColor.GOLD))
                    .append(tierNameComp)
                    .append(Component.text(" và nhận được ", NamedTextColor.GOLD))
                    .append(Component.text(formatEnchantTitle(chosenEnchant, rolledLevel), NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD))
                    .append(Component.text("!", NamedTextColor.GOLD)));
        } else {
            playSoundSafe(player, "entity.player.levelup", 1.2f);
            player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, player.getLocation().add(0, 1, 0), 15, 0.5, 0.5, 0.5, 0.1);
        }
    }

    private String pickFromPool(Player player, List<String> pool, int depth) {
        if (pool == null || pool.isEmpty() || depth > 5) return null;

        List<String> entries = new ArrayList<>();
        List<Integer> weights = new ArrayList<>();
        int totalWeight = 0;

        for (String raw : pool) {
            if (raw.startsWith("TIER:")) {
                String[] p = raw.split(":");
                int w = (p.length >= 3) ? Integer.parseInt(p[2]) : 10;
                entries.add(raw);
                weights.add(w);
                totalWeight += w;
            } else {
                String id = raw.toLowerCase();
                CustomEnchant ce = getEnchant(id);
                if (ce == null) continue;
                if (isForbiddenEnchant(id)) {
                    if (plugin.getForbiddenManager().isAlreadyClaimed(id)) continue;
                    if (!plugin.getForbiddenManager().canHoldForbidden(player, id)) continue;
                }
                entries.add(id);
                weights.add(10);
                totalWeight += 10;
            }
        }

        if (totalWeight <= 0) return null;
        int roll = ThreadLocalRandom.current().nextInt(totalWeight);
        int acc = 0;
        for (int i = 0; i < entries.size(); i++) {
            acc += weights.get(i);
            if (roll < acc) {
                String picked = entries.get(i);
                if (picked.startsWith("TIER:")) {
                    String subTierId = picked.split(":")[1].toLowerCase();
                    GachaTier subTier = gachaTiers.get(subTierId);
                    return (subTier != null) ? pickFromPool(player, subTier.pool, depth + 1) : null;
                }
                return picked;
            }
        }
        return null;
    }

    // =========================================================================
    // ÉP SÁCH VÀO TRANG BỊ (OP 100% + TÚI ĐỒ + CÁI ĐE ANVIL)
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH)
    public void onApplyBook(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        ItemStack cursor = event.getCursor();
        ItemStack target = event.getCurrentItem();

        if (cursor == null || cursor.getType() != Material.ENCHANTED_BOOK || !cursor.hasItemMeta()) return;
        if (target == null || target.getType().isAir() || target.getType() == Material.ENCHANTED_BOOK) return;

        String rawBook = cursor.getItemMeta().getPersistentDataContainer().get(bookDataKey, PersistentDataType.STRING);
        if (rawBook == null || !rawBook.contains(":")) return;

        String[] parts = rawBook.split(":");
        String id = parts[0].toLowerCase();
        int level = Integer.parseInt(parts[1]);

        CustomEnchant ce = getEnchant(id);
        if (ce == null) return;

        event.setCancelled(true);

        if (!ce.getTargetType().matches(target.getType())) {
            player.sendMessage("§cSách §e" + ce.getDisplayName() + " §cchỉ áp dụng cho: §f" + ce.getTargetType().getLabel());
            return;
        }

        boolean isForbidden = isForbiddenEnchant(id);
        if (isForbidden && !plugin.getForbiddenManager().canHoldForbidden(player, id)) {
            player.sendMessage("§cBạn không thể sở hữu tuyệt học Cấm Kỵ này!");
            return;
        }

        Map<String, Integer> current = getItemEnchants(target);
        int existingLvl = current.getOrDefault(id, 0);
        if (existingLvl == 0 && current.size() >= MAX_ENCHANTS_PER_ITEM) {
            player.sendMessage("§cTrang bị đã đạt giới hạn tối đa §e" + MAX_ENCHANTS_PER_ITEM + " §cphù phép!");
            return;
        }
        if (existingLvl >= level) {
            player.sendMessage("§cTrang bị đã có phù phép này ở cấp tương đương hoặc cao hơn!");
            return;
        }

        if (cursor.getAmount() > 1) {
            cursor.setAmount(cursor.getAmount() - 1);
            event.getView().setCursor(cursor);
        } else {
            event.getView().setCursor(null);
        }

        ItemStack resultItem = target.clone();
        boolean isOp = player.isOp();

        if (isOp || isForbidden || !plugin.getConfig().getBoolean("apply-chance.enabled", true)) {
            applyEnchant(resultItem, id, level);
            event.setCurrentItem(resultItem);
            player.updateInventory();
            if (isForbidden) {
                plugin.getForbiddenManager().claimForbidden(player, id);
            }
            playSoundSafe(player, "block.enchantment_table.use", 1.3f);
            String prefix = (isOp && !isForbidden) ? "§a✔ [OP] Ép thành công 100% §d" : "§a✔ Ép thành công §d";
            player.sendMessage(prefix + formatEnchantTitle(ce, level) + " §alên trang bị!");
            return;
        }

        double successChance = plugin.getConfig().getDouble("apply-chance.success", 50.0);
        double keepChance = plugin.getConfig().getDouble("apply-chance.fail-keep-item", 30.0);
        double roll = ThreadLocalRandom.current().nextDouble(0.0, 100.0);

        if (roll < successChance) {
            applyEnchant(resultItem, id, level);
            event.setCurrentItem(resultItem);
            player.updateInventory();
            playSoundSafe(player, "block.enchantment_table.use", 1.3f);
            player.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, player.getLocation().add(0, 1, 0), 15, 0.4, 0.4, 0.4, 0.1);
            player.sendMessage("§a✔ Ép thành công §d" + formatEnchantTitle(ce, level) + " §alên trang bị!");
        } else if (roll < successChance + keepChance) {
            player.updateInventory();
            playSoundSafe(player, "block.anvil.land", 0.8f);
            player.sendMessage("§e✖ Ép thất bại! Cuốn sách đã tan biến nhưng trang bị vẫn an toàn.");
        } else {
            event.setCurrentItem(null);
            player.updateInventory();
            playSoundSafe(player, "entity.item.break", 0.7f);
            player.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, player.getLocation().add(0, 1, 0), 1, 0, 0, 0, 0);
            player.sendMessage("§4☠ QUÁ TẢI NĂNG LƯỢNG! Sách tan biến và trang bị đã bị phá hủy hoàn toàn!");
        }
    }

    @EventHandler
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        AnvilInventory inv = event.getInventory();
        ItemStack first = inv.getFirstItem();
        ItemStack second = inv.getSecondItem();
        if (first == null || second == null || second.getType() != Material.ENCHANTED_BOOK || !second.hasItemMeta()) return;

        String rawBook = second.getItemMeta().getPersistentDataContainer().get(bookDataKey, PersistentDataType.STRING);
        if (rawBook == null || !rawBook.contains(":")) return;

        String[] parts = rawBook.split(":");
        String id = parts[0].toLowerCase();
        int level = Integer.parseInt(parts[1]);

        CustomEnchant ce = getEnchant(id);
        if (ce == null || !ce.getTargetType().matches(first.getType())) return;

        Map<String, Integer> current = getItemEnchants(first);
        if (current.getOrDefault(id, 0) >= level) return;
        if (!current.containsKey(id) && current.size() >= MAX_ENCHANTS_PER_ITEM) return;

        ItemStack result = first.clone();
        applyEnchant(result, id, level);
        event.setResult(result);
    }

    // =========================================================================
    // SỰ KIỆN ĐẶC THÙ (LIÊN KẾT, ĐỊNH THÂN THUẬT, CÂN ĐẨU VÂN, HÉT GIÁ)
    // =========================================================================

    private boolean isSoulbound(ItemStack item) {
        return getEnchantLevel(item, "lien_ket") > 0;
    }

    private boolean isStunned(UUID uuid) {
        return System.currentTimeMillis() < stunnedUntil.getOrDefault(uuid, 0L);
    }

    private boolean isCanMonActive(UUID uuid) {
        return System.currentTimeMillis() < canMonUntil.getOrDefault(uuid, 0L);
    }

    private double getLockOnRange(Player player) {
        return getMaxArmorEnchantLevel(player, "thien_nhan") > 0 ? 50.0 : 32.0;
    }

    @EventHandler(ignoreCancelled = true)
    public void onMoveStunnedAndCloud(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (isStunned(player.getUniqueId())) {
            Location from = event.getFrom();
            Location to = event.getTo();
            if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
                Location lock = from.clone();
                lock.setYaw(to.getYaw());
                lock.setPitch(to.getPitch());
                event.setTo(lock);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onJumpCloud(PlayerJumpEvent event) {
        Player player = event.getPlayer();
        if (!player.isSneaking()) return;
        int cloudLvl = getMaxArmorEnchantLevel(player, "can_dau_van");
        if (cloudLvl > 0) {
            activateCanDauVan(player, cloudLvl);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDropSoulbound(PlayerDropItemEvent event) {
        if (isSoulbound(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
            event.getPlayer().sendActionBar(Component.text("✖ Vật phẩm đã Liên Kết linh hồn, không thể vứt bỏ!", NamedTextColor.RED));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMoveSoulbound(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getView().getTopInventory().getType() == InventoryType.CRAFTING) return;

        ItemStack current = event.getCurrentItem();
        ItemStack cursor = event.getCursor();
        if (event.isShiftClick() && isSoulbound(current)) {
            event.setCancelled(true);
            player.sendActionBar(Component.text("✖ Không thể cất vật phẩm Liên Kết vào rương!", NamedTextColor.RED));
        } else if (event.getRawSlot() < event.getView().getTopInventory().getSize() && isSoulbound(cursor)) {
            event.setCancelled(true);
            player.sendActionBar(Component.text("✖ Không thể cất vật phẩm Liên Kết vào rương!", NamedTextColor.RED));
        }
    }

    @EventHandler
    public void onDeathSoulbound(PlayerDeathEvent event) {
        List<ItemStack> kept = new ArrayList<>();
        Iterator<ItemStack> it = event.getDrops().iterator();
        while (it.hasNext()) {
            ItemStack drop = it.next();
            if (isSoulbound(drop)) {
                kept.add(drop.clone());
                it.remove();
            }
        }
        if (!kept.isEmpty()) {
            soulboundPending.put(event.getEntity().getUniqueId(), kept);
        }
    }

    @EventHandler
    public void onRespawnSoulbound(PlayerRespawnEvent event) {
        List<ItemStack> kept = soulboundPending.remove(event.getPlayer().getUniqueId());
        if (kept != null) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                for (ItemStack item : kept) {
                    event.getPlayer().getInventory().addItem(item);
                }
            });
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onMerchantOpen(InventoryOpenEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        if (!(event.getInventory() instanceof MerchantInventory mi)) return;
        if (!hasArmorEnchant(player, "het_gia")) return;

        List<MerchantRecipe> recipes = new ArrayList<>(mi.getMerchant().getRecipes());
        for (MerchantRecipe r : recipes) {
            List<ItemStack> ings = r.getIngredients();
            for (ItemStack ing : ings) {
                if (ing != null && !ing.getType().isAir()) {
                    ing.setAmount(Math.min(ing.getMaxStackSize(), ing.getAmount() * 2));
                }
            }
            r.setIngredients(ings);
        }
        mi.getMerchant().setRecipes(recipes);
        player.sendActionBar(Component.text("💸 [Hét Giá] Dân làng đã nâng giá gấp đôi!", NamedTextColor.RED));
    }

    // =========================================================================
    // SỰ KIỆN CHIẾN ĐẤU, ĐÀO KHỐI, BẮN CUNG, TƯƠNG TÁC & CÚI NGƯỜI
    // =========================================================================

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof LivingEntity attackerLiving && isStunned(attackerLiving.getUniqueId())) {
            event.setCancelled(true);
            return;
        }

        // 1. TNT Vũ Điệu Nguyên Tử (120 quả)
        if (event.getDamager() instanceof TNTPrimed tnt) {
            String casterUuid = tnt.getPersistentDataContainer().get(atomicTntKey, PersistentDataType.STRING);
            if (casterUuid != null) {
                if (event.getEntity().getUniqueId().toString().equals(casterUuid)) {
                    event.setCancelled(true);
                    return;
                }
                event.setDamage(event.getDamage() * 4.0);
                if (event.getEntity() instanceof LivingEntity le) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (le.isValid()) le.setNoDamageTicks(0);
                    });
                }
                return;
            }
        }

        // 2. Kết giới Huyền Vũ & Can Môn
        if (event.getEntity() instanceof Player victim) {
            if (System.currentTimeMillis() < turtleInvulnUntil.getOrDefault(victim.getUniqueId(), 0L)) {
                event.setCancelled(true);
                victim.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, victim.getLocation().add(0, 1, 0), 8, 0.4, 0.5, 0.4, 0.05);
                return;
            }
            if (isCanMonActive(victim.getUniqueId())) {
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (victim.isValid()) victim.setVelocity(new Vector(0, Math.min(0, victim.getVelocity().getY()), 0));
                });
            }
        }

        // 3. Hộ Thân
        if (event.getEntity() instanceof Player defender && event.getDamager() instanceof Projectile proj) {
            EntityEquipment eq = defender.getEquipment();
            if (eq != null) {
                for (ItemStack armor : eq.getArmorContents()) {
                    int hoThanLvl = getEnchantLevel(armor, "ho_than");
                    if (hoThanLvl > 0) {
                        double chance = Math.min(0.85, 0.35 + (hoThanLvl - 1) * 0.10);
                        if (ThreadLocalRandom.current().nextDouble() < chance) {
                            event.setCancelled(true);
                            Vector reverse = proj.getVelocity().multiply(-1.2);
                            proj.setVelocity(reverse);
                            proj.setShooter(defender);
                            playSoundSafe(defender, "item.shield.block", 1.4f);
                            defender.sendActionBar(Component.text("🛡 [Hộ Thân] Đã bật ngược đạn bay!", NamedTextColor.AQUA));
                            return;
                        }
                    }
                }
            }
        }

        LivingEntity livingDamager = null;
        if (event.getDamager() instanceof LivingEntity le) {
            livingDamager = le;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof LivingEntity shooter) {
            livingDamager = shooter;
        }

        // 4. Kích hoạt ATTACK + Thiên Nhãn Chí Mạng
        if (livingDamager instanceof Player attacker && event.getEntity() instanceof LivingEntity target && target != attacker) {
            int thienNhanLvl = getMaxArmorEnchantLevel(attacker, "thien_nhan");
            if (thienNhanLvl > 0) {
                double critChance = 0.25 + (thienNhanLvl - 1) * 0.10;
                if (ThreadLocalRandom.current().nextDouble() < critChance) {
                    event.setDamage(event.getDamage() * 1.5);
                    target.getWorld().spawnParticle(Particle.CRIT, target.getLocation().add(0, 1.2, 0), 16, 0.4, 0.4, 0.4, 0.15);
                }
            }

            ItemStack weapon = attacker.getInventory().getItemInMainHand();
            triggerEnchantsOnItem(weapon, CustomEnchant.TriggerType.ATTACK, attacker, target, target.getLocation(), event);
        }

        // 5. Kích hoạt DEFEND
        if (event.getEntity() instanceof Player defender && livingDamager != null && livingDamager != defender) {
            EntityEquipment eq = defender.getEquipment();
            if (eq != null) {
                for (ItemStack armor : eq.getArmorContents()) {
                    triggerEnchantsOnItem(armor, CustomEnchant.TriggerType.DEFEND, defender, livingDamager, defender.getLocation(), event);
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFatalDamageAndFall(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;

        if (System.currentTimeMillis() < turtleInvulnUntil.getOrDefault(player.getUniqueId(), 0L)) {
            event.setCancelled(true);
            return;
        }

        if (event.getCause() == EntityDamageEvent.DamageCause.FALL) {
            if (hasArmorEnchant(player, "khinh_cong") || hasArmorEnchant(player, "can_dau_van")
                    || System.currentTimeMillis() < cloudFallSafeUntil.getOrDefault(player.getUniqueId(), 0L)) {
                event.setCancelled(true);
                return;
            }
        }

        if (player.getHealth() - event.getFinalDamage() > 0.0) return;

        EntityEquipment eq = player.getEquipment();
        if (eq == null) return;
        for (ItemStack armor : eq.getArmorContents()) {
            if (armor == null || armor.getType().isAir()) continue;
            Map<String, Integer> map = getItemEnchants(armor);
            for (Map.Entry<String, Integer> entry : map.entrySet()) {
                CustomEnchant ce = getEnchant(entry.getKey());
                if (ce == null || ce.getTriggerType() != CustomEnchant.TriggerType.FATAL_DAMAGE) continue;
                if (isOnCooldown(player, ce.getId(), ce.getCooldownSeconds())) continue;

                event.setDamage(0.0);
                event.setCancelled(true);
                executeActions(ce.getActions(), player, null, player.getLocation(), null, armor, entry.getValue());
                return;
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (isStunned(player.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        if (miningGuard.contains(player.getUniqueId())) return;
        ItemStack tool = player.getInventory().getItemInMainHand();
        triggerEnchantsOnItem(tool, CustomEnchant.TriggerType.MINE, player, null, event.getBlock().getLocation(), null, event);
    }

    @EventHandler(ignoreCancelled = true)
    public void onShootBow(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (isStunned(player.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        ItemStack bow = event.getBow();
        triggerEnchantsOnItem(bow, CustomEnchant.TriggerType.SHOOT, player, null, player.getLocation(), null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onThrowTrident(ProjectileLaunchEvent event) {
        if (!(event.getEntity() instanceof Trident trident)) return;
        if (!(trident.getShooter() instanceof Player player)) return;
        if (isStunned(player.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        int pierceLvl = getEnchantLevel(hand, "thuong_xuyen_pha");
        if (pierceLvl > 0) {
            trident.getPersistentDataContainer().set(specialProjKey, PersistentDataType.STRING, "THUONG_XUYEN_PHA:" + pierceLvl);
        }
        triggerEnchantsOnItem(hand, CustomEnchant.TriggerType.SHOOT, player, null, player.getLocation(), null);
    }

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent event) {
        Projectile proj = event.getEntity();
        String tag = proj.getPersistentDataContainer().get(specialProjKey, PersistentDataType.STRING);
        if (tag == null || !(proj.getShooter() instanceof Player caster)) return;

        Location hitLoc = proj.getLocation();
        World w = hitLoc.getWorld();
        if (w == null) return;

        if (tag.startsWith("THANH_LONG:")) {
            int lvl = Integer.parseInt(tag.split(":")[1]);
            w.strikeLightningEffect(hitLoc);
            for (Entity e : w.getNearbyEntities(hitLoc, 4.0 + lvl, 4.0, 4.0 + lvl)) {
                if (e instanceof LivingEntity le && le != caster) {
                    dealTrueDamage(le, 5.0 * lvl, caster);
                }
            }
            proj.remove();
        } else if (tag.startsWith("CHU_TUOC:")) {
            int lvl = Integer.parseInt(tag.split(":")[1]);
            w.spawnParticle(Particle.EXPLOSION_EMITTER, hitLoc, 1, 0, 0, 0, 0);
            playSoundSafe(caster, "entity.generic.explode", 1.1f);
            for (Entity e : w.getNearbyEntities(hitLoc, 3.5 + lvl, 3.5, 3.5 + lvl)) {
                if (e instanceof LivingEntity le && le != caster) {
                    le.setFireTicks(100);
                    dealExtraDamage(le, 5.0 * lvl, caster, null);
                }
            }
            proj.remove();
        } else if (tag.startsWith("THUONG_XUYEN_PHA:") && event.getHitEntity() instanceof LivingEntity hitTarget && hitTarget != caster) {
            int lvl = Integer.parseInt(tag.split(":")[1]);
            applyArmorPierceEffect(caster, hitTarget, lvl, 8.0);
        }
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        if (isStunned(player.getUniqueId())) {
            event.setCancelled(true);
            return;
        }

        ItemStack item = event.getItem();

        if (event.getAction().isLeftClick() && item != null && !item.getType().isAir()) {
            int atomicLvl = getEnchantLevel(item, "vu_dieu_nguyen_tu");
            if (atomicLvl > 0 && item.getType() == Material.FISHING_ROD && !isOnCooldown(player, "vu_dieu_nguyen_tu", 30)) {
                executeActions(List.of("ATOMIC_DANCE:70.0:120"), player, null, player.getLocation(), null, item, atomicLvl);
                return;
            }

            int chuTuocLvl = getEnchantLevel(item, "chu_tuoc");
            if (chuTuocLvl > 0 && !isOnCooldown(player, "chu_tuoc_active", 6)) {
                launchChuTuocFireballs(player, 3 + chuTuocLvl);
                return;
            }
        }

        if (event.getAction().isRightClick()) {
            double lockRange = getLockOnRange(player);
            LivingEntity aimed = findTargetInSight(player, lockRange);

            if (player.isSneaking()) {
                int canMonLvl = getMaxArmorEnchantLevel(player, "can_mon");
                if (canMonLvl > 0 && !isOnCooldown(player, "can_mon", 20)) {
                    activateCanMon(player, canMonLvl);
                    return;
                }
            }

            if (item == null || item.getType().isAir()) return;

            int thanhLongLvl = getEnchantLevel(item, "thanh_long");
            if (thanhLongLvl > 0 && !isOnCooldown(player, "thanh_long_orb", 5)) {
                launchThanhLongOrb(player, thanhLongLvl);
                return;
            }

            int bachHoLvl = getEnchantLevel(item, "bach_ho");
            if (bachHoLvl > 0 && !isOnCooldown(player, "bach_ho_wave", 5)) {
                launchBachHoWave(player, bachHoLvl);
                return;
            }

            CustomEnchant.TriggerType type = player.isSneaking()
                    ? CustomEnchant.TriggerType.SNEAK_INTERACT
                    : CustomEnchant.TriggerType.INTERACT;
            triggerEnchantsOnItem(item, type, player, aimed, player.getLocation(), null);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerSneak(PlayerToggleSneakEvent event) {
        if (!event.isSneaking()) return;
        Player player = event.getPlayer();
        if (isStunned(player.getUniqueId())) return;

        double lockRange = getLockOnRange(player);
        LivingEntity aimed = findTargetInSight(player, lockRange);

        if (!player.isOnGround() && player.getVelocity().getY() > 0.05) {
            int cloudLvl = getMaxArmorEnchantLevel(player, "can_dau_van");
            if (cloudLvl > 0) {
                activateCanDauVan(player, cloudLvl);
            }
        }

        EntityEquipment eq = player.getEquipment();
        if (eq != null) {
            for (ItemStack armor : eq.getArmorContents()) {
                triggerEnchantsOnItem(armor, CustomEnchant.TriggerType.SNEAK, player, aimed, player.getLocation(), null);

                int huyenVuLvl = getEnchantLevel(armor, "huyen_vu");
                if (huyenVuLvl > 0 && !isOnCooldown(player, "huyen_vu_shield", 15)) {
                    int sec = 2 + huyenVuLvl;
                    turtleInvulnUntil.put(player.getUniqueId(), System.currentTimeMillis() + sec * 1000L);
                    player.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, player.getLocation().add(0, 1, 0), 30, 0.7, 0.8, 0.7, 0.15);
                    playSoundSafe(player, "block.beacon.activate", 1.3f);
                    player.sendActionBar(Component.text("🐢 [Huyền Vũ] Kết Giới Quy Giáp miễn nhiễm sát thương (" + sec + "s)!", NamedTextColor.AQUA, TextDecoration.BOLD));
                }

                int kyLanLvl = getEnchantLevel(armor, "ky_lan");
                if (kyLanLvl > 0 && !isOnCooldown(player, "ky_lan_light", 12)) {
                    triggerKyLanHolyLight(player, kyLanLvl);
                }

                int tuThanhLvl = getEnchantLevel(armor, "tu_thanh");
                if (tuThanhLvl > 0 && !isOnCooldown(player, "tu_thanh_domain", 15)) {
                    triggerTuThanhDomain(player, tuThanhLvl);
                }

                int hoaNhanLvl = getEnchantLevel(armor, "hoa_nhan_kim_tinh");
                if (hoaNhanLvl > 0 && !isOnCooldown(player, "hoa_nhan_beam", 6)) {
                    fireHoaNhanBeams(player, aimed, hoaNhanLvl);
                }

                int cuuNguLvl = getEnchantLevel(armor, "cuu_ngu_chi_ton");
                if (cuuNguLvl > 0 && !isOnCooldown(player, "cuu_ngu_roar", 15)) {
                    triggerCuuNguMajesty(player, cuuNguLvl);
                }
            }
        }

        ItemStack hand = player.getInventory().getItemInMainHand();
        triggerEnchantsOnItem(hand, CustomEnchant.TriggerType.SNEAK, player, aimed, player.getLocation(), null);
        int kyLanHand = getEnchantLevel(hand, "ky_lan");
        if (kyLanHand > 0 && !isOnCooldown(player, "ky_lan_light", 12)) {
            triggerKyLanHolyLight(player, kyLanHand);
        }
    }

    public void tickPassives() {
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            EntityEquipment eq = player.getEquipment();
            if (eq == null) continue;

            if (isCanMonActive(player.getUniqueId())) {
                cleanseNegativeEffects(player);
            }

            int maxGaiaLvl = 0;
            int maxCuuNguLvl = 0;
            for (ItemStack armor : eq.getArmorContents()) {
                int gl = getEnchantLevel(armor, "giap_gaia");
                if (gl > maxGaiaLvl) maxGaiaLvl = gl;

                int cnl = getEnchantLevel(armor, "cuu_ngu_chi_ton");
                if (cnl > maxCuuNguLvl) maxCuuNguLvl = cnl;

                triggerEnchantsOnItem(armor, CustomEnchant.TriggerType.PASSIVE, player, null, player.getLocation(), null);
            }
            updateBonusMaxHealth(player, gaiaHealthKey, maxGaiaLvl > 0 ? (6.0 + maxGaiaLvl * 2.0) : 0.0);
            updateBonusMaxHealth(player, sovereignHealthKey, maxCuuNguLvl > 0 ? (4.0 * maxCuuNguLvl) : 0.0);

            triggerEnchantsOnItem(eq.getItemInMainHand(), CustomEnchant.TriggerType.PASSIVE, player, null, player.getLocation(), null);

            Long cloudExpire = cloudFlightUntil.get(player.getUniqueId());
            if (cloudExpire != null && now >= cloudExpire) {
                cloudFlightUntil.remove(player.getUniqueId());
                if (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE) {
                    player.setFlying(false);
                    player.setAllowFlight(false);
                }
                cloudFallSafeUntil.put(player.getUniqueId(), now + 6000L);
                player.sendActionBar(Component.text("☁ [Cân Đẩu Vân] Mây lành đã tan!", NamedTextColor.GRAY));
            }
        }
    }

    private void updateBonusMaxHealth(Player player, NamespacedKey key, double bonusHp) {
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        if (attr == null) return;
        attr.removeModifier(key);
        if (bonusHp > 0.0) {
            attr.addModifier(new AttributeModifier(key, bonusHp, AttributeModifier.Operation.ADD_NUMBER));
        }
    }

    public void forceTriggerAllActiveSkills(Player caster, LivingEntity target) {
        List<ItemStack> items = new ArrayList<>();
        items.add(caster.getInventory().getItemInMainHand());
        EntityEquipment eq = caster.getEquipment();
        if (eq != null) {
            items.addAll(Arrays.asList(eq.getArmorContents()));
        }

        for (ItemStack item : items) {
            Map<String, Integer> map = getItemEnchants(item);
            for (Map.Entry<String, Integer> entry : map.entrySet()) {
                CustomEnchant ce = getEnchant(entry.getKey());
                if (ce == null || !ce.isActiveSkill() || ce.getId().equals("mat_kiem_soat")) continue;
                executeActions(ce.getActions(), caster, target, target.getLocation(), null, item, entry.getValue());
            }
        }
    }

    private void triggerEnchantsOnItem(ItemStack item, CustomEnchant.TriggerType expectedTrigger,
                                        Player self, LivingEntity target, Location loc, EntityDamageByEntityEvent damageEvent) {
        triggerEnchantsOnItem(item, expectedTrigger, self, target, loc, damageEvent, null);
    }

    private void triggerEnchantsOnItem(ItemStack item, CustomEnchant.TriggerType expectedTrigger,
                                        Player self, LivingEntity target, Location loc,
                                        EntityDamageByEntityEvent damageEvent, BlockBreakEvent breakEvent) {
        if (item == null || item.getType().isAir()) return;
        Map<String, Integer> map = getItemEnchants(item);
        if (map.isEmpty()) return;

        for (Map.Entry<String, Integer> entry : map.entrySet()) {
            CustomEnchant ce = getEnchant(entry.getKey());
            if (ce == null || ce.getTriggerType() != expectedTrigger) continue;

            boolean needsTarget = ce.getActions().stream().anyMatch(a ->
                    a.startsWith("MYRIAD_SWORDS")
                            || a.startsWith("TELEPORT_BEHIND")
                            || a.startsWith("SWORD_BARRAGE")
                            || a.startsWith("DINH_THAN_THUAT")
            );
            if (needsTarget && target == null) {
                self.sendActionBar(Component.text("✖ Hãy ngắm vào mục tiêu để kích hoạt " + ce.getDisplayName() + "!", NamedTextColor.RED));
                continue;
            }

            int level = entry.getValue();
            double effectiveChance = (ce.getChance() >= 1.0) ? 1.0 : Math.min(0.95, ce.getChance() + (level - 1) * 0.05);
            if (effectiveChance < 1.0 && ThreadLocalRandom.current().nextDouble() > effectiveChance) continue;
            if (isOnCooldown(self, ce.getId(), ce.getCooldownSeconds())) continue;

            if (expectedTrigger != CustomEnchant.TriggerType.PASSIVE
                    && expectedTrigger != CustomEnchant.TriggerType.MINE
                    && !isForbiddenEnchant(ce.getId())) {
                self.sendActionBar(Component.text("✦ Kích hoạt: " + formatEnchantTitle(ce, level), NamedTextColor.AQUA));
            }

            executeActions(ce.getActions(), self, target, loc, damageEvent, breakEvent, item, level);
        }
    }

    // =========================================================================
    // VẠN KIẾM TRIỀU LAI: KIẾM TRẬN 10 THANH PHI KIẾM 3D & 100 TIA KIẾM KHÍ
    // =========================================================================

    private void triggerCrescentSwordFormation(Player caster, LivingEntity initialTarget) {
        final int formationCount = 10;
        final int totalWaves = 10; // 10 đợt x 10 tia = 100 tia kiếm khí

        // Tọa độ 10 điểm tụ kiếm trận đối xứng vòng cung 2 tầng sau lưng & trên đầu (rightOffset, upOffset, backOffset)
        final double[][] offsets = new double[][]{
                // Vòng trong (4 điểm)
                {-1.15, 0.70, -0.55},
                {-0.75, 1.55, -0.55},
                {0.75, 1.55, -0.55},
                {1.15, 0.70, -0.55},
                // Vòng ngoài (6 điểm)
                {-1.85, 0.45, -0.75},
                {-1.65, 1.35, -0.75},
                {-0.55, 2.25, -0.75},
                {0.55, 2.25, -0.75},
                {1.65, 1.35, -0.75},
                {1.85, 0.45, -0.75}
        };

        ItemStack flyingSwordVisual = new ItemStack(Material.IRON_SWORD);
        ItemMeta sMeta = flyingSwordVisual.getItemMeta();
        if (sMeta != null) {
            sMeta.setCustomModelData(3001); // Model flying_sword trong EnchantCraft-RSP.zip
            flyingSwordVisual.setItemMeta(sMeta);
        }

        List<ItemDisplay> displays = new ArrayList<>();
        World w = caster.getWorld();
        Location[] initialSlots = computeFormationLocations(caster, offsets);

        for (int i = 0; i < formationCount; i++) {
            ItemDisplay disp = w.spawn(initialSlots[i], ItemDisplay.class, d -> {
                d.setItemStack(flyingSwordVisual);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                d.setBrightness(new Display.Brightness(15, 15));
                d.setGlowing(true);
                d.setGlowColorOverride(Color.AQUA);
                d.setTeleportDuration(2);
                d.setTransformation(new Transformation(
                        new Vector3f(0f, 0f, 0f),
                        new AxisAngle4f((float) Math.toRadians(90.0), 1f, 0f, 0f),
                        new Vector3f(1.3f, 1.3f, 1.3f),
                        new AxisAngle4f(0f, 0f, 1f, 0f)
                ));
            });
            displays.add(disp);
        }

        playSoundSafe(caster, "entity.ender_dragon.growl", 1.5f);
        caster.sendActionBar(Component.text("⚔ [Cấm Kỵ] VẠN KIẾM TRIỀU LAI: THẬP KIẾM QUY TÔNG!", NamedTextColor.AQUA, TextDecoration.BOLD));

        new BukkitRunnable() {
            int tick = 0;
            int wavesFired = 0;
            LivingEntity currentTarget = initialTarget;

            @Override
            public void run() {
                if (!caster.isOnline() || caster.isDead() || wavesFired >= totalWaves) {
                    for (ItemDisplay d : displays) {
                        if (d.isValid()) d.remove();
                    }
                    cancel();
                    return;
                }

                if (currentTarget == null || !currentTarget.isValid() || currentTarget.isDead()) {
                    currentTarget = findNearestEnemy(caster, caster.getLocation(), 40.0);
                    if (currentTarget == null) {
                        for (ItemDisplay d : displays) {
                            if (d.isValid()) d.remove();
                        }
                        cancel();
                        return;
                    }
                }

                Location[] slots = computeFormationLocations(caster, offsets);
                Location targetCenter = currentTarget.getLocation().add(0, currentTarget.getHeight() * 0.5, 0);

                for (int i = 0; i < displays.size(); i++) {
                    ItemDisplay d = displays.get(i);
                    if (!d.isValid()) continue;
                    Location slotLoc = slots[i];
                    Vector aimVec = targetCenter.toVector().subtract(slotLoc.toVector());
                    if (aimVec.lengthSquared() > 0.001) {
                        slotLoc.setDirection(aimVec.normalize());
                    }
                    d.teleport(slotLoc);
                    d.getWorld().spawnParticle(Particle.END_ROD, slotLoc, 1, 0.05, 0.05, 0.05, 0);
                }

                // Khai trận 6 tick (0.3s), sau đó cứ 2 tick bắn đồng loạt 10 tia từ 10 kiếm
                if (tick >= 6 && tick % 2 == 0) {
                    playSoundSafe(caster, "entity.player.attack.sweep", 1.6f);
                    for (int i = 0; i < formationCount; i++) {
                        launchSingleSwordBeam(caster, slots[i].clone(), currentTarget);
                    }
                    wavesFired++;
                }

                tick++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private Location[] computeFormationLocations(Player caster, double[][] offsets) {
        Location base = caster.getLocation().add(0, 0.35, 0);
        Vector forward = caster.getLocation().getDirection().setY(0);
        if (forward.lengthSquared() < 0.001) forward = new Vector(1, 0, 0);
        forward.normalize();
        Vector right = new Vector(-forward.getZ(), 0, forward.getX()).normalize();

        Location[] result = new Location[offsets.length];
        for (int i = 0; i < offsets.length; i++) {
            result[i] = base.clone()
                    .add(right.clone().multiply(offsets[i][0]))
                    .add(0, offsets[i][1], 0)
                    .add(forward.clone().multiply(offsets[i][2]));
        }
        return result;
    }

    private void launchSingleSwordBeam(Player caster, Location origin, LivingEntity firstTarget) {
        new BukkitRunnable() {
            Location pos = origin.clone();
            LivingEntity target = firstTarget;
            Vector vel = firstTarget.getLocation().add(0, firstTarget.getHeight() * 0.5, 0)
                    .toVector().subtract(origin.toVector()).normalize().multiply(2.35);
            int ticks = 0;

            @Override
            public void run() {
                if (!caster.isOnline() || ticks > 35) {
                    cancel();
                    return;
                }

                if (target == null || !target.isValid() || target.isDead()) {
                    target = findNearestEnemy(caster, pos, 35.0);
                    if (target == null) {
                        cancel();
                        return;
                    }
                }

                Location aim = target.getLocation().add(0, target.getHeight() * 0.5, 0);
                Vector desired = aim.toVector().subtract(pos.toVector());
                double dist = desired.length();

                if (dist <= 1.6) {
                    World w = pos.getWorld();
                    if (w != null) {
                        w.spawnParticle(Particle.SWEEP_ATTACK, aim, 1, 0, 0, 0, 0);
                        w.spawnParticle(Particle.ELECTRIC_SPARK, aim, 5, 0.2, 0.2, 0.2, 0.1);
                    }
                    target.setNoDamageTicks(0);
                    // 100 tia x 1.2 = 120 sát thương chuẩn tối đa (60 tim), không trừ độ bền giáp
                    dealTrueDamage(target, 1.2, caster);
                    cancel();
                    return;
                }

                desired.normalize();
                vel = vel.normalize().multiply(0.55).add(desired.multiply(0.45)).normalize().multiply(2.4);

                World w = pos.getWorld();
                if (w != null) {
                    for (double step = 0.0; step < 1.0; step += 0.34) {
                        Location p = pos.clone().add(vel.clone().multiply(step));
                        w.spawnParticle(Particle.END_ROD, p, 1, 0, 0, 0, 0);
                        w.spawnParticle(Particle.CRIT, p, 1, 0.03, 0.03, 0.03, 0);
                    }
                    if (ticks % 2 == 0) {
                        w.spawnParticle(Particle.SWEEP_ATTACK, pos, 1, 0, 0, 0, 0);
                    }
                }

                pos.add(vel);
                ticks++;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    // =========================================================================
    // KỸ NĂNG ĐẶC BIỆT KHÁC & BẢO VỆ ĐỘ BỀN GIÁP THƯỢNG CỔ / CẤM KỴ
    // =========================================================================

    private void safelyShredArmor(LivingEntity target, int shredAmount) {
        if (target == null || target.getEquipment() == null || shredAmount <= 0) return;
        for (ItemStack armor : target.getEquipment().getArmorContents()) {
            if (armor == null || armor.getType().isAir()) continue;
            if (!(armor.getItemMeta() instanceof Damageable dmg)) continue;
            int maxDurability = armor.getType().getMaxDurability();
            if (maxDurability <= 0) continue;

            Map<String, Integer> enchMap = getItemEnchants(armor);
            boolean isProtectedTier = enchMap.containsKey("nguyen_phuong")
                    || enchMap.containsKey("tu_thanh")
                    || enchMap.containsKey("cuu_ngu_chi_ton")
                    || enchMap.containsKey("thich_nghi")
                    || enchMap.containsKey("mat_kiem_soat");

            int newDamage = dmg.getDamage() + shredAmount;
            if (isProtectedTier) {
                int maxAllowedDamage = Math.max(0, maxDurability - 5);
                newDamage = Math.min(newDamage, maxAllowedDamage);
            }
            dmg.setDamage(newDamage);
            armor.setItemMeta(dmg);
        }
    }

    private void applyArmorPierceEffect(Player caster, LivingEntity target, int level, double baseDamage) {
        double pierceRatio = Math.min(1.0, 0.60 + (level - 1) * 0.10);
        double truePart = baseDamage * pierceRatio + (level * 2.5);
        dealTrueDamage(target, truePart, caster);

        if (!isOnCooldown(caster, "shred_armor_internal", 1)) {
            safelyShredArmor(target, 2 * level);
        }
        target.getWorld().spawnParticle(Particle.CRIT, target.getLocation().add(0, 1.0, 0), 14, 0.3, 0.3, 0.3, 0.15);
    }

    private void triggerDinhThanThuat(Player caster, LivingEntity target, int durationSec) {
        long until = System.currentTimeMillis() + durationSec * 1000L;
        stunnedUntil.put(target.getUniqueId(), until);
        target.setVelocity(new Vector(0, 0, 0));
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, durationSec * 20, 10, true, false));
        target.addPotionEffect(new PotionEffect(PotionEffectType.MINING_FATIGUE, durationSec * 20, 10, true, false));

        playSoundSafe(caster, "block.beacon.deactivate", 1.6f);
        caster.sendActionBar(Component.text("⛓ [Định Thân Thuật] Khóa cứng " + target.getName() + " trong " + durationSec + "s!", NamedTextColor.GOLD, TextDecoration.BOLD));
        if (target instanceof Player tp) {
            tp.sendActionBar(Component.text("⛓ Bạn đã trúng Định Thân Thuật (" + durationSec + "s)!", NamedTextColor.RED, TextDecoration.BOLD));
        }

        Particle.DustOptions goldDust = new Particle.DustOptions(Color.fromRGB(255, 215, 0), 1.3f);
        new BukkitRunnable() {
            int ticks = 0;
            @Override
            public void run() {
                if (!target.isValid() || target.isDead() || System.currentTimeMillis() >= until || ticks >= durationSec * 20) {
                    stunnedUntil.remove(target.getUniqueId());
                    cancel();
                    return;
                }
                target.setVelocity(new Vector(0, Math.min(0, target.getVelocity().getY()), 0));
                Location c = target.getLocation().add(0, 1.0, 0);
                World w = c.getWorld();
                if (w != null) {
                    for (int i = 0; i < 8; i++) {
                        double angle = (2 * Math.PI * i / 8.0) + (ticks * 0.2);
                        w.spawnParticle(Particle.DUST, c.clone().add(Math.cos(angle) * 0.8, 0, Math.sin(angle) * 0.8), 1, goldDust);
                    }
                }
                ticks += 4;
            }
        }.runTaskTimer(plugin, 0L, 4L);
    }

    private void activateCanDauVan(Player player, int level) {
        if (isOnCooldown(player, "can_dau_van", 12)) return;
        int sec = 4 + level;
        long until = System.currentTimeMillis() + sec * 1000L;
        cloudFlightUntil.put(player.getUniqueId(), until);
        cloudFallSafeUntil.put(player.getUniqueId(), until + 6000L);

        player.setAllowFlight(true);
        player.setFlying(true);
        player.setFlySpeed(0.14f);
        player.setVelocity(player.getEyeLocation().getDirection().normalize().multiply(1.3).setY(0.7));

        playSoundSafe(player, "entity.breeze.wind_burst", 1.2f);
        player.sendActionBar(Component.text("☁ [Cân Đẩu Vân] Đằng vân giá vũ (" + sec + "s)!", NamedTextColor.WHITE, TextDecoration.BOLD));

        new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline() || System.currentTimeMillis() >= cloudFlightUntil.getOrDefault(player.getUniqueId(), 0L)) {
                    cancel();
                    return;
                }
                player.getWorld().spawnParticle(Particle.CLOUD, player.getLocation().subtract(0, 0.2, 0), 14, 0.6, 0.1, 0.6, 0.02);
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    private void fireHoaNhanBeams(Player caster, LivingEntity aimed, int level) {
        Location eye = caster.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        World w = caster.getWorld();
        double range = getLockOnRange(caster);

        playSoundSafe(caster, "entity.blaze.shoot", 1.3f);
        caster.sendActionBar(Component.text("👁 [Hỏa Nhãn Kim Tinh] Song Quang Phá Tà!", NamedTextColor.GOLD, TextDecoration.BOLD));

        Vector right = new Vector(-dir.getZ(), 0, dir.getX()).normalize();
        Location leftEye = eye.clone().add(right.clone().multiply(-0.18));
        Location rightEye = eye.clone().add(right.clone().multiply(0.18));

        for (double d = 1.0; d <= range; d += 1.0) {
            w.spawnParticle(Particle.FLAME, leftEye.clone().add(dir.clone().multiply(d)), 1, 0, 0, 0, 0);
            w.spawnParticle(Particle.SOUL_FIRE_FLAME, rightEye.clone().add(dir.clone().multiply(d)), 1, 0, 0, 0, 0);
        }

        if (aimed != null) {
            aimed.setFireTicks(100);
            aimed.removePotionEffect(PotionEffectType.INVISIBILITY);
            dealTrueDamage(aimed, 6.0 * level, caster);
        }
    }

    private void triggerThuongKhungSlash(Player caster, LivingEntity aimed, int level) {
        Location impact;
        if (aimed != null) {
            impact = aimed.getLocation().clone();
        } else {
            Block b = caster.getTargetBlockExact((int) getLockOnRange(caster));
            impact = (b != null)
                    ? b.getRelative(BlockFace.UP).getLocation().add(0.5, 0, 0.5)
                    : caster.getLocation().add(caster.getLocation().getDirection().setY(0).normalize().multiply(12));
        }

        World w = impact.getWorld();
        if (w == null) return;

        playSoundSafe(caster, "entity.illusioner.prepare_mirror", 0.8f);
        caster.sendActionBar(Component.text("🗡 [Thương Khung] Trảm Thiên Cự Kiếm!", NamedTextColor.AQUA, TextDecoration.BOLD));

        new BukkitRunnable() {
            double height = 18.0;

            @Override
            public void run() {
                if (height <= 0.0) {
                    w.strikeLightningEffect(impact);
                    w.spawnParticle(Particle.SONIC_BOOM, impact.clone().add(0, 1, 0), 3, 1.5, 0.5, 1.5, 0);
                    w.spawnParticle(Particle.EXPLOSION_EMITTER, impact.clone().add(0, 1, 0), 1, 0, 0, 0, 0);
                    playSoundSafe(caster, "entity.warden.sonic_boom", 0.8f);

                    double dmg = 10.0 + level * 5.0;
                    for (Entity e : w.getNearbyEntities(impact, 6.0, 5.0, 6.0)) {
                        if (e instanceof LivingEntity le && le != caster) {
                            le.setVelocity(new Vector(0, 1.15, 0));
                            dealTrueDamage(le, dmg, caster);
                        }
                    }
                    cancel();
                    return;
                }

                Location bladeTip = impact.clone().add(0, height, 0);
                w.spawnParticle(Particle.END_ROD, bladeTip, 25, 0.6, 1.5, 0.6, 0.02);
                w.spawnParticle(Particle.SOUL_FIRE_FLAME, bladeTip.clone().add(0, 2.0, 0), 20, 0.9, 1.5, 0.9, 0.02);
                height -= 3.6;
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void activateCanMon(Player caster, int level) {
        int sec = 8;
        long until = System.currentTimeMillis() + sec * 1000L;
        canMonUntil.put(caster.getUniqueId(), until);

        cleanseNegativeEffects(caster);
        caster.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, sec * 20, level, true, false));
        caster.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, sec * 20, level, true, false));

        playSoundSafe(caster, "block.beacon.activate", 1.2f);
        caster.sendActionBar(Component.text("☯ [Can Môn] Khai mở Bát Quái Cửa Càn (" + sec + "s)!", NamedTextColor.GOLD, TextDecoration.BOLD));

        new BukkitRunnable() {
            int ticks = 0;
            @Override
            public void run() {
                if (!caster.isOnline() || caster.isDead() || System.currentTimeMillis() >= until) {
                    canMonUntil.remove(caster.getUniqueId());
                    cancel();
                    return;
                }
                Location c = caster.getLocation().add(0, 0.3, 0);
                World w = c.getWorld();
                if (w != null) {
                    for (int i = 0; i < 16; i++) {
                        double angle = (2 * Math.PI * i / 16.0) + (ticks * 0.15);
                        Location pLoc = c.clone().add(Math.cos(angle) * 4.5, 0, Math.sin(angle) * 4.5);
                        w.spawnParticle(i % 2 == 0 ? Particle.END_ROD : Particle.FLAME, pLoc, 1, 0, 0, 0, 0);
                    }
                    if (ticks % 10 == 0) {
                        for (Entity e : w.getNearbyEntities(c, 4.5, 3.0, 4.5)) {
                            if (e instanceof LivingEntity le && le != caster) {
                                Vector push = le.getLocation().toVector().subtract(c.toVector());
                                if (push.lengthSquared() < 0.01) push = new Vector(1, 0, 0);
                                le.setVelocity(push.setY(0).normalize().multiply(1.4).setY(0.35));
                                dealTrueDamage(le, 3.0 * level, caster);
                            }
                        }
                    }
                }
                ticks += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    private void triggerCuuNguMajesty(Player caster, int level) {
        Location c = caster.getLocation();
        World w = c.getWorld();
        if (w == null) return;

        playSoundSafe(caster, "entity.ender_dragon.growl", 0.9f);
        w.spawnParticle(Particle.TOTEM_OF_UNDYING, c.clone().add(0, 1.2, 0), 65, 4.0, 1.2, 4.0, 0.15);
        w.spawnParticle(Particle.END_ROD, c.clone().add(0, 1.0, 0), 45, 5.0, 0.5, 5.0, 0.05);

        int debuffTicks = (4 + level) * 20;
        for (Entity e : w.getNearbyEntities(c, 12.0, 6.0, 12.0)) {
            if (e instanceof LivingEntity le && le != caster) {
                le.removePotionEffect(PotionEffectType.STRENGTH);
                le.removePotionEffect(PotionEffectType.SPEED);
                le.removePotionEffect(PotionEffectType.RESISTANCE);
                le.removePotionEffect(PotionEffectType.REGENERATION);
                le.removePotionEffect(PotionEffectType.ABSORPTION);
                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, debuffTicks, 2));
                le.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, debuffTicks, 2));
            }
        }
        caster.sendActionBar(Component.text("👑 [Cửu Ngũ Chí Tôn] Long Uy Chấn Nhiếp 12 Block!", NamedTextColor.GOLD, TextDecoration.BOLD));
    }

    private void launchThanhLongOrb(Player caster, int lvl) {
        Snowball orb = caster.launchProjectile(Snowball.class, caster.getEyeLocation().getDirection().normalize().multiply(1.8));
        orb.getPersistentDataContainer().set(specialProjKey, PersistentDataType.STRING, "THANH_LONG:" + lvl);
        playSoundSafe(caster, "entity.illusioner.cast_spell", 1.3f);
        caster.sendActionBar(Component.text("🐉 [Thanh Long] Quả Cầu Sấm Sét!", NamedTextColor.AQUA, TextDecoration.BOLD));
        new BukkitRunnable() {
            int t = 0;
            @Override
            public void run() {
                if (!orb.isValid() || orb.isDead() || t > 40) { cancel(); return; }
                orb.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, orb.getLocation(), 8, 0.2, 0.2, 0.2, 0.05);
                t++;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private void launchBachHoWave(Player caster, int lvl) {
        Location eye = caster.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        World w = caster.getWorld();
        playSoundSafe(caster, "entity.player.attack.sweep", 0.7f);
        caster.sendActionBar(Component.text("🐅 [Bạch Hổ] Phá Thiên Kiếm Khí!", NamedTextColor.WHITE, TextDecoration.BOLD));

        for (int i = 1; i <= 14 + lvl * 3; i++) {
            Location point = eye.clone().add(dir.clone().multiply(i));
            w.spawnParticle(Particle.SWEEP_ATTACK, point, 2, 0.4, 0.2, 0.4, 0);
            for (Entity e : w.getNearbyEntities(point, 1.8, 1.8, 1.8)) {
                if (e instanceof LivingEntity le && le != caster) {
                    dealTrueDamage(le, 4.5 * lvl, caster);
                }
            }
        }
    }

    private void launchChuTuocFireballs(Player caster, int count) {
        Vector baseDir = caster.getEyeLocation().getDirection().normalize();
        playSoundSafe(caster, "entity.ghast.shoot", 1.1f);
        caster.sendActionBar(Component.text("🔥 [Chu Tước] Hỏa Vũ Phượng Hoàng!", NamedTextColor.GOLD, TextDecoration.BOLD));
        for (int i = 0; i < count; i++) {
            double spread = (i - count / 2.0) * 0.12;
            Vector dir = baseDir.clone().add(new Vector(spread, 0.02, -spread)).normalize();
            Snowball fb = caster.launchProjectile(Snowball.class, dir.multiply(1.7));
            fb.getPersistentDataContainer().set(specialProjKey, PersistentDataType.STRING, "CHU_TUOC:2");
            new BukkitRunnable() {
                int t = 0;
                @Override
                public void run() {
                    if (!fb.isValid() || fb.isDead() || t > 40) { cancel(); return; }
                    fb.getWorld().spawnParticle(Particle.FLAME, fb.getLocation(), 6, 0.15, 0.15, 0.15, 0.02);
                    t++;
                }
            }.runTaskTimer(plugin, 1L, 1L);
        }
    }

    private void triggerKyLanHolyLight(Player caster, int lvl) {
        World w = caster.getWorld();
        Location c = caster.getLocation();
        w.spawnParticle(Particle.END_ROD, c.clone().add(0, 1.5, 0), 45, 3.0, 1.5, 3.0, 0.05);
        playSoundSafe(caster, "block.beacon.power_select", 1.4f);
        AttributeInstance maxHp = caster.getAttribute(Attribute.MAX_HEALTH);
        if (maxHp != null) {
            caster.setHealth(Math.min(maxHp.getValue(), caster.getHealth() + 4.0 * lvl));
        }
        for (Entity e : w.getNearbyEntities(c, 6.0, 4.0, 6.0)) {
            if (e instanceof Player ally && ally != caster) {
                AttributeInstance aHp = ally.getAttribute(Attribute.MAX_HEALTH);
                if (aHp != null) ally.setHealth(Math.min(aHp.getValue(), ally.getHealth() + 3.0 * lvl));
            } else if (e instanceof Monster m) {
                dealTrueDamage(m, 4.0 * lvl, caster);
            }
        }
        caster.sendActionBar(Component.text("✨ [Kỳ Lân] Thánh Quang Hồi Phục!", NamedTextColor.YELLOW, TextDecoration.BOLD));
    }

    private void triggerTuThanhDomain(Player caster, int lvl) {
        World w = caster.getWorld();
        Location c = caster.getLocation();
        w.spawnParticle(Particle.SOUL_FIRE_FLAME, c.clone().add(0, 1, 0), 50, 4.0, 1.0, 4.0, 0.08);
        w.spawnParticle(Particle.SONIC_BOOM, c.clone().add(0, 1, 0), 3, 2.0, 0.5, 2.0, 0);
        playSoundSafe(caster, "entity.ender_dragon.growl", 1.1f);
        for (Entity e : w.getNearbyEntities(c, 9.0, 5.0, 9.0)) {
            if (e instanceof LivingEntity le && le != caster) {
                w.strikeLightningEffect(le.getLocation());
                le.setFireTicks(80);
                le.setFreezeTicks(100);
                dealTrueDamage(le, 5.0 * lvl, caster);
            }
        }
        caster.sendActionBar(Component.text("⚜ [Tứ Thánh Hợp Nhất] Khai mở Lãnh Địa Tứ Tượng!", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD));
    }

    // =========================================================================
    // BỘ THỰC THI TOÀN BỘ HÀNH ĐỘNG CỦA 93 PHÙ PHÉP
    // =========================================================================

    public void executeActions(List<String> actions, Player self, LivingEntity target,
                               Location loc, EntityDamageByEntityEvent damageEvent, ItemStack sourceItem, int level) {
        executeActions(actions, self, target, loc, damageEvent, null, sourceItem, level);
    }

    public void executeActions(List<String> actions, Player self, LivingEntity target,
                               Location loc, EntityDamageByEntityEvent damageEvent,
                               BlockBreakEvent breakEvent, ItemStack sourceItem, int level) {
        if (actions == null || actions.isEmpty()) return;

        for (String raw : actions) {
            String[] parts = raw.split(":");
            String cmd = parts[0].toUpperCase();

            try {
                switch (cmd) {
                    // --- 4 TUYỆT HỌC CẤM KỴ ---
                    case "ATOMIC_DANCE" -> {
                        double radius = (parts.length > 1 ? Double.parseDouble(parts[1]) : 70.0);
                        int tntCount = (parts.length > 2 ? Math.max(120, Integer.parseInt(parts[2])) : 120);
                        Location center = self.getLocation().clone();
                        World w = center.getWorld();

                        playSoundSafe(self, "entity.warden.sonic_boom", 0.6f);
                        playSoundSafe(self, "entity.tnt.primed", 1.0f);
                        self.sendActionBar(Component.text("☢ [Cấm Kỵ] VŨ ĐIỆU NGUYÊN TỬ: " + tntCount + " BOM HẠT NHÂN!", NamedTextColor.DARK_RED, TextDecoration.BOLD));

                        for (int i = 0; i < tntCount; i++) {
                            double angle = (2 * Math.PI * i / tntCount) + ThreadLocalRandom.current().nextDouble(-0.15, 0.15);
                            double rNorm = Math.pow(ThreadLocalRandom.current().nextDouble(), 1.25);
                            double dist = 4.0 + rNorm * (radius - 4.0);

                            double x = center.getX() + Math.cos(angle) * dist;
                            double z = center.getZ() + Math.sin(angle) * dist;
                            // Thả từ độ cao Y+40 với fuseTicks 45 để nổ chuẩn trên mặt đất
                            double spawnY = center.getY() + 39.0 + (i % 6) * 1.1;

                            Location dropLoc = new Location(w, x, spawnY, z);
                            TNTPrimed tnt = w.spawn(dropLoc, TNTPrimed.class);
                            tnt.setSource(self);
                            tnt.setFuseTicks(45);
                            tnt.setYield(11.5f);
                            tnt.setIsIncendiary(false);
                            tnt.setVelocity(new Vector(0, -0.35, 0));
                            tnt.getPersistentDataContainer().set(atomicTntKey, PersistentDataType.STRING, self.getUniqueId().toString());
                        }
                    }

                    case "MYRIAD_SWORDS", "VAN_KIEM_TRIEU_LAI" -> {
                        LivingEntity lockTarget = (target != null) ? target : findTargetInSight(self, getLockOnRange(self));
                        if (lockTarget != null) {
                            triggerCrescentSwordFormation(self, lockTarget);
                        }
                    }

                    case "OUT_OF_CONTROL", "MAT_KIEM_SOAT" -> plugin.getForbiddenManager().triggerOutOfControl(self);

                    // --- 9 PHÙ PHÉP MỚI ---
                    case "OCEAN_EYES" -> {
                        if (self.isInWaterOrRain()) {
                            self.addPotionEffect(new PotionEffect(PotionEffectType.CONDUIT_POWER, 80, level - 1, true, false));
                            self.addPotionEffect(new PotionEffect(PotionEffectType.DOLPHINS_GRACE, 80, 1, true, false));
                            self.addPotionEffect(new PotionEffect(PotionEffectType.WATER_BREATHING, 80, 0, true, false));
                            double rad = 6.0 + level * 2.0;
                            for (Entity e : self.getWorld().getNearbyEntities(self.getLocation(), rad, rad, rad)) {
                                if (e instanceof Monster m) {
                                    self.getWorld().spawnParticle(Particle.NAUTILUS, m.getLocation().add(0, 1, 0), 10, 0.3, 0.3, 0.3, 0.05);
                                    dealTrueDamage(m, 4.0 * level, self);
                                }
                            }
                        }
                    }

                    case "ARMOR_PIERCE" -> {
                        if (target != null) {
                            double base = (damageEvent != null ? damageEvent.getDamage() : 8.0);
                            applyArmorPierceEffect(self, target, level, base);
                        }
                    }

                    case "DINH_THAN_THUAT" -> {
                        int baseSec = (parts.length > 1 ? Integer.parseInt(parts[1]) : 3) + (level - 1);
                        if (target != null) {
                            triggerDinhThanThuat(self, target, baseSec);
                        }
                    }

                    case "THIEN_NHAN_SCAN" -> {
                        LivingEntity aimed = findTargetInSight(self, 50.0);
                        if (aimed != null) {
                            AttributeInstance maxHp = aimed.getAttribute(Attribute.MAX_HEALTH);
                            double max = (maxHp != null ? maxHp.getValue() : 20.0);
                            self.sendActionBar(Component.text("👁 [Thiên Nhãn] " + aimed.getName() + " — Máu: ", NamedTextColor.GOLD)
                                    .append(Component.text(String.format("%.1f / %.1f ❤", aimed.getHealth(), max), NamedTextColor.RED, TextDecoration.BOLD)));
                        }
                    }

                    case "TRUE_SIGHT" -> {
                        double rad = (parts.length > 1 ? Double.parseDouble(parts[1]) : 35.0);
                        for (Entity e : self.getWorld().getNearbyEntities(self.getLocation(), rad, rad, rad)) {
                            if (e instanceof LivingEntity le && le != self) {
                                le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 80, 0, true, false));
                                le.removePotionEffect(PotionEffectType.INVISIBILITY);
                            }
                        }
                    }

                    case "THUONG_KHUNG_SLASH" -> triggerThuongKhungSlash(self, target, level);

                    case "CAN_MON_GATE" -> activateCanMon(self, level);

                    // --- HỒI MÁU, BUFF, DEBUFF, HẠT, ÂM THANH ---
                    case "HEAL" -> {
                        double amount = (parts.length > 1 ? Double.parseDouble(parts[1]) : 2.0) * level;
                        AttributeInstance maxHp = self.getAttribute(Attribute.MAX_HEALTH);
                        if (maxHp != null) {
                            self.setHealth(Math.min(maxHp.getValue(), self.getHealth() + amount));
                        }
                    }

                    case "PARTICLE" -> {
                        if (parts.length >= 2) {
                            Particle p = resolveParticle(parts[1]);
                            int count = (parts.length >= 3) ? Integer.parseInt(parts[2]) : 8;
                            Location pLoc = (target != null ? target.getLocation() : self.getLocation()).add(0, 1.0, 0);
                            if (p != null && pLoc.getWorld() != null) {
                                pLoc.getWorld().spawnParticle(p, pLoc, count, 0.4, 0.4, 0.4, 0.05);
                            }
                        }
                    }

                    case "SOUND" -> {
                        if (parts.length >= 2) playSoundSafe(self, parts[1], 1.1f);
                    }

                    case "ACTIONBAR" -> {
                        if (parts.length >= 2) {
                            String msg = String.join(":", Arrays.copyOfRange(parts, 1, parts.length));
                            self.sendActionBar(LegacyComponentSerializer.legacyAmpersand().deserialize(msg));
                        }
                    }

                    case "POTION_SELF" -> {
                        if (parts.length >= 4) {
                            PotionEffectType type = resolvePotionType(parts[1]);
                            int rawLvl = Integer.parseInt(parts[2]);
                            int rawDur = Integer.parseInt(parts[3]);
                            int amp = (rawLvl >= 200) ? (rawLvl - 1) : Math.max(0, (rawLvl - 1) + (level - 1));
                            int ticks = (rawDur < 20) ? rawDur * 20 : rawDur;
                            if (type != null) {
                                self.addPotionEffect(new PotionEffect(type, ticks, amp, true, false));
                            }
                        }
                    }

                    case "POTION_TARGET" -> {
                        if (target != null && parts.length >= 4) {
                            PotionEffectType type = resolvePotionType(parts[1]);
                            int rawLvl = Integer.parseInt(parts[2]);
                            int rawDur = Integer.parseInt(parts[3]);
                            int amp = Math.max(0, (rawLvl - 1) + (level - 1));
                            int ticks = (rawDur < 20) ? rawDur * 20 : rawDur;
                            if (type != null) {
                                target.addPotionEffect(new PotionEffect(type, ticks, amp));
                            }
                        }
                    }

                    case "CLEANSE" -> cleanseNegativeEffects(self);

                    case "BOOST_BUFFS" -> {
                        for (PotionEffect pe : new ArrayList<>(self.getActivePotionEffects())) {
                            PotionEffectType t = pe.getType();
                            if ((t == PotionEffectType.SPEED || t == PotionEffectType.STRENGTH
                                    || t == PotionEffectType.RESISTANCE || t == PotionEffectType.REGENERATION
                                    || t == PotionEffectType.HASTE) && pe.getAmplifier() < 2) {
                                self.addPotionEffect(new PotionEffect(t, pe.getDuration(), pe.getAmplifier() + 1, true, false));
                            }
                        }
                    }

                    case "UNBREAKABLE" -> {
                        if (sourceItem != null && sourceItem.hasItemMeta()) {
                            ItemMeta m = sourceItem.getItemMeta();
                            if (!m.isUnbreakable()) {
                                m.setUnbreakable(true);
                                sourceItem.setItemMeta(m);
                            }
                        }
                    }

                    case "REPAIR" -> {
                        int amount = (parts.length > 1 ? Integer.parseInt(parts[1]) : 2) * level;
                        if (sourceItem != null && sourceItem.getItemMeta() instanceof Damageable dmg && dmg.hasDamage()) {
                            dmg.setDamage(Math.max(0, dmg.getDamage() - amount));
                            sourceItem.setItemMeta(dmg);
                        }
                    }

                    case "FEED" -> {
                        int food = (parts.length > 1 ? Integer.parseInt(parts[1]) : 2);
                        float sat = (parts.length > 2 ? Float.parseFloat(parts[2]) : 2.0f);
                        self.setFoodLevel(Math.min(20, self.getFoodLevel() + food));
                        self.setSaturation(Math.min(20.0f, self.getSaturation() + sat));
                    }

                    // --- CÁC LỜI NGUYỀN & HIỆU ỨNG BỊ ĐỘNG ĐẶC THÙ ---
                    case "AQUA_CURSE" -> {
                        if (self.isInWaterOrRain()) {
                            self.addPotionEffect(new PotionEffect(PotionEffectType.DOLPHINS_GRACE, 80, 1, true, false));
                            self.addPotionEffect(new PotionEffect(PotionEffectType.WATER_BREATHING, 80, 0, true, false));
                        } else {
                            self.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 80, 0, true, false));
                        }
                    }

                    case "BROKEN_LEG" -> {
                        if (ThreadLocalRandom.current().nextBoolean()) {
                            self.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 2));
                            self.sendActionBar(Component.text("🦴 Trẹo chân! Chậm chạp!", NamedTextColor.RED));
                        } else {
                            self.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, 3));
                            self.sendActionBar(Component.text("⚡ Chạy bạt mạng!", NamedTextColor.YELLOW));
                        }
                    }

                    case "SELF_DAMAGE" -> {
                        double dmg = (parts.length > 1 ? Double.parseDouble(parts[1]) : 3.0);
                        self.damage(dmg);
                    }

                    case "FAKE_DURABILITY" -> {
                        if (sourceItem != null && sourceItem.getItemMeta() instanceof Damageable dmg) {
                            dmg.setDamage(dmg.getDamage() + 25);
                            sourceItem.setItemMeta(dmg);
                            if (ThreadLocalRandom.current().nextDouble() < 0.02) {
                                sourceItem.setAmount(0);
                                self.sendMessage("§c💥 Đồ Fake đã vỡ vụn!");
                            }
                        }
                    }

                    case "SELF_DESTRUCT" -> {
                        if (sourceItem != null) {
                            sourceItem.setAmount(0);
                            self.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, self.getLocation().add(0, 1, 0), 1, 0, 0, 0, 0);
                            playSoundSafe(self, "entity.generic.explode", 1.0f);
                            self.sendMessage("§4💥 Vật phẩm Tự Hủy đã phát nổ biến mất!");
                        }
                    }

                    case "DROP_HAND" -> {
                        ItemStack hand = self.getInventory().getItemInMainHand();
                        if (!hand.getType().isAir()) {
                            self.getWorld().dropItemNaturally(self.getLocation(), hand.clone());
                            self.getInventory().setItemInMainHand(null);
                            self.sendActionBar(Component.text("💦 Trượt tay đánh rơi vũ khí!", NamedTextColor.RED));
                        }
                    }

                    case "SELF_LIGHTNING" -> self.getWorld().strikeLightning(self.getLocation());

                    case "GHAST_SCREAM" -> {
                        playSoundSafe(self, "entity.ghast.scream", 1.0f);
                        Bukkit.broadcast(Component.text("😱 [" + self.getName() + "]: Á á á! Cứu tôi với, tôi đang bị đánh!", NamedTextColor.YELLOW));
                    }

                    case "INSTANT_DEATH" -> {
                        self.sendMessage("§4☠ Lời nguyền Tự Die đã kích hoạt!");
                        self.setHealth(0.0);
                    }

                    case "PULL_MOBS" -> {
                        double rad = (parts.length > 1 ? Double.parseDouble(parts[1]) : 12.0);
                        for (Entity e : self.getWorld().getNearbyEntities(self.getLocation(), rad, 6.0, rad)) {
                            if (e instanceof Monster m) {
                                Vector pull = self.getLocation().toVector().subtract(m.getLocation().toVector());
                                if (pull.lengthSquared() > 0.1) {
                                    m.setVelocity(pull.normalize().multiply(1.1).setY(0.3));
                                }
                            }
                        }
                    }

                    case "RANDOM_TP" -> {
                        double rad = (parts.length > 1 ? Double.parseDouble(parts[1]) : 8.0);
                        double dx = ThreadLocalRandom.current().nextDouble(-rad, rad);
                        double dz = ThreadLocalRandom.current().nextDouble(-rad, rad);
                        Location dest = self.getLocation().clone().add(dx, 0, dz);
                        dest.setY(self.getWorld().getHighestBlockYAt(dest) + 1);
                        self.teleport(dest);
                        playSoundSafe(self, "entity.enderman.teleport", 1.1f);
                    }

                    case "SELF_IGNITE" -> {
                        int ticks = (parts.length > 1 ? Integer.parseInt(parts[1]) : 60);
                        self.setFireTicks(ticks);
                    }

                    // --- CHIẾN ĐẤU & SÁT THƯƠNG ---
                    case "RANDOM_DAMAGE" -> {
                        double min = (parts.length > 1 ? Double.parseDouble(parts[1]) : 1.0);
                        double max = (parts.length > 2 ? Double.parseDouble(parts[2]) : 12.0);
                        double rolled = ThreadLocalRandom.current().nextDouble(min, max);
                        if (damageEvent != null) damageEvent.setDamage(rolled);
                    }

                    case "LIGHTNING_EFFECT" -> {
                        if (target != null) target.getWorld().strikeLightningEffect(target.getLocation());
                    }

                    case "TRUE_DAMAGE" -> {
                        double dmg = (parts.length > 1 ? Double.parseDouble(parts[1]) : 4.0) * (1.0 + (level - 1) * 0.35);
                        if (target != null) dealTrueDamage(target, dmg, self);
                    }

                    case "CLEAVE" -> {
                        double rad = (parts.length > 1 ? Double.parseDouble(parts[1]) : 3.5) + (level - 1) * 0.8;
                        double dmg = (parts.length > 2 ? Double.parseDouble(parts[2]) : 4.0) * (1.0 + (level - 1) * 0.3);
                        Location c = (target != null ? target.getLocation() : self.getLocation());
                        for (Entity e : c.getWorld().getNearbyEntities(c, rad, 3.0, rad)) {
                            if (e instanceof LivingEntity le && le != self && le != target) {
                                dealExtraDamage(le, dmg, self, null);
                            }
                        }
                    }

                    case "SAFE_EXPLODE" -> {
                        double rad = (parts.length > 1 ? Double.parseDouble(parts[1]) : 2.5) + (level - 1) * 0.5;
                        double dmg = (parts.length > 2 ? Double.parseDouble(parts[2]) : 4.0) * (1.0 + (level - 1) * 0.3);
                        Location c = (target != null ? target.getLocation() : self.getLocation());
                        c.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, c.clone().add(0, 1, 0), 1, 0, 0, 0, 0);
                        playSoundSafe(self, "entity.generic.explode", 1.1f);
                        for (Entity e : c.getWorld().getNearbyEntities(c, rad, rad, rad)) {
                            if (e instanceof LivingEntity le && le != self) {
                                dealExtraDamage(le, dmg, self, null);
                            }
                        }
                    }

                    case "REFLECT_DAMAGE" -> {
                        double ratio = (parts.length > 1 ? Double.parseDouble(parts[1]) : 0.50) + (level - 1) * 0.15;
                        double incoming = (damageEvent != null ? damageEvent.getDamage() : 4.0);
                        if (target != null) dealExtraDamage(target, incoming * ratio, self, null);
                    }

                    case "FREEZE" -> {
                        int ticks = (parts.length > 1 ? Integer.parseInt(parts[1]) : 140) + (level - 1) * 30;
                        if (target != null) {
                            target.setFreezeTicks(ticks);
                            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, level));
                        }
                    }

                    case "IGNITE" -> {
                        int ticks = (parts.length > 1 ? Integer.parseInt(parts[1]) : 80) + (level - 1) * 20;
                        if (target != null) target.setFireTicks(ticks);
                    }

                    case "SONIC_BOOM" -> {
                        double dmg = (parts.length > 1 ? Double.parseDouble(parts[1]) : 6.0) + (level - 1) * 2.5;
                        if (target != null) {
                            Location start = self.getEyeLocation();
                            Vector dir = target.getEyeLocation().toVector().subtract(start.toVector());
                            double dist = dir.length();
                            dir.normalize();
                            for (double d = 1.0; d < dist; d += 1.2) {
                                start.getWorld().spawnParticle(Particle.SONIC_BOOM, start.clone().add(dir.clone().multiply(d)), 1, 0, 0, 0, 0);
                            }
                            playSoundSafe(self, "entity.warden.sonic_boom", 1.0f);
                            dealTrueDamage(target, dmg, self);
                        }
                    }

                    case "STEAL_XP" -> {
                        int xp = (parts.length > 1 ? Integer.parseInt(parts[1]) : 15) * level;
                        self.giveExp(xp);
                        if (target instanceof Player tp) {
                            tp.giveExp(-Math.min(tp.getTotalExperience(), xp));
                        }
                    }

                    case "LIFESTEAL" -> {
                        double ratio = (parts.length > 1 ? Double.parseDouble(parts[1]) : 0.25) + (level - 1) * 0.08;
                        double dealt = (damageEvent != null ? damageEvent.getDamage() : 4.0);
                        AttributeInstance maxHp = self.getAttribute(Attribute.MAX_HEALTH);
                        if (maxHp != null) {
                            self.setHealth(Math.min(maxHp.getValue(), self.getHealth() + dealt * ratio));
                        }
                    }

                    case "STEAL_ITEM" -> {
                        if (target instanceof Player tp) {
                            ItemStack[] contents = tp.getInventory().getContents();
                            List<Integer> validSlots = new ArrayList<>();
                            for (int i = 0; i < contents.length; i++) {
                                if (contents[i] != null && !contents[i].getType().isAir() && !isSoulbound(contents[i])) {
                                    validSlots.add(i);
                                }
                            }
                            if (!validSlots.isEmpty()) {
                                int slot = validSlots.get(ThreadLocalRandom.current().nextInt(validSlots.size()));
                                ItemStack stolen = contents[slot].clone();
                                tp.getInventory().setItem(slot, null);
                                self.getInventory().addItem(stolen);
                                self.sendMessage("§e🕵 Bạn đã trộm được §f" + stolen.getType().name() + " §etừ " + tp.getName() + "!");
                            }
                        }
                    }

                    case "SWAP_POS" -> {
                        if (target != null) {
                            Location l1 = self.getLocation().clone();
                            Location l2 = target.getLocation().clone();
                            self.teleport(l2);
                            target.teleport(l1);
                            target.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 60, 0));
                            playSoundSafe(self, "entity.enderman.teleport", 1.2f);
                        }
                    }

                    case "BLACK_HOLE" -> {
                        double rad = (parts.length > 1 ? Double.parseDouble(parts[1]) : 6.0) + (level - 1) * 1.2;
                        int sec = (parts.length > 2 ? Integer.parseInt(parts[2]) : 3) + (level - 1);
                        Location center = (target != null ? target.getLocation() : self.getLocation()).clone();
                        World w = center.getWorld();
                        new BukkitRunnable() {
                            int ticks = 0;
                            @Override
                            public void run() {
                                if (ticks >= sec * 20) { cancel(); return; }
                                w.spawnParticle(Particle.PORTAL, center.clone().add(0, 1, 0), 40, rad * 0.4, 0.8, rad * 0.4, 0.2);
                                for (Entity e : w.getNearbyEntities(center, rad, 5.0, rad)) {
                                    if (e instanceof LivingEntity le && le != self) {
                                        Vector pull = center.toVector().subtract(le.getLocation().toVector());
                                        if (pull.lengthSquared() > 0.1) {
                                            le.setVelocity(pull.normalize().multiply(0.8).setY(0.15));
                                        }
                                        if (ticks % 20 == 0) dealTrueDamage(le, 2.5 * level, self);
                                    }
                                }
                                ticks += 5;
                            }
                        }.runTaskTimer(plugin, 0L, 5L);
                    }

                    case "EXECUTE" -> {
                        double threshold = (parts.length > 1 ? Double.parseDouble(parts[1]) : 0.15) + (level - 1) * 0.05;
                        if (target != null) {
                            AttributeInstance maxHp = target.getAttribute(Attribute.MAX_HEALTH);
                            if (maxHp != null && target.getHealth() / maxHp.getValue() <= threshold) {
                                dealTrueDamage(target, 9999.0, self);
                                self.sendActionBar(Component.text("💀 [Trảm Hồn] Kết liễu mục tiêu!", NamedTextColor.DARK_RED, TextDecoration.BOLD));
                            }
                        }
                    }

                    case "SHRED_ARMOR" -> {
                        // Đã cân bằng: giảm mạnh mức trừ độ bền (3 x cấp, tối đa 15) + hồi chiêu 1.5s + bảo vệ giáp Thượng Cổ/Cấm Kỵ
                        if (target != null && !isOnCooldown(self, "shred_armor_internal", 1)) {
                            safelyShredArmor(target, 3 * level);
                        }
                    }

                    case "STRIP_BUFFS" -> {
                        if (target != null) {
                            target.removePotionEffect(PotionEffectType.RESISTANCE);
                            target.removePotionEffect(PotionEffectType.ABSORPTION);
                        }
                    }

                    case "BACH_HO_DASH_CLEAVE" -> {
                        Vector dash = self.getLocation().getDirection().setY(0).normalize().multiply(0.9);
                        self.setVelocity(dash.setY(0.2));
                        if (target != null) {
                            dealExtraDamage(target, 3.0 * level, self, damageEvent);
                        }
                    }

                    case "SWORD_BARRAGE" -> {
                        int count = (parts.length > 1 ? Integer.parseInt(parts[1]) : 15) + (level - 1) * 5;
                        double dmg = (parts.length > 2 ? Double.parseDouble(parts[2]) : 6.0);
                        if (target != null) {
                            new BukkitRunnable() {
                                int i = 0;
                                @Override
                                public void run() {
                                    if (!self.isOnline() || !target.isValid() || target.isDead() || i >= count) {
                                        cancel();
                                        return;
                                    }
                                    Location spawn = self.getEyeLocation().add(
                                            ThreadLocalRandom.current().nextDouble(-1.5, 1.5),
                                            ThreadLocalRandom.current().nextDouble(0.2, 1.5),
                                            ThreadLocalRandom.current().nextDouble(-1.5, 1.5)
                                    );
                                    Vector dir = target.getEyeLocation().toVector().subtract(spawn.toVector()).normalize();
                                    Arrow arrow = self.getWorld().spawnArrow(spawn, dir, 2.5f, 0f);
                                    arrow.setShooter(self);
                                    arrow.setDamage(dmg);
                                    arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                                    i++;
                                }
                            }.runTaskTimer(plugin, 0L, 2L);
                        }
                    }

                    // --- KỸ NĂNG DI CHUYỂN & PHÁP THUẬT CHỦ ĐỘNG ---
                    case "DASH" -> {
                        double power = (parts.length > 1 ? Double.parseDouble(parts[1]) : 1.7) + (level - 1) * 0.35;
                        Vector dir = self.getLocation().getDirection().normalize().multiply(power);
                        self.setVelocity(dir.setY(Math.max(0.45, dir.getY())));
                    }

                    case "BLINK" -> {
                        double dist = (parts.length > 1 ? Double.parseDouble(parts[1]) : 10.0) + (level - 1) * 3.0;
                        Block b = self.getTargetBlockExact((int) dist);
                        Location dest = (b != null)
                                ? b.getRelative(BlockFace.UP).getLocation().add(0.5, 0, 0.5)
                                : self.getLocation().add(self.getLocation().getDirection().normalize().multiply(dist));
                        dest.setYaw(self.getLocation().getYaw());
                        dest.setPitch(self.getLocation().getPitch());
                        self.teleport(dest);
                        playSoundSafe(self, "entity.enderman.teleport", 1.2f);
                    }

                    case "TELEPORT_BEHIND" -> {
                        if (target != null) {
                            Vector back = target.getLocation().getDirection().setY(0).normalize().multiply(-1.6);
                            Location dest = target.getLocation().add(back);
                            dest.setYaw(target.getLocation().getYaw());
                            self.teleport(dest);
                            playSoundSafe(self, "entity.enderman.teleport", 1.2f);
                        }
                    }

                    case "DRAGON_BREATH" -> {
                        int ticks = (parts.length > 1 ? Integer.parseInt(parts[1]) : 80) + (level - 1) * 20;
                        Block b = self.getTargetBlockExact(16);
                        Location spawnLoc = (b != null)
                                ? b.getRelative(BlockFace.UP).getLocation().add(0.5, 0.2, 0.5)
                                : self.getLocation().add(self.getLocation().getDirection().normalize().multiply(6));
                        AreaEffectCloud cloud = spawnLoc.getWorld().spawn(spawnLoc, AreaEffectCloud.class);
                        cloud.setSource(self);
                        cloud.setParticle(Particle.DRAGON_BREATH);
                        cloud.setRadius(3.5f + level * 0.5f);
                        cloud.setDuration(ticks);
                        cloud.addCustomEffect(new PotionEffect(PotionEffectType.INSTANT_DAMAGE, 1, level - 1), true);
                    }

                    case "MULTI_SHOT" -> {
                        int count = (parts.length > 1 ? Integer.parseInt(parts[1]) : 2) + (level - 1);
                        Vector baseDir = self.getEyeLocation().getDirection().normalize();
                        for (int i = 0; i < count; i++) {
                            double spread = (i - count / 2.0) * 0.08;
                            Vector dir = baseDir.clone().add(new Vector(spread, 0.02, -spread)).normalize();
                            Arrow arrow = self.launchProjectile(Arrow.class, dir.multiply(2.4));
                            arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                        }
                    }

                    // --- BỊ ĐỘNG VÙNG & MÔI TRƯỜNG ---
                    case "WATER_BUFF" -> {
                        if (self.isInWaterOrRain() && parts.length >= 4) {
                            PotionEffectType type = resolvePotionType(parts[1]);
                            int amp = Math.max(0, (Integer.parseInt(parts[2]) - 1) + (level - 1));
                            int ticks = Integer.parseInt(parts[3]);
                            if (type != null) self.addPotionEffect(new PotionEffect(type, ticks, amp, true, false));
                        }
                    }

                    case "UNDERGROUND_BUFF" -> {
                        if (parts.length >= 5) {
                            double maxY = Double.parseDouble(parts[1]);
                            if (self.getLocation().getY() <= maxY) {
                                PotionEffectType type = resolvePotionType(parts[2]);
                                int amp = Math.max(0, (Integer.parseInt(parts[3]) - 1) + (level - 1));
                                int ticks = Integer.parseInt(parts[4]);
                                if (type != null) self.addPotionEffect(new PotionEffect(type, ticks, amp, true, false));
                            }
                        }
                    }

                    case "SCAN_GLOW" -> {
                        double rad = (parts.length > 1 ? Double.parseDouble(parts[1]) : 20.0) + (level - 1) * 5.0;
                        int ticks = (parts.length > 2 ? Integer.parseInt(parts[2]) : 80);
                        for (Entity e : self.getWorld().getNearbyEntities(self.getLocation(), rad, rad, rad)) {
                            if (e instanceof LivingEntity le && le != self) {
                                le.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, ticks, 0, true, false));
                            }
                        }
                    }

                    case "FIRE_AURA" -> {
                        double rad = (parts.length > 1 ? Double.parseDouble(parts[1]) : 3.0) + (level - 1) * 0.7;
                        int fireTicks = (parts.length > 2 ? Integer.parseInt(parts[2]) : 60);
                        double dmg = (parts.length > 3 ? Double.parseDouble(parts[3]) : 1.0) * level;
                        self.getWorld().spawnParticle(Particle.FLAME, self.getLocation().add(0, 0.5, 0), 15, rad * 0.5, 0.2, rad * 0.5, 0.02);
                        for (Entity e : self.getWorld().getNearbyEntities(self.getLocation(), rad, 3.0, rad)) {
                            if (e instanceof LivingEntity le && le != self) {
                                le.setFireTicks(fireTicks);
                                dealExtraDamage(le, dmg, self, null);
                            }
                        }
                    }

                    // --- ĐÀO MỎ & NÔNG NGHIỆP ---
                    case "TUNNEL_1X2" -> {
                        int len = (parts.length > 1 ? Integer.parseInt(parts[1]) : 5) + (level - 1) * 2;
                        Block start = self.getTargetBlockExact(6);
                        if (start != null) {
                            BlockFace face = self.getFacing();
                            miningGuard.add(self.getUniqueId());
                            try {
                                for (int i = 0; i < len; i++) {
                                    Block b1 = start.getRelative(face, i);
                                    Block b2 = b1.getRelative(BlockFace.UP);
                                    if (!b1.getType().isAir() && b1.getType() != Material.BEDROCK) b1.breakNaturally(sourceItem);
                                    if (!b2.getType().isAir() && b2.getType() != Material.BEDROCK) b2.breakNaturally(sourceItem);
                                }
                            } finally {
                                miningGuard.remove(self.getUniqueId());
                            }
                        }
                    }

                    case "MINE_3X3" -> {
                        if (loc == null || loc.getWorld() == null) break;
                        miningGuard.add(self.getUniqueId());
                        try {
                            Block center = loc.getBlock();
                            for (int dx = -1; dx <= 1; dx++) {
                                for (int dy = -1; dy <= 1; dy++) {
                                    for (int dz = -1; dz <= 1; dz++) {
                                        if (dx == 0 && dy == 0 && dz == 0) continue;
                                        Block b = center.getRelative(dx, dy, dz);
                                        if (!b.getType().isAir() && b.getType().getHardness() >= 0 && b.getType() != Material.BEDROCK) {
                                            b.breakNaturally(sourceItem);
                                        }
                                    }
                                }
                            }
                        } finally {
                            miningGuard.remove(self.getUniqueId());
                        }
                    }

                    case "VEIN_MINE" -> {
                        if (loc == null || loc.getWorld() == null) break;
                        int limit = (parts.length > 1 ? Integer.parseInt(parts[1]) : 16) * level;
                        Block start = loc.getBlock();
                        Material targetMat = start.getType();
                        if (!targetMat.name().endsWith("_ORE") && !targetMat.name().endsWith("_LOG")) break;

                        miningGuard.add(self.getUniqueId());
                        try {
                            Queue<Block> queue = new ArrayDeque<>();
                            Set<Block> visited = new HashSet<>();
                            queue.add(start);
                            visited.add(start);
                            int count = 0;
                            while (!queue.isEmpty() && count < limit) {
                                Block cur = queue.poll();
                                if (cur != start) {
                                    cur.breakNaturally(sourceItem);
                                }
                                count++;
                                for (int dx = -1; dx <= 1; dx++) {
                                    for (int dy = -1; dy <= 1; dy++) {
                                        for (int dz = -1; dz <= 1; dz++) {
                                            Block nb = cur.getRelative(dx, dy, dz);
                                            if (!visited.contains(nb) && nb.getType() == targetMat) {
                                                visited.add(nb);
                                                queue.add(nb);
                                            }
                                        }
                                    }
                                }
                            }
                        } finally {
                            miningGuard.remove(self.getUniqueId());
                        }
                    }

                    case "HARVEST_3X3" -> {
                        if (loc == null || loc.getWorld() == null) break;
                        Block center = loc.getBlock();
                        for (int dx = -1; dx <= 1; dx++) {
                            for (int dz = -1; dz <= 1; dz++) {
                                Block b = center.getRelative(dx, 0, dz);
                                if (b.getBlockData() instanceof org.bukkit.block.data.Ageable ageable) {
                                    if (ageable.getAge() >= ageable.getMaximumAge()) {
                                        b.breakNaturally(sourceItem);
                                        b.setType(b.getType());
                                    }
                                }
                            }
                        }
                    }

                    case "GAMBLE_ORE" -> {
                        if (breakEvent == null) break;
                        Material mat = breakEvent.getBlock().getType();
                        if (!mat.name().endsWith("_ORE") && mat != Material.ANCIENT_DEBRIS) break;
                        breakEvent.setDropItems(false);
                        double r = ThreadLocalRandom.current().nextDouble(100.0);
                        Location dLoc = breakEvent.getBlock().getLocation().add(0.5, 0.5, 0.5);
                        if (r < 6.0) {
                            dLoc.getWorld().dropItemNaturally(dLoc, new ItemStack(toOreBlock(mat), 1));
                            self.sendActionBar(Component.text("🎰 Hên Xui: NỔ HŨ NGUYÊN KHỐI!", NamedTextColor.GOLD, TextDecoration.BOLD));
                        } else if (r < 26.0) {
                            dLoc.getWorld().dropItemNaturally(dLoc, new ItemStack(toSmeltedItem(mat), 2));
                            self.sendActionBar(Component.text("✨ Hên Xui: Ra 2 phôi nung sẵn!", NamedTextColor.GREEN));
                        } else if (r < 70.0) {
                            dLoc.getWorld().dropItemNaturally(dLoc, new ItemStack(toSmeltedItem(mat), 1));
                        } else {
                            self.sendActionBar(Component.text("💨 Hên Xui: Mất trắng!", NamedTextColor.RED));
                        }
                    }

                    case "AUTO_SMELT" -> {
                        if (breakEvent == null) break;
                        Material mat = breakEvent.getBlock().getType();
                        Material smelted = toSmeltedItem(mat);
                        if (smelted != mat) {
                            breakEvent.setDropItems(false);
                            ItemStack drop = new ItemStack(smelted, 1);
                            if (self.getInventory().firstEmpty() != -1) {
                                self.getInventory().addItem(drop);
                            } else {
                                breakEvent.getBlock().getWorld().dropItemNaturally(breakEvent.getBlock().getLocation(), drop);
                            }
                        }
                    }

                    case "MAGNET" -> {
                        if (breakEvent == null) break;
                        Location bLoc = breakEvent.getBlock().getLocation().add(0.5, 0.5, 0.5);
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            for (Entity e : bLoc.getWorld().getNearbyEntities(bLoc, 2.5, 2.5, 2.5)) {
                                if (e instanceof Item itemEntity) {
                                    HashMap<Integer, ItemStack> left = self.getInventory().addItem(itemEntity.getItemStack());
                                    if (left.isEmpty()) itemEntity.remove();
                                }
                            }
                        });
                    }

                    case "BLOCKIFY" -> {
                        if (breakEvent == null) break;
                        double chance = (parts.length > 1 ? Double.parseDouble(parts[1]) : 0.15) * level;
                        Material mat = breakEvent.getBlock().getType();
                        if (mat.name().endsWith("_ORE") && ThreadLocalRandom.current().nextDouble() < chance) {
                            breakEvent.setDropItems(false);
                            breakEvent.getBlock().getWorld().dropItemNaturally(breakEvent.getBlock().getLocation(), new ItemStack(toOreBlock(mat)));
                        }
                    }

                    case "MIDAS_TOUCH" -> {
                        if (breakEvent != null && ThreadLocalRandom.current().nextDouble() < 0.08 * level) {
                            ItemStack gold = ThreadLocalRandom.current().nextBoolean()
                                    ? new ItemStack(Material.GOLD_INGOT)
                                    : new ItemStack(Material.GOLDEN_APPLE);
                            breakEvent.getBlock().getWorld().dropItemNaturally(breakEvent.getBlock().getLocation(), gold);
                        }
                    }

                    case "VAPORIZE_DROP" -> {
                        double chance = (parts.length > 1 ? Double.parseDouble(parts[1]) : 0.20);
                        if (breakEvent != null && ThreadLocalRandom.current().nextDouble() < chance) {
                            breakEvent.setDropItems(false);
                        }
                    }

                    case "ROT_DROP" -> {
                        double chance = (parts.length > 1 ? Double.parseDouble(parts[1]) : 0.25);
                        if (breakEvent != null && ThreadLocalRandom.current().nextDouble() < chance) {
                            breakEvent.setDropItems(false);
                            breakEvent.getBlock().getWorld().dropItemNaturally(breakEvent.getBlock().getLocation(), new ItemStack(Material.DIRT));
                        }
                    }

                    case "DOUBLE_DROP" -> {
                        double chance = (parts.length > 1 ? Double.parseDouble(parts[1]) : 0.20) * level;
                        if (breakEvent != null && ThreadLocalRandom.current().nextDouble() < chance) {
                            for (ItemStack drop : breakEvent.getBlock().getDrops(sourceItem)) {
                                breakEvent.getBlock().getWorld().dropItemNaturally(breakEvent.getBlock().getLocation(), drop);
                            }
                        }
                    }

                    case "EXP_BOOST" -> {
                        int xp = (parts.length > 1 ? Integer.parseInt(parts[1]) : 2) * level;
                        self.giveExp(xp);
                    }

                    // --- HỒI SINH ---
                    case "REVIVE" -> {
                        double pct = (parts.length > 1 ? Double.parseDouble(parts[1]) : 0.50);
                        AttributeInstance maxHp = self.getAttribute(Attribute.MAX_HEALTH);
                        if (maxHp != null) {
                            self.setHealth(Math.min(maxHp.getValue(), maxHp.getValue() * pct));
                        }
                        self.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 2));
                        self.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 200, 0));
                        self.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, self.getLocation().add(0, 1, 0), 35, 0.5, 0.5, 0.5, 0.2);
                        playSoundSafe(self, "item.totem.use", 1.0f);
                    }

                    case "PHOENIX_SHOCKWAVE" -> {
                        double rad = (parts.length > 1 ? Double.parseDouble(parts[1]) : 10.0);
                        double dmg = (parts.length > 2 ? Double.parseDouble(parts[2]) : 12.0);
                        World w = self.getWorld();
                        w.spawnParticle(Particle.FLAME, self.getLocation().add(0, 1, 0), 90, 2.0, 1.0, 2.0, 0.15);
                        playSoundSafe(self, "entity.ender_dragon.growl", 1.2f);
                        for (Entity e : w.getNearbyEntities(self.getLocation(), rad, 5.0, rad)) {
                            if (e instanceof LivingEntity le && le != self) {
                                Vector push = le.getLocation().toVector().subtract(self.getLocation().toVector());
                                if (push.lengthSquared() < 0.01) push = new Vector(1, 0, 0);
                                le.setVelocity(push.setY(0).normalize().multiply(2.0).setY(0.6));
                                dealExtraDamage(le, dmg, self, null);
                            }
                        }
                        self.sendActionBar(Component.text("🔥 [Nguyên Phượng] Phượng Hoàng Niết Bàn Tái Sinh!", NamedTextColor.GOLD, TextDecoration.BOLD));
                    }

                    default -> {
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }

    // =========================================================================
    // HÀM TIỆN ÍCH NỘI BỘ
    // =========================================================================

    private void cleanseNegativeEffects(Player player) {
        for (PotionEffect pe : player.getActivePotionEffects()) {
            PotionEffectType t = pe.getType();
            if (t == PotionEffectType.POISON || t == PotionEffectType.WITHER
                    || t == PotionEffectType.SLOWNESS || t == PotionEffectType.WEAKNESS
                    || t == PotionEffectType.BLINDNESS || t == PotionEffectType.NAUSEA
                    || t == PotionEffectType.MINING_FATIGUE || t == PotionEffectType.HUNGER
                    || t == PotionEffectType.LEVITATION) {
                player.removePotionEffect(t);
            }
        }
    }

    private Material toSmeltedItem(Material blockMat) {
        return switch (blockMat) {
            case IRON_ORE, DEEPSLATE_IRON_ORE -> Material.IRON_INGOT;
            case GOLD_ORE, DEEPSLATE_GOLD_ORE, NETHER_GOLD_ORE -> Material.GOLD_INGOT;
            case COPPER_ORE, DEEPSLATE_COPPER_ORE -> Material.COPPER_INGOT;
            case DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE -> Material.DIAMOND;
            case EMERALD_ORE, DEEPSLATE_EMERALD_ORE -> Material.EMERALD;
            case COAL_ORE, DEEPSLATE_COAL_ORE -> Material.COAL;
            case REDSTONE_ORE, DEEPSLATE_REDSTONE_ORE -> Material.REDSTONE;
            case LAPIS_ORE, DEEPSLATE_LAPIS_ORE -> Material.LAPIS_LAZULI;
            case ANCIENT_DEBRIS -> Material.NETHERITE_SCRAP;
            case COBBLESTONE -> Material.STONE;
            case SAND, RED_SAND -> Material.GLASS;
            default -> blockMat;
        };
    }

    private Material toOreBlock(Material blockMat) {
        return switch (blockMat) {
            case IRON_ORE, DEEPSLATE_IRON_ORE -> Material.IRON_BLOCK;
            case GOLD_ORE, DEEPSLATE_GOLD_ORE, NETHER_GOLD_ORE -> Material.GOLD_BLOCK;
            case COPPER_ORE, DEEPSLATE_COPPER_ORE -> Material.COPPER_BLOCK;
            case DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE -> Material.DIAMOND_BLOCK;
            case EMERALD_ORE, DEEPSLATE_EMERALD_ORE -> Material.EMERALD_BLOCK;
            case COAL_ORE, DEEPSLATE_COAL_ORE -> Material.COAL_BLOCK;
            case REDSTONE_ORE, DEEPSLATE_REDSTONE_ORE -> Material.REDSTONE_BLOCK;
            case LAPIS_ORE, DEEPSLATE_LAPIS_ORE -> Material.LAPIS_BLOCK;
            default -> blockMat;
        };
    }

    private void dealExtraDamage(LivingEntity target, double extraDamage, Player attacker, EntityDamageByEntityEvent currentEvent) {
        if (target == null || !target.isValid() || target.isDead()) return;
        if (currentEvent != null && currentEvent.getEntity().equals(target)) {
            currentEvent.setDamage(currentEvent.getDamage() + extraDamage);
        } else {
            target.setNoDamageTicks(0);
            target.damage(extraDamage, attacker);
        }
    }

    private void dealTrueDamage(LivingEntity target, double trueDamage, Player attacker) {
        if (target == null || !target.isValid() || target.isDead()) return;
        double nextHp = Math.max(0.0, target.getHealth() - trueDamage);
        if (nextHp <= 0.0) {
            target.setNoDamageTicks(0);
            target.damage(9999.0, attacker);
        } else {
            target.setHealth(nextHp);
            target.getWorld().spawnParticle(Particle.DAMAGE_INDICATOR, target.getLocation().add(0, 1.0, 0), 6, 0.3, 0.3, 0.3, 0.1);
        }
    }

    private boolean isOnCooldown(Player player, String key, int cooldownSeconds) {
        if (cooldownSeconds <= 0) return false;
        Map<String, Long> map = cooldowns.computeIfAbsent(player.getUniqueId(), k -> new HashMap<>());
        long now = System.currentTimeMillis();
        long expire = map.getOrDefault(key, 0L);
        if (now < expire) return true;
        map.put(key, now + cooldownSeconds * 1000L);
        return false;
    }

    private LivingEntity findTargetInSight(Player player, double maxRange) {
        Location eye = player.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        LivingEntity closest = null;
        double bestScore = Double.MAX_VALUE;

        for (Entity e : player.getWorld().getNearbyEntities(eye, maxRange, maxRange, maxRange)) {
            if (!(e instanceof LivingEntity le) || le == player || le.isDead()) continue;
            Vector toEntity = le.getLocation().add(0, le.getHeight() * 0.5, 0).toVector().subtract(eye.toVector());
            double dist = toEntity.length();
            if (dist > maxRange || dist < 0.1) continue;
            double angle = dir.angle(toEntity.normalize());
            if (angle < 0.55) {
                double score = dist * (1.0 + angle * 2.0);
                if (score < bestScore) {
                    bestScore = score;
                    closest = le;
                }
            }
        }
        return closest;
    }

    private LivingEntity findNearestEnemy(Player caster, Location center, double maxRange) {
        if (center.getWorld() == null) return null;
        LivingEntity nearest = null;
        double minDistSq = maxRange * maxRange;
        for (Entity e : center.getWorld().getNearbyEntities(center, maxRange, maxRange, maxRange)) {
            if (!(e instanceof LivingEntity le) || le == caster || le.isDead()) continue;
            double dSq = le.getLocation().distanceSquared(center);
            if (dSq < minDistSq) {
                minDistSq = dSq;
                nearest = le;
            }
        }
        return nearest;
    }

    private PotionEffectType resolvePotionType(String rawName) {
        NamespacedKey key = NamespacedKey.minecraft(rawName.toLowerCase());
        PotionEffectType byReg = Registry.POTION_EFFECT_TYPE.get(key);
        if (byReg != null) return byReg;
        return PotionEffectType.getByName(rawName.toUpperCase());
    }

    private Particle resolveParticle(String rawName) {
        try {
            return Particle.valueOf(rawName.toUpperCase());
        } catch (Exception e) {
            return Particle.CRIT;
        }
    }

    private void playSoundSafe(Player player, String soundName, float pitch) {
        try {
            player.playSound(player.getLocation(), soundName, 1.0f, pitch);
        } catch (Exception ignored) {
        }
    }
}
