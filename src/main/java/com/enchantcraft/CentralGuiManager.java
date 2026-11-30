package com.enchantcraft;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class CentralGuiManager implements CommandExecutor, Listener {

    private final EnchantCraftPlugin plugin;

    private static final String TITLE_MAIN = "§8§lENCHANTCRAFT §7- §4Trung Tâm Phù Phép";
    private static final String TITLE_REMOVE = "§8Chọn Phù Phép Muốn Gỡ";
    private static final String TITLE_SALVAGE = "§8Phân Rã Trang Bị";
    private static final String TITLE_LIBRARY_PREFIX = "§8Thư Viện 91 Phù Phép §7(Trang ";

    private final Map<UUID, Integer> libraryPage = new HashMap<>();

    public CentralGuiManager(EnchantCraftPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;

        if (args.length > 0 && player.isOp()) {
            return plugin.handleAdminCommand(player, args);
        }

        openMainHub(player);
        return true;
    }

    // 1. GIAO DIỆN CHÍNH KHI GÕ /CE
    public void openMainHub(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE_MAIN);
        fillGlassBorder(inv);

        // Ô 10: Quay sách
        inv.setItem(10, createIcon(Material.ENDER_EYE, "§e§lQuay Sách Phù Phép", List.of(
                "§7Mở giao diện quay ngẫu nhiên 91 cuốn sách",
                "§7Từ bậc §fThường §7đến §5Thượng Cổ §7& §4Cấm Kỵ",
                "",
                "§a▶ Bấm để mở kho quay sách"
        )));

        // Ô 12: Gỡ 1 phù phép
        inv.setItem(12, createIcon(Material.ANVIL, "§b§lGỡ Từng Phù Phép", List.of(
                "§7Tách riêng 1 dòng phù phép EnchantCraft",
                "§7ra khỏi trang bị đang cầm trên tay chính",
                "§7Chi phí: §e" + plugin.getConfig().getInt("disenchant.xp-cost-per-level", 15) + " cấp XP §7mỗi bậc",
                "",
                "§a▶ Cầm đồ trên tay và bấm để chọn"
        )));

        // Ô 14: Phân rã trang bị (2 lựa chọn)
        inv.setItem(14, createIcon(Material.GRINDSTONE, "§6§lPhân Rã & Tẩy Phù Phép", List.of(
                "§7• §aLựa chọn 1: §7Tẩy sạch phù phép & giữ đồ (+XP)",
                "§7• §cLựa chọn 2: §7Phá hủy hoàn toàn trang bị (+XP lớn)",
                "",
                "§a▶ Cầm đồ trên tay và bấm để chọn"
        )));

        // Ô 16: Thư Viện 91 Phù Phép (Chỉ xem)
        inv.setItem(16, createIcon(Material.BOOKSHELF, "§d§lThư Viện 91 Phù Phép (Chỉ Xem)", List.of(
                "§7Tra cứu toàn bộ 91 cuốn sách chia theo 8 bậc",
                "§7Xem công dụng, loại trang bị và chủ nhân Cấm Kỵ",
                "§8(Chế độ chỉ xem thông tin)",
                "",
                "§a▶ Bấm để mở thư viện"
        )));

        // Ô 22: Quy tắc ép sách
        inv.setItem(22, createIcon(Material.ENCHANTED_BOOK, "§5§lQuy Tắc Ép Sách (1.2.0)", List.of(
                "§7Kéo thả sách vào trang bị trong túi đồ để ép:",
                "§a• 50% Thành công: §7Khắc ấn phù phép lên trang bị",
                "§e• 30% Thất bại an toàn: §7Mất sách, giữ nguyên đồ",
                "§c• 20% Quá tải nổ đồ: §7Mất sách và phá hủy trang bị",
                "§8(Riêng 4 sách Cấm Kỵ được bảo vệ không nổ đồ)"
        )));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.8f, 1.2f);
    }

    // 2. THƯ VIỆN 91 PHÙ PHÉP (CHỈ XEM - PHÂN TRANG 45 SÁCH/TRANG)
    public void openLibraryGui(Player player, int page) {
        ConfigurationSection enchantsSec = plugin.getEnchantManager().getEnchantsConfig().getConfigurationSection("enchants");
        if (enchantsSec == null) return;

        List<String> keys = new ArrayList<>(enchantsSec.getKeys(false));
        int itemsPerPage = 45;
        int maxPage = Math.max(1, (int) Math.ceil((double) keys.size() / itemsPerPage));
        int safePage = Math.max(1, Math.min(page, maxPage));
        libraryPage.put(player.getUniqueId(), safePage);

        Inventory inv = Bukkit.createInventory(null, 54, TITLE_LIBRARY_PREFIX + safePage + "/" + maxPage + ")");

        int start = (safePage - 1) * itemsPerPage;
        int end = Math.min(start + itemsPerPage, keys.size());

        for (int i = start; i < end; i++) {
            String key = keys.get(i);
            ConfigurationSection sec = enchantsSec.getConfigurationSection(key);
            if (sec == null) continue;

            String name = sec.getString("display_name", key);
            String target = sec.getString("target", "ALL");
            String desc = sec.getString("description", "");
            int maxLvl = sec.getInt("max_level", 1);
            boolean isForbidden = sec.getBoolean("forbidden", false);

            Material iconMat = isForbidden ? Material.NETHERITE_SCRAP : Material.ENCHANTED_BOOK;
            String color = isForbidden ? "§4§l" : "§e";

            List<String> lore = new ArrayList<>();
            lore.add("§7Trang bị: §f" + target + " §8| §7Cấp tối đa: §b" + maxLvl);
            lore.add("§7Mô tả: §f" + desc);

            if (isForbidden) {
                String ownerUuid = plugin.getConfig().getString("forbidden." + key + ".owner-uuid", "");
                if (ownerUuid.isEmpty()) {
                    lore.add("§aTrạng thái: Chưa có chủ nhân (Độc bản)");
                } else {
                    String ownerName = Bukkit.getOfflinePlayer(UUID.fromString(ownerUuid)).getName();
                    lore.add("§cChủ sở hữu hiện tại: §f§l" + (ownerName != null ? ownerName : "Ẩn danh"));
                }
            }
            lore.add("§8[Chế độ chỉ xem]");

            inv.setItem(i - start, createIcon(iconMat, color + name, lore));
        }

        // Hàng điều hướng dưới cùng (Slot 45 - 53)
        ItemStack glass = createIcon(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int s = 45; s < 54; s++) inv.setItem(s, glass);

        if (safePage > 1) {
            inv.setItem(45, createIcon(Material.ARROW, "§e« Trang trước", List.of()));
        }
        inv.setItem(49, createIcon(Material.BARRIER, "§c« Quay lại Menu /ce", List.of()));
        if (safePage < maxPage) {
            inv.setItem(53, createIcon(Material.ARROW, "§eTrang sau »", List.of()));
        }

        player.openInventory(inv);
    }

    // 3. MENU GỠ TỪNG PHÙ PHÉP
    private void openSingleDisenchantGui(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            player.sendMessage("§cHãy cầm trang bị trên tay chính trước khi bấm!");
            return;
        }

        Map<String, Integer> customEnchants = plugin.getEnchantManager().getItemEnchants(hand);
        if (customEnchants.isEmpty()) {
            player.sendMessage("§cTrang bị này không có phù phép EnchantCraft nào để gỡ!");
            return;
        }

        Inventory inv = Bukkit.createInventory(null, 27, TITLE_REMOVE);
        fillGlassBorder(inv);

        int costPerLevel = plugin.getConfig().getInt("disenchant.xp-cost-per-level", 15);
        int slot = 10;
        for (Map.Entry<String, Integer> entry : customEnchants.entrySet()) {
            if (slot > 16) break;
            String key = entry.getKey();
            int level = entry.getValue();
            int totalCost = costPerLevel * level;
            String name = plugin.getEnchantManager().getDisplayName(key);

            inv.setItem(slot++, createIcon(Material.ENCHANTED_BOOK, "§e" + name + " §7(Cấp " + level + ")", List.of(
                    "§7Mã: §8" + key,
                    "§7Chi phí gỡ: §c" + totalCost + " cấp độ XP",
                    "§7Hoàn trả: " + (plugin.getConfig().getBoolean("disenchant.return-as-book", true) ? "§aNhận lại sách" : "§7Xóa khỏi đồ"),
                    "",
                    "§e▶ Bấm để gỡ phù phép này"
            )));
        }

        inv.setItem(22, createIcon(Material.ARROW, "§7« Quay lại Menu /ce", List.of()));
        player.openInventory(inv);
    }

    // 4. MENU PHÂN RÃ 2 LỰA CHỌN
    private void openSalvageGui(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        int total = hand.getEnchantments().size() + plugin.getEnchantManager().countCustomEnchants(hand);
        if (hand.getType().isAir() || total == 0) {
            player.sendMessage("§cHãy cầm trang bị đã phù phép trên tay trước khi bấm!");
            return;
        }

        Inventory inv = Bukkit.createInventory(null, 27, TITLE_SALVAGE);
        fillGlassBorder(inv);

        int xp1 = total * plugin.getConfig().getInt("salvage.cleanse-xp-per-enchant", 120);
        int xp2 = total * plugin.getConfig().getInt("salvage.destroy-xp-per-enchant", 250);

        inv.setItem(11, createIcon(Material.GRINDSTONE, "§a§l[Lựa chọn 1] Tẩy Phù Phép & Giữ Đồ", List.of(
                "§7Gỡ sạch toàn bộ phù phép Vanilla + EnchantCraft",
                "§7Giữ nguyên trang bị gốc trên tay",
                "§eNhận lại: §b+" + xp1 + " điểm XP"
        )));

        inv.setItem(15, createIcon(Material.LAVA_BUCKET, "§c§l[Lựa chọn 2] Phân Giải Hoàn Toàn", List.of(
                "§7Phá hủy vĩnh viễn trang bị để thu hồi năng lượng",
                "§cCảnh báo: Món đồ trên tay sẽ biến mất!",
                "§eNhận lại: §b+" + xp2 + " điểm XP"
        )));

        inv.setItem(22, createIcon(Material.ARROW, "§7« Quay lại Menu /ce", List.of()));
        player.openInventory(inv);
    }

    // 5. XỬ LÝ CLICK TRONG TẤT CẢ CÁC MENU /CE (KHÓA TUYỆT ĐỐI VIỆC LẤY ĐỒ TỪ THƯ VIỆN)
    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        String title = event.getView().getTitle();
        boolean isLibrary = title.startsWith(TITLE_LIBRARY_PREFIX);

        if (!title.equals(TITLE_MAIN) && !title.equals(TITLE_REMOVE)
                && !title.equals(TITLE_SALVAGE) && !isLibrary) {
            return;
        }

        // Chặn tuyệt đối mọi thao tác lấy/di chuyển item trong các GUI này
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        int slot = event.getRawSlot();

        if (isLibrary) {
            int currentPage = libraryPage.getOrDefault(player.getUniqueId(), 1);
            if (slot == 45 && currentPage > 1) openLibraryGui(player, currentPage - 1);
            else if (slot == 49) openMainHub(player);
            else if (slot == 53 && event.getCurrentItem() != null && event.getCurrentItem().getType() == Material.ARROW) {
                openLibraryGui(player, currentPage + 1);
            }
            return;
        }

        if (title.equals(TITLE_MAIN)) {
            if (slot == 10) plugin.getEnchantManager().openRandomGui(player);
            else if (slot == 12) openSingleDisenchantGui(player);
            else if (slot == 14) openSalvageGui(player);
            else if (slot == 16) openLibraryGui(player, 1);
            return;
        }

        if (slot == 22) {
            openMainHub(player);
            return;
        }

        if (title.equals(TITLE_REMOVE) && event.getCurrentItem() != null && event.getCurrentItem().getType() == Material.ENCHANTED_BOOK) {
            List<String> lore = event.getCurrentItem().getItemMeta().getLore();
            if (lore == null || lore.isEmpty()) return;
            String key = lore.get(0).replace("§7Mã: §8", "").trim();
            ItemStack hand = player.getInventory().getItemInMainHand();
            int level = plugin.getEnchantManager().getEnchantLevel(hand, key);
            if (level <= 0) {
                player.closeInventory();
                return;
            }
            int cost = plugin.getConfig().getInt("disenchant.xp-cost-per-level", 15) * level;
            if (player.getLevel() < cost) {
                player.sendMessage("§cBạn cần tối thiểu §e" + cost + " cấp độ XP §cđể gỡ phù phép này!");
                return;
            }
            player.setLevel(player.getLevel() - cost);
            plugin.getEnchantManager().removeEnchant(hand, key);
            if (plugin.getConfig().getBoolean("disenchant.return-as-book", true)) {
                player.getInventory().addItem(plugin.getEnchantManager().createBook(key, level));
            }
            player.playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 1.0f, 1.1f);
            player.sendMessage("§aĐã gỡ phù phép thành công (tốn §e" + cost + " cấp XP§a)!");
            openSingleDisenchantGui(player);
        }

        if (title.equals(TITLE_SALVAGE)) {
            ItemStack hand = player.getInventory().getItemInMainHand();
            int total = hand.getEnchantments().size() + plugin.getEnchantManager().countCustomEnchants(hand);
            if (hand.getType().isAir() || total == 0) {
                player.closeInventory();
                return;
            }
            if (slot == 11) {
                int xp = total * plugin.getConfig().getInt("salvage.cleanse-xp-per-enchant", 120);
                for (Enchantment e : new ArrayList<>(hand.getEnchantments().keySet())) {
                    hand.removeEnchantment(e);
                }
                plugin.getEnchantManager().clearAllCustomEnchants(hand);
                player.giveExp(xp);
                player.playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 1.0f, 1.2f);
                player.sendMessage("§aĐã tẩy sạch toàn bộ phù phép và giữ nguyên đồ (§b+" + xp + " XP§a)!");
                player.closeInventory();
            } else if (slot == 15) {
                int xp = total * plugin.getConfig().getInt("salvage.destroy-xp-per-enchant", 250);
                hand.setAmount(0);
                player.giveExp(xp);
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 0.8f);
                player.sendMessage("§6Đã phân giải hoàn toàn trang bị thành §b+" + xp + " XP§6!");
                player.closeInventory();
            }
        }
    }

    private void fillGlassBorder(Inventory inv) {
        ItemStack glass = createIcon(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, glass);
        }
    }

    private ItemStack createIcon(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }
}
