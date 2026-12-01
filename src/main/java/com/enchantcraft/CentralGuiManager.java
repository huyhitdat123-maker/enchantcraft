package com.enchantcraft;

import com.enchantcraft.enchants.CustomEnchant;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

public class CentralGuiManager implements CommandExecutor, Listener {

    private final EnchantCraftPlugin plugin;

    private static final String TITLE_MAIN = "§8§lTRUNG TÂM PHÙ PHÉP";
    private static final String TITLE_REMOVE = "§8§lGỠ TỪNG PHÙ PHÉP";
    private static final String TITLE_SALVAGE = "§8§lPHÂN RÃ & TẨY PHÙ PHÉP";
    private static final String TITLE_LIBRARY_PREFIX = "§8§lTHƯ VIỆN 91 PHÙ PHÉP §8(";

    private final Map<UUID, Integer> libraryPage = new HashMap<>();

    public CentralGuiManager(EnchantCraftPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        openMainHub(player);
        return true;
    }

    public void openMainHub(Player player) {
        Inventory inv = Bukkit.createInventory(null, 36, TITLE_MAIN);

        inv.setItem(10, createIcon(Material.ENDER_EYE, "§a§lQuay Sách Phù Phép", List.of(
                "§7Mở kho quay ngẫu nhiên 91 cuốn sách",
                "§7Từ bậc §fThường §7đến §5Thượng Cổ §7& §4Cấm Kỵ",
                "",
                "§e▶ Bấm để mở kho quay sách"
        )));

        inv.setItem(12, createIcon(Material.ANVIL, "§b§lGỡ Từng Phù Phép", List.of(
                "§7Tách riêng 1 dòng phù phép EnchantCraft",
                "§7ra khỏi trang bị đang cầm trên tay chính",
                "§7Chi phí: §e" + plugin.getConfig().getInt("disenchant.xp-cost-per-level", 15) + " cấp XP §7mỗi bậc",
                "",
                "§e▶ Cầm đồ trên tay và bấm để chọn"
        )));

        inv.setItem(14, createIcon(Material.GRINDSTONE, "§6§lPhân Rã & Tẩy Phù Phép", List.of(
                "§7• §aLựa chọn 1: §7Tẩy sạch phù phép & giữ đồ (+XP)",
                "§7• §cLựa chọn 2: §7Phá hủy hoàn toàn trang bị (+XP lớn)",
                "",
                "§e▶ Cầm đồ trên tay và bấm để chọn"
        )));

        inv.setItem(16, createIcon(Material.BOOKSHELF, "§d§lThư Viện 91 Phù Phép", List.of(
                "§7Tra cứu toàn bộ 91 cuốn sách chia theo 8 bậc",
                "§7Xem công dụng, loại trang bị và chủ nhân Cấm Kỵ",
                "§8(Chế độ chỉ xem thông tin)",
                "",
                "§e▶ Bấm để mở thư viện"
        )));

        inv.setItem(20, createIcon(Material.ENCHANTED_BOOK, "§e§lQuy Tắc Ép Sách", List.of(
                "§7Chuột phải sách vào trang bị trong túi đồ:",
                "§a• 50% Thành công: §7Khắc ấn phù phép lên đồ",
                "§e• 30% Thất bại an toàn: §7Mất sách, giữ nguyên đồ",
                "§c• 20% Quá tải nổ đồ: §7Mất sách và vỡ trang bị",
                "§8(4 sách Cấm Kỵ được bảo vệ không nổ đồ)"
        )));

        inv.setItem(22, createIcon(Material.NETHER_STAR, "§4§lBảng Vàng Tuyệt Học Cấm Kỵ", buildForbiddenStatusLore()));

        inv.setItem(24, createIcon(Material.BARRIER, "§c§lĐóng Menu", List.of(
                "§7Bấm để thoát giao diện"
        )));

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 0.8f, 1.2f);
    }

    private List<String> buildForbiddenStatusLore() {
        List<String> lore = new ArrayList<>();
        lore.add("§7Mỗi tuyệt học chỉ tồn tại 1 bản duy nhất:");
        lore.add("");

        Map<String, String> names = Map.of(
                "vu_dieu_nguyen_tu", "§4Vũ Điệu Nguyên Tử",
                "van_kiem_trieu_lai", "§6Vạn Kiếm Triều Lai",
                "thich_nghi", "§eThích Nghi",
                "mat_kiem_soat", "§5Mất Kiểm Soát"
        );

        for (Map.Entry<String, String> entry : names.entrySet()) {
            String ownerUuid = plugin.getConfig().getString("forbidden." + entry.getKey() + ".owner-uuid", "");
            String status = "§aVô chủ";
            if (!ownerUuid.isEmpty()) {
                try {
                    String ownerName = Bukkit.getOfflinePlayer(UUID.fromString(ownerUuid)).getName();
                    status = "§c" + (ownerName != null ? ownerName : "Đã có chủ");
                } catch (IllegalArgumentException ignored) {
                    status = "§cĐã có chủ";
                }
            }
            lore.add("§7• " + entry.getValue() + "§7: " + status);
        }
        return lore;
    }

    public void openLibraryGui(Player player, int page) {
        List<CustomEnchant> all = new ArrayList<>(plugin.getEnchantManager().getAllEnchants());
        int itemsPerPage = 45;
        int maxPage = Math.max(1, (int) Math.ceil((double) all.size() / itemsPerPage));
        int safePage = Math.max(1, Math.min(page, maxPage));
        libraryPage.put(player.getUniqueId(), safePage);

        Inventory inv = Bukkit.createInventory(null, 54, TITLE_LIBRARY_PREFIX + safePage + "/" + maxPage + ")");

        int start = (safePage - 1) * itemsPerPage;
        int end = Math.min(start + itemsPerPage, all.size());

        for (int i = start; i < end; i++) {
            CustomEnchant ce = all.get(i);
            boolean isForbidden = plugin.getEnchantManager().isForbiddenEnchant(ce.getId());

            Material iconMat = isForbidden ? Material.NETHERITE_SCRAP : Material.ENCHANTED_BOOK;
            String color = isForbidden ? "§4§l" : "§e";

            List<String> lore = new ArrayList<>();
            lore.add("§7Trang bị: §f" + ce.getTargetType().getLabel() + " §8| §7Cấp tối đa: §b" + ce.getMaxLevel());
            lore.add("§7Mô tả: §f" + ce.getDescription());

            if (isForbidden) {
                String ownerUuid = plugin.getConfig().getString("forbidden." + ce.getId() + ".owner-uuid", "");
                if (ownerUuid.isEmpty()) {
                    lore.add("§aTrạng thái: Chưa có chủ nhân (Độc bản)");
                } else {
                    String ownerName = Bukkit.getOfflinePlayer(UUID.fromString(ownerUuid)).getName();
                    lore.add("§cChủ sở hữu hiện tại: §f§l" + (ownerName != null ? ownerName : "Ẩn danh"));
                }
            }
            lore.add("§8[Chế độ chỉ xem]");

            inv.setItem(i - start, createIcon(iconMat, color + ce.getDisplayName(), lore));
        }

        if (safePage > 1) {
            inv.setItem(45, createIcon(Material.ARROW, "§e« Trang trước", List.of()));
        }
        inv.setItem(49, createIcon(Material.BARRIER, "§c« Quay lại Menu /ce", List.of()));
        if (safePage < maxPage) {
            inv.setItem(53, createIcon(Material.ARROW, "§eTrang sau »", List.of()));
        }

        player.openInventory(inv);
    }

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

        int costPerLevel = plugin.getConfig().getInt("disenchant.xp-cost-per-level", 15);
        int slot = 10;
        for (Map.Entry<String, Integer> entry : customEnchants.entrySet()) {
            if (slot > 16) break;
            String key = entry.getKey();
            int level = entry.getValue();
            int totalCost = costPerLevel * level;
            CustomEnchant ce = plugin.getEnchantManager().getEnchant(key);
            String name = ce != null ? ce.getDisplayName() : key;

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

    private void openSalvageGui(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        int total = hand.getEnchantments().size() + plugin.getEnchantManager().countCustomEnchants(hand);
        if (hand.getType().isAir() || total == 0) {
            player.sendMessage("§cHãy cầm trang bị đã phù phép trên tay trước khi bấm!");
            return;
        }

        Inventory inv = Bukkit.createInventory(null, 27, TITLE_SALVAGE);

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

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        String title = event.getView().getTitle();
        boolean isLibrary = title.startsWith(TITLE_LIBRARY_PREFIX);

        if (!title.equals(TITLE_MAIN) && !title.equals(TITLE_REMOVE)
                && !title.equals(TITLE_SALVAGE) && !isLibrary) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) return;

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
            else if (slot == 24) player.closeInventory();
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
                ItemStack book = plugin.getEnchantManager().createEnchantBook(key, level);
                if (book != null) player.getInventory().addItem(book);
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

    private ItemStack createIcon(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS);
            item.setItemMeta(meta);
        }
        return item;
    }
}
