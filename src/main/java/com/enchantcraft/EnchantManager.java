package com.enchantcraft;

import com.enchantcraft.enchants.CustomEnchant;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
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
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.io.File;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class EnchantManager implements Listener {

    private final EnchantCraftPlugin plugin;

    private final Map<String, CustomEnchant> enchants = new LinkedHashMap<>();
    private final Set<String> forbiddenIds = new HashSet<>(Set.of(
            "vu_dieu_nguyen_tu", "van_kiem_trieu_lai", "thich_nghi", "mat_kiem_soat"
    ));
    private final List<GachaTier> gachaTiers = new ArrayList<>();

    private final Map<UUID, Map<String, Long>> cooldowns = new HashMap<>();
    private final Set<UUID> miningGuard = new HashSet<>();

    private final NamespacedKey enchantsDataKey;
    private final NamespacedKey bookDataKey;
    private final NamespacedKey atomicTntKey;

    private static final int MAX_ENCHANTS_PER_ITEM = 6;
    private static final String TITLE_GACHA = "§8§lKHO BÁU PHÙ PHÉP";

    private static class GachaTier {
        final String id;
        final String displayName;
        final Material icon;
        final int slot;
        final int costLevels;
        final boolean broadcast;
        final List<String> pool;

        GachaTier(String id, String displayName, Material icon, int slot, int costLevels, boolean broadcast, List<String> pool) {
            this.id = id;
            this.displayName = displayName;
            this.icon = icon;
            this.slot = slot;
            this.costLevels = costLevels;
            this.broadcast = broadcast;
            this.pool = pool;
        }
    }

    public EnchantManager(EnchantCraftPlugin plugin) {
        this.plugin = plugin;
        this.enchantsDataKey = new NamespacedKey(plugin, "custom_enchants");
        this.bookDataKey = new NamespacedKey(plugin, "enchant_book_data");
        this.atomicTntKey = new NamespacedKey(plugin, "atomic_tnt_caster");
    }

    // =========================================================================
    // TẢI DỮ LIỆU TỪ ENCHANTS.YML
    // =========================================================================

    public void loadEnchants() {
        enchants.clear();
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
                    plugin.getLogger().warning("Loi khi doc phu phep '" + key + "' trong enchants.yml: " + ex.getMessage());
                }
            }
        }

        ConfigurationSection tiersSec = cfg.getConfigurationSection("gacha-tiers");
        if (tiersSec != null) {
            int defaultSlot = 10;
            for (String tierKey : tiersSec.getKeys(false)) {
                ConfigurationSection t = tiersSec.getConfigurationSection(tierKey);
                if (t == null) continue;
                String name = t.getString("display_name", "&fGói " + tierKey);
                Material icon = Material.matchMaterial(t.getString("icon", "ENCHANTED_BOOK").toUpperCase());
                if (icon == null) icon = Material.ENCHANTED_BOOK;
                int slot = t.getInt("slot", defaultSlot);
                int cost = t.getInt("cost_levels", 15);
                boolean broadcast = t.getBoolean("broadcast", false);
                List<String> pool = new ArrayList<>();
                for (String rawId : t.getStringList("enchants")) {
                    pool.add(rawId.toLowerCase());
                }
                gachaTiers.add(new GachaTier(tierKey, name, icon, slot, cost, broadcast, pool));
                defaultSlot += 2;
            }
        }

        if (gachaTiers.isEmpty()) {
            buildFallbackGachaTiers();
        }
    }

    private void buildFallbackGachaTiers() {
        List<String> normalPool = new ArrayList<>();
        List<String> rarePool = new ArrayList<>();
        List<String> forbiddenPool = new ArrayList<>();

        for (CustomEnchant ce : enchants.values()) {
            if (isForbiddenEnchant(ce.getId())) {
                forbiddenPool.add(ce.getId());
            } else if (ce.getMaxLevel() <= 2 || ce.isActiveSkill()) {
                rarePool.add(ce.getId());
            } else {
                normalPool.add(ce.getId());
            }
        }

        if (!normalPool.isEmpty()) {
            gachaTiers.add(new GachaTier("common", "&f&lSách Phù Phép Thường", Material.BOOK, 11, 15, false, normalPool));
        }
        if (!rarePool.isEmpty()) {
            gachaTiers.add(new GachaTier("epic", "&d&lSách Phù Phép Truyền Thuyết", Material.ENCHANTED_BOOK, 13, 35, true, rarePool));
        }
        if (!forbiddenPool.isEmpty()) {
            gachaTiers.add(new GachaTier("forbidden", "&4&lKho Tàng Tuyệt Học Cấm Kỵ", Material.NETHER_STAR, 15, 80, true, forbiddenPool));
        }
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
    // GIAO DIỆN QUAY SÁCH NGẪU NHIÊN (CÓ RANDOM CẤP ĐỘ)
    // =========================================================================

    public void openRandomGui(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE_GACHA);

        for (GachaTier tier : gachaTiers) {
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
        for (GachaTier t : gachaTiers) {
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

        List<String> validPool = new ArrayList<>();
        for (String id : tier.pool) {
            CustomEnchant ce = getEnchant(id);
            if (ce == null) continue;
            if (isForbiddenEnchant(id)) {
                if (plugin.getForbiddenManager().isAlreadyClaimed(id)) continue;
                if (!plugin.getForbiddenManager().canHoldForbidden(player, id)) continue;
            }
            validPool.add(id);
        }

        if (validPool.isEmpty()) {
            player.sendMessage(Component.text("Hiện không còn cuốn sách khả dụng nào trong gói quay này!", NamedTextColor.RED));
            return;
        }

        String chosenEnchantId = validPool.get(ThreadLocalRandom.current().nextInt(validPool.size()));
        CustomEnchant chosenEnchant = getEnchant(chosenEnchantId);
        if (chosenEnchant == null) return;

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

    // =========================================================================
    // ÉP SÁCH VÀO TRANG BỊ (TÚI ĐỒ + CÁI ĐE ANVIL)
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

        if (isForbidden || !plugin.getConfig().getBoolean("apply-chance.enabled", true)) {
            applyEnchant(resultItem, id, level);
            event.setCurrentItem(resultItem);
            player.updateInventory();
            if (isForbidden) {
                plugin.getForbiddenManager().claimForbidden(player, id);
            }
            playSoundSafe(player, "block.enchantment_table.use", 1.3f);
            player.sendMessage("§a✔ Ép thành công §d" + formatEnchantTitle(ce, level) + " §alên trang bị!");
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
    // CÁC SỰ KIỆN KÍCH HOẠT PHÙ PHÉP
    // =========================================================================

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        // Sát thương của TNT Vũ Điệu Nguyên Tử
        if (event.getDamager() instanceof TNTPrimed tnt) {
            String casterUuid = tnt.getPersistentDataContainer().get(atomicTntKey, PersistentDataType.STRING);
            if (casterUuid != null) {
                if (event.getEntity().getUniqueId().toString().equals(casterUuid)) {
                    event.setCancelled(true);
                    return;
                }
                event.setDamage(event.getDamage() * 2.5);
                if (event.getEntity() instanceof LivingEntity le) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (le.isValid()) le.setNoDamageTicks(0);
                    });
                }
                return;
            }
        }

        LivingEntity livingDamager = null;
        if (event.getDamager() instanceof LivingEntity le) {
            livingDamager = le;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof LivingEntity shooter) {
            livingDamager = shooter;
        }

        // Kích hoạt ATTACK (cận chiến hoặc bắn cung)
        if (livingDamager instanceof Player attacker && event.getEntity() instanceof LivingEntity target && target != attacker) {
            ItemStack weapon = attacker.getInventory().getItemInMainHand();
            triggerEnchantsOnItem(weapon, CustomEnchant.TriggerType.ATTACK, attacker, target, target.getLocation(), event);
        }

        // Kích hoạt DEFEND (giáp hoặc khiên)
        if (event.getEntity() instanceof Player defender && livingDamager != null && livingDamager != defender) {
            EntityEquipment eq = defender.getEquipment();
            if (eq != null) {
                for (ItemStack armor : eq.getArmorContents()) {
                    triggerEnchantsOnItem(armor, CustomEnchant.TriggerType.DEFEND, defender, livingDamager, defender.getLocation(), event);
                }
                ItemStack offhand = eq.getItemInOffHand();
                if (offhand.getType() == Material.SHIELD) {
                    triggerEnchantsOnItem(offhand, CustomEnchant.TriggerType.DEFEND, defender, livingDamager, defender.getLocation(), event);
                }
            }
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        ItemStack weapon = killer.getInventory().getItemInMainHand();
        triggerEnchantsOnItem(weapon, CustomEnchant.TriggerType.KILL, killer, event.getEntity(), event.getEntity().getLocation(), null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (miningGuard.contains(player.getUniqueId())) return;
        ItemStack tool = player.getInventory().getItemInMainHand();
        triggerEnchantsOnItem(tool, CustomEnchant.TriggerType.MINE, player, null, event.getBlock().getLocation(), null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onShootBow(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        ItemStack bow = event.getBow();
        triggerEnchantsOnItem(bow, CustomEnchant.TriggerType.SHOOT, player, null, player.getLocation(), null);
    }

    @EventHandler
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        if (item == null || item.getType().isAir()) return;

        // Vũ Điệu Nguyên Tử: Cầm Cần Câu bấm Chuột Trái
        if (event.getAction().isLeftClick() && item.getType() == Material.FISHING_ROD) {
            int atomicLvl = getEnchantLevel(item, "vu_dieu_nguyen_tu");
            if (atomicLvl > 0 && !isOnCooldown(player, "vu_dieu_nguyen_tu", 30)) {
                executeActions(List.of("ATOMIC_DANCE:70.0:68"), player, null, player.getLocation(), null, item, atomicLvl);
            }
        }

        if (event.getAction().isRightClick()) {
            CustomEnchant.TriggerType type = player.isSneaking()
                    ? CustomEnchant.TriggerType.SNEAK_INTERACT
                    : CustomEnchant.TriggerType.INTERACT;
            LivingEntity aimed = findTargetInSight(player, 32.0);
            triggerEnchantsOnItem(item, type, player, aimed, player.getLocation(), null);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerSneak(PlayerToggleSneakEvent event) {
        if (!event.isSneaking()) return;
        Player player = event.getPlayer();
        LivingEntity aimed = findTargetInSight(player, 20.0);
        EntityEquipment eq = player.getEquipment();
        if (eq != null) {
            for (ItemStack armor : eq.getArmorContents()) {
                triggerEnchantsOnItem(armor, CustomEnchant.TriggerType.SNEAK, player, aimed, player.getLocation(), null);
            }
        }
        triggerEnchantsOnItem(player.getInventory().getItemInMainHand(), CustomEnchant.TriggerType.SNEAK, player, aimed, player.getLocation(), null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerFish(PlayerFishEvent event) {
        if (event.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        Player player = event.getPlayer();
        ItemStack rod = player.getInventory().getItemInMainHand();
        triggerEnchantsOnItem(rod, CustomEnchant.TriggerType.FISH_REEL, player, null, event.getHook().getLocation(), null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onFatalDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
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

    public void tickPassives() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            EntityEquipment eq = player.getEquipment();
            if (eq == null) continue;
            for (ItemStack armor : eq.getArmorContents()) {
                triggerEnchantsOnItem(armor, CustomEnchant.TriggerType.PASSIVE, player, null, player.getLocation(), null);
            }
            triggerEnchantsOnItem(eq.getItemInMainHand(), CustomEnchant.TriggerType.PASSIVE, player, null, player.getLocation(), null);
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
        if (item == null || item.getType().isAir()) return;
        Map<String, Integer> map = getItemEnchants(item);
        if (map.isEmpty()) return;

        for (Map.Entry<String, Integer> entry : map.entrySet()) {
            CustomEnchant ce = getEnchant(entry.getKey());
            if (ce == null || ce.getTriggerType() != expectedTrigger) continue;

            boolean needsTarget = ce.getActions().stream().anyMatch(a ->
                    a.startsWith("MYRIAD_SWORDS") || a.startsWith("VAN_KIEM")
                            || a.startsWith("PULL") || a.startsWith("KNOCKBACK")
                            || a.startsWith("TELEPORT_BEHIND")
            );
            if (needsTarget && target == null) {
                self.sendActionBar(Component.text("✖ Hãy ngắm vào mục tiêu để kích hoạt " + ce.getDisplayName() + "!", NamedTextColor.RED));
                continue;
            }

            int level = entry.getValue();
            double effectiveChance = Math.min(1.0, ce.getChance() + (level - 1) * 0.05);
            if (effectiveChance < 1.0 && ThreadLocalRandom.current().nextDouble() > effectiveChance) continue;
            if (isOnCooldown(self, ce.getId(), ce.getCooldownSeconds())) continue;

            if (expectedTrigger != CustomEnchant.TriggerType.PASSIVE && !isForbiddenEnchant(ce.getId())) {
                self.sendActionBar(Component.text("✦ Kích hoạt: " + formatEnchantTitle(ce, level), NamedTextColor.AQUA));
            }

            executeActions(ce.getActions(), self, target, loc, damageEvent, item, level);
        }
    }

    // =========================================================================
    // BỘ THỰC THI HÀNH ĐỘNG CỦA 92 PHÙ PHÉP
    // =========================================================================

    public void executeActions(List<String> actions, Player self, LivingEntity target,
                               Location loc, EntityDamageByEntityEvent damageEvent, ItemStack sourceItem, int level) {
        if (actions == null || actions.isEmpty()) return;

        for (String raw : actions) {
            String[] parts = raw.split(":");
            String cmd = parts[0].toUpperCase();

            try {
                switch (cmd) {
                    case "ATOMIC_DANCE" -> {
                        double radius = (parts.length > 1 ? Double.parseDouble(parts[1]) : 70.0);
                        int tntCount = (parts.length > 2 ? Integer.parseInt(parts[2]) : 68);
                        Location center = self.getLocation().clone();
                        World w = center.getWorld();

                        playSoundSafe(self, "entity.warden.sonic_boom", 0.6f);
                        playSoundSafe(self, "entity.tnt.primed", 1.0f);
                        self.sendActionBar(Component.text("☢ [Cấm Kỵ] VŨ ĐIỆU NGUYÊN TỬ: " + tntCount + " BOM HẠT NHÂN!", NamedTextColor.DARK_RED, TextDecoration.BOLD));

                        for (int i = 0; i < tntCount; i++) {
                            double angle = (2 * Math.PI * i / tntCount) + ThreadLocalRandom.current().nextDouble(-0.15, 0.15);
                            double rNorm = Math.pow(ThreadLocalRandom.current().nextDouble(), 1.35);
                            double dist = 4.0 + rNorm * (radius - 4.0);

                            double x = center.getX() + Math.cos(angle) * dist;
                            double z = center.getZ() + Math.sin(angle) * dist;
                            double spawnY = center.getY() + 20.0 + (i % 4) * 1.2;

                            Location dropLoc = new Location(w, x, spawnY, z);
                            TNTPrimed tnt = w.spawn(dropLoc, TNTPrimed.class);
                            tnt.setSource(self);
                            tnt.setFuseTicks(48);
                            tnt.setYield(7.5f);
                            tnt.setIsIncendiary(false);
                            tnt.setVelocity(new Vector(0, -0.45, 0));
                            tnt.getPersistentDataContainer().set(atomicTntKey, PersistentDataType.STRING, self.getUniqueId().toString());
                        }
                    }

                    case "MYRIAD_SWORDS", "VAN_KIEM_TRIEU_LAI" -> {
                        LivingEntity lockTarget = (target != null) ? target : findTargetInSight(self, 32.0);
                        if (lockTarget != null) {
                            plugin.getForbiddenManager().triggerMyriadSwordsShulker(self, lockTarget);
                        }
                    }

                    case "OUT_OF_CONTROL", "MAT_KIEM_SOAT" -> plugin.getForbiddenManager().triggerOutOfControl(self);

                    case "PHOENIX_REBIRTH" -> {
                        double pct = (parts.length > 1 ? Double.parseDouble(parts[1]) : 0.7);
                        AttributeInstance maxHpAttr = self.getAttribute(Attribute.MAX_HEALTH);
                        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
                        self.setHealth(Math.min(maxHp, maxHp * pct));
                        self.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 120, 2));
                        self.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 300, 0));
                        self.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 160, 2));
                        World w = self.getWorld();
                        w.spawnParticle(Particle.FLAME, self.getLocation().add(0, 1, 0), 80, 1.5, 1.0, 1.5, 0.15);
                        w.spawnParticle(Particle.TOTEM_OF_UNDYING, self.getLocation().add(0, 1, 0), 40, 0.6, 0.6, 0.6, 0.2);
                        playSoundSafe(self, "entity.ender_dragon.growl", 1.2f);
                        for (Entity e : w.getNearbyEntities(self.getLocation(), 7.0, 4.0, 7.0)) {
                            if (e instanceof LivingEntity le && le != self) {
                                Vector push = le.getLocation().toVector().subtract(self.getLocation().toVector());
                                if (push.lengthSquared() < 0.01) push = new Vector(1, 0, 0);
                                le.setVelocity(push.setY(0).normalize().multiply(1.8).setY(0.6));
                                dealExtraDamage(le, 8.0, self, null);
                            }
                        }
                        self.sendActionBar(Component.text("🔥 [Nguyên Phượng] Phượng Hoàng Niết Bàn Tái Sinh!", NamedTextColor.GOLD, TextDecoration.BOLD));
                    }

                    case "IMMOBILIZE_DISARM", "IMMOBILIZE" -> {
                        int ticks = (parts.length > 1 ? Integer.parseInt(parts[1]) : 40) + (level - 1) * 10;
                        if (target != null) {
                            plugin.getForbiddenManager().applyImmobilize(target, ticks);
                        }
                    }

                    case "BONUS_DAMAGE", "DAMAGE" -> {
                        double dmg = (parts.length > 1 ? Double.parseDouble(parts[1]) : 3.0) * level;
                        if (target != null && target.isValid()) {
                            dealExtraDamage(target, dmg, self, damageEvent);
                        }
                    }

                    case "TRUE_DAMAGE" -> {
                        double dmg = (parts.length > 1 ? Double.parseDouble(parts[1]) : 4.0) * level;
                        if (target != null && target.isValid()) {
                            dealTrueDamage(target, dmg, self);
                        }
                    }

                    case "EXECUTE_DAMAGE" -> {
                        double hpPct = (parts.length > 1 ? Double.parseDouble(parts[1]) : 0.5);
                        double bonus = (parts.length > 2 ? Double.parseDouble(parts[2]) : 5.0) * level;
                        if (target != null && target.isValid()) {
                            AttributeInstance maxHpAttr = target.getAttribute(Attribute.MAX_HEALTH);
                            double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
                            if (target.getHealth() / maxHp <= hpPct) {
                                dealTrueDamage(target, bonus, self);
                                self.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 60, level));
                                self.addPotionEffect(new PotionEffect(PotionEffectType.HASTE, 60, level));
                            }
                        }
                    }

                    case "LOW_HP_BERSERK" -> {
                        double hpPct = (parts.length > 1 ? Double.parseDouble(parts[1]) : 0.35);
                        int amp = (parts.length > 2 ? Integer.parseInt(parts[2]) : 1) + (level - 1);
                        int sec = (parts.length > 3 ? Integer.parseInt(parts[3]) : 6);
                        AttributeInstance maxHpAttr = self.getAttribute(Attribute.MAX_HEALTH);
                        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
                        if (self.getHealth() / maxHp <= hpPct) {
                            self.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, sec * 20, amp));
                            self.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, sec * 20, Math.max(0, amp - 1)));
                        }
                    }

                    case "ROAR_WAVE" -> {
                        double radius = (parts.length > 1 ? Double.parseDouble(parts[1]) : 8.0) + level * 1.5;
                        int sec = (parts.length > 2 ? Integer.parseInt(parts[2]) : 5);
                        World w = self.getWorld();
                        w.spawnParticle(Particle.SONIC_BOOM, self.getLocation().add(0, 1, 0), 3, 1.5, 0.5, 1.5, 0);
                        playSoundSafe(self, "entity.warden.sonic_boom", 0.9f);
                        for (Entity e : w.getNearbyEntities(self.getLocation(), radius, 5.0, radius)) {
                            if (e instanceof LivingEntity le && le != self) {
                                Vector push = le.getLocation().toVector().subtract(self.getLocation().toVector());
                                if (push.lengthSquared() < 0.01) push = new Vector(1, 0, 0);
                                le.setVelocity(push.setY(0).normalize().multiply(1.6 + level * 0.2).setY(0.5));
                                le.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, sec * 20, level));
                                le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, sec * 20, level));
                            }
                        }
                    }

                    case "POISON_DOMAIN" -> {
                        double radius = (parts.length > 1 ? Double.parseDouble(parts[1]) : 7.0) + level;
                        int sec = (parts.length > 2 ? Integer.parseInt(parts[2]) : 6);
                        Location center = (target != null ? target.getLocation() : self.getLocation()).clone();
                        World w = center.getWorld();
                        new BukkitRunnable() {
                            int ticks = 0;

                            @Override
                            public void run() {
                                if (ticks >= sec * 20) {
                                    cancel();
                                    return;
                                }
                                w.spawnParticle(Particle.SNEEZE, center.clone().add(0, 0.6, 0), 30, radius * 0.5, 0.5, radius * 0.5, 0.02);
                                for (Entity e : w.getNearbyEntities(center, radius, 4.0, radius)) {
                                    if (e instanceof LivingEntity le && le != self) {
                                        le.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 40, level));
                                        le.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0));
                                        dealExtraDamage(le, 1.5 * level, self, null);
                                    }
                                }
                                ticks += 20;
                            }
                        }.runTaskTimer(plugin, 0L, 20L);
                    }

                    case "HOLY_SHIELD" -> {
                        double heal = (parts.length > 1 ? Double.parseDouble(parts[1]) : 6.0) + level * 2.0;
                        int amp = (parts.length > 2 ? Integer.parseInt(parts[2]) : 1) + (level - 1);
                        int sec = (parts.length > 3 ? Integer.parseInt(parts[3]) : 8);
                        for (PotionEffect pe : self.getActivePotionEffects()) {
                            PotionEffectType t = pe.getType();
                            if (t == PotionEffectType.POISON || t == PotionEffectType.WITHER
                                    || t == PotionEffectType.SLOWNESS || t == PotionEffectType.WEAKNESS
                                    || t == PotionEffectType.BLINDNESS) {
                                self.removePotionEffect(t);
                            }
                        }
                        AttributeInstance maxHpAttr = self.getAttribute(Attribute.MAX_HEALTH);
                        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
                        self.setHealth(Math.min(maxHp, self.getHealth() + heal));
                        self.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, sec * 20, amp));
                        self.getWorld().spawnParticle(Particle.HEART, self.getLocation().add(0, 1.5, 0), 12, 0.5, 0.5, 0.5, 0);
                    }

                    case "DIVINE_PARRY" -> {
                        double ratio = (parts.length > 1 ? Double.parseDouble(parts[1]) : 0.6) + (level - 1) * 0.15;
                        double incoming = (damageEvent != null) ? damageEvent.getDamage() : 4.0;
                        if (target != null && target.isValid()) {
                            dealExtraDamage(target, incoming * ratio, self, null);
                            self.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 40, 2));
                            playSoundSafe(self, "item.shield.block", 1.3f);
                        }
                    }

                    case "LIFESTEAL" -> {
                        double amount = (parts.length > 1 ? Double.parseDouble(parts[1]) : 2.0) * level;
                        AttributeInstance maxHpAttr = self.getAttribute(Attribute.MAX_HEALTH);
                        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
                        self.setHealth(Math.min(maxHp, self.getHealth() + amount));
                        self.getWorld().spawnParticle(Particle.HEART, self.getLocation().add(0, 1.5, 0), 4, 0.3, 0.3, 0.3, 0);
                    }

                    case "POTION_SELF", "BUFF" -> {
                        if (parts.length >= 4) {
                            PotionEffectType type = resolvePotionType(parts[1]);
                            int amp = Integer.parseInt(parts[2]) + (level - 1);
                            int sec = Integer.parseInt(parts[3]);
                            if (type != null) {
                                self.addPotionEffect(new PotionEffect(type, sec * 20, Math.max(0, amp), true, false));
                            }
                        }
                    }

                    case "POTION_TARGET", "DEBUFF" -> {
                        if (target != null && parts.length >= 4) {
                            PotionEffectType type = resolvePotionType(parts[1]);
                            int amp = Integer.parseInt(parts[2]) + (level - 1);
                            int sec = Integer.parseInt(parts[3]);
                            if (type != null) {
                                target.addPotionEffect(new PotionEffect(type, sec * 20, Math.max(0, amp)));
                            }
                        }
                    }

                    case "LIGHTNING", "STRIKE_LIGHTNING" -> {
                        Location strikeLoc = (target != null) ? target.getLocation() : loc;
                        if (strikeLoc != null && strikeLoc.getWorld() != null) {
                            strikeLoc.getWorld().strikeLightningEffect(strikeLoc);
                            if (target != null) {
                                dealExtraDamage(target, 4.0 * level, self, damageEvent);
                            }
                        }
                    }

                    case "EXPLOSION" -> {
                        float power = (parts.length > 1 ? Float.parseFloat(parts[1]) : 2.0f) + (level - 1) * 0.5f;
                        Location expLoc = (target != null) ? target.getLocation() : loc;
                        if (expLoc != null && expLoc.getWorld() != null) {
                            expLoc.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, expLoc.clone().add(0, 1, 0), 1, 0, 0, 0, 0);
                            playSoundSafe(self, "entity.generic.explode", 1.1f);
                            for (Entity e : expLoc.getWorld().getNearbyEntities(expLoc, power + 1.5, power + 1.5, power + 1.5)) {
                                if (e instanceof LivingEntity le && le != self) {
                                    dealExtraDamage(le, power * 2.5, self, null);
                                }
                            }
                        }
                    }

                    case "IGNITE", "BURN" -> {
                        int sec = (parts.length > 1 ? Integer.parseInt(parts[1]) : 4) * level;
                        if (target != null) target.setFireTicks(sec * 20);
                    }

                    case "FREEZE" -> {
                        int sec = (parts.length > 1 ? Integer.parseInt(parts[1]) : 4) * level;
                        if (target != null) {
                            target.setFreezeTicks(sec * 25);
                            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, sec * 20, level));
                        }
                    }

                    case "KNOCKBACK" -> {
                        double power = (parts.length > 1 ? Double.parseDouble(parts[1]) : 1.5) + level * 0.3;
                        if (target != null) {
                            Vector push = target.getLocation().toVector().subtract(self.getLocation().toVector());
                            if (push.lengthSquared() < 0.01) push = self.getLocation().getDirection();
                            target.setVelocity(push.setY(0).normalize().multiply(power).setY(0.45));
                        }
                    }

                    case "PULL" -> {
                        double power = (parts.length > 1 ? Double.parseDouble(parts[1]) : 1.4) + level * 0.25;
                        if (target != null) {
                            Vector pull = self.getLocation().toVector().subtract(target.getLocation().toVector());
                            if (pull.lengthSquared() > 0.01) {
                                target.setVelocity(pull.normalize().multiply(power).setY(0.35));
                            }
                        }
                    }

                    case "LAUNCH" -> {
                        double height = (parts.length > 1 ? Double.parseDouble(parts[1]) : 1.1) + level * 0.2;
                        if (target != null) {
                            target.setVelocity(target.getVelocity().setY(height));
                        }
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

                    case "BLINK" -> {
                        double dist = (parts.length > 1 ? Double.parseDouble(parts[1]) : 6.0) + level * 2.0;
                        Block targetBlock = self.getTargetBlockExact((int) dist);
                        Location dest = (targetBlock != null)
                                ? targetBlock.getRelative(BlockFace.UP).getLocation().add(0.5, 0, 0.5)
                                : self.getLocation().add(self.getLocation().getDirection().normalize().multiply(dist));
                        dest.setYaw(self.getLocation().getYaw());
                        dest.setPitch(self.getLocation().getPitch());
                        self.teleport(dest);
                        playSoundSafe(self, "entity.enderman.teleport", 1.2f);
                    }

                    case "AREA_MINE" -> {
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

                    case "REPAIR" -> {
                        int amount = (parts.length > 1 ? Integer.parseInt(parts[1]) : 5) * level;
                        if (sourceItem != null && sourceItem.getItemMeta() instanceof Damageable dmgMeta && dmgMeta.hasDamage()) {
                            dmgMeta.setDamage(Math.max(0, dmgMeta.getDamage() - amount));
                            sourceItem.setItemMeta(dmgMeta);
                        }
                    }

                    case "XP_BOOST" -> {
                        int xp = (parts.length > 1 ? Integer.parseInt(parts[1]) : 10) * level;
                        self.giveExp(xp);
                    }

                    case "REVIVE" -> {
                        double pct = (parts.length > 1 ? Double.parseDouble(parts[1]) : 0.5);
                        AttributeInstance maxHpAttr = self.getAttribute(Attribute.MAX_HEALTH);
                        double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
                        self.setHealth(Math.min(maxHp, maxHp * pct));
                        self.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 100, 2));
                        self.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, 200, 0));
                        self.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, self.getLocation().add(0, 1, 0), 35, 0.5, 0.5, 0.5, 0.2);
                        playSoundSafe(self, "item.totem.use", 1.0f);
                    }

                    case "MULTI_ARROW" -> {
                        int count = (parts.length > 1 ? Integer.parseInt(parts[1]) : 2) + (level - 1);
                        Vector baseDir = self.getEyeLocation().getDirection().normalize();
                        for (int i = 0; i < count; i++) {
                            double spread = (i - count / 2.0) * 0.08;
                            Vector dir = baseDir.clone().add(new Vector(spread, 0.02, -spread)).normalize();
                            Arrow arrow = self.launchProjectile(Arrow.class, dir.multiply(2.4));
                            arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                        }
                    }

                    default -> {
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }

    // =========================================================================
    // HÀM XỬ LÝ SÁT THƯƠNG PHỤ & TIỆN ÍCH NỘI BỘ
    // =========================================================================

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

    private PotionEffectType resolvePotionType(String rawName) {
        NamespacedKey key = NamespacedKey.minecraft(rawName.toLowerCase());
        PotionEffectType byReg = Registry.POTION_EFFECT_TYPE.get(key);
        if (byReg != null) return byReg;
        return PotionEffectType.getByName(rawName.toUpperCase());
    }

    private void playSoundSafe(Player player, String soundName, float pitch) {
        try {
            player.playSound(player.getLocation(), soundName, 1.0f, pitch);
        } catch (Exception ignored) {
        }
    }
}
