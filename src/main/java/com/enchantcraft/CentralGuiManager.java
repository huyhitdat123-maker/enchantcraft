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
    private static final String TITLE_LIBRARY_PREFIX = "§8§lTHƯ VIỆN PHÙ PHÉP §8(";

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
        int totalEnchants = plugin.getEnchantManager().getAllEnchants().size();
        Inventory inv = Bukkit.createInventory(null, 36, TITLE_MAIN);

        inv.setItem(10, createIcon(Material.ENDER_EYE, "§a§lQuay Sách Phù Phép", List.of(
                "§7Mở kho quay ngẫu nhiên " + totalEnchants + " cuốn sách",
                "§7Hỗ trợ quay nhanh §ex1 / x3 / x5 / x10 §7lần",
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
                "§7Hoàn trả §aCấp XP + Nguyên Liệu Quý §7theo bậc sách:",
                "§7• §aLựa chọn 1: §7Tẩy phù phép & giữ đồ (50% thưởng)",
                "§7• §cLựa chọn 2: §7Phá hủy đồ hoặc sách (100% thưởng)",
                "",
                "§e▶ Cầm đồ hoặc sách trên tay và bấm để chọn"
        )));

        inv.setItem(16, createIcon(Material.BOOKSHELF, "§d§lThư Viện " + totalEnchants + " Phù Phép", List.of(
                "§7Tra cứu toàn bộ " + totalEnchants + " cuốn sách chia theo 8 bậc",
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

        Map<String, String> names = new LinkedHashMap<>();
        names.put("vu_dieu_nguyen_tu", "§4Vũ Điệu Nguyên Tử");
        names.put("van_kiem_trieu_lai", "§6Vạn Kiếm Triều Lai");
        names.put("thich_nghi", "§eThích Nghi");
        names.put("mat_kiem_soat", "§5Mất Kiểm Soát");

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
                    String ownerName = "Ẩn danh";
                    try {
                        String n = Bukkit.getOfflinePlayer(UUID.fromString(ownerUuid)).getName();
                        if (n != null) ownerName = n;
                    } catch (IllegalArgumentException ignored) {
                    }
                    lore.add("§cChủ sở hữu hiện tại: §f§l" + ownerName);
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
        if (hand.getType().isAir() || hand.getType() == Material.ENCHANTED_BOOK) {
            player.sendMessage("§cHãy cầm trang bị (kiếm, giáp, cung, công cụ...) trên tay chính trước khi bấm!");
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

    // =========================================================================
    // CƠ CHẾ PHÂN RÃ MỚI: HOÀN TRẢ CẤP XP + VẬT PHẨM THEO BẬC SÁCH
    // =========================================================================

    private static class AggregatedSalvage {
        int levels;
        Map<Material, Integer> materials = new LinkedHashMap<>();

        void add(int lvls, List<ItemStack> items, double multiplier) {
            this.levels += (int) Math.max(1, Math.round(lvls * multiplier));
            for (ItemStack it : items) {
                if (it == null || it.getType().isAir()) continue;
                int amt = (int) Math.round(it.getAmount() * multiplier);
                if (amt > 0) {
                    materials.merge(it.getType(), amt, Integer::sum);
                }
            }
        }

        List<String> formatLoreLines() {
            List<String> lines = new ArrayList<>();
            lines.add("§ePhần thưởng hoàn lại:");
            lines.add("§a• +" + levels + " Cấp độ XP");
            if (materials.isEmpty()) {
                lines.add("§7• Không kèm vật phẩm");
            } else {
                for (Map.Entry<Material, Integer> e : materials.entrySet()) {
                    lines.add("§b• +" + e.getValue() + "x " + formatMaterialName(e.getKey()));
                }
            }
            return lines;
        }
    }

    private AggregatedSalvage calculateSalvage(ItemStack hand, double multiplier) {
        AggregatedSalvage agg = new AggregatedSalvage();

        // 1. Nếu đang cầm Sách Phù Phép EnchantCraft
        if (hand.getType() == Material.ENCHANTED_BOOK) {
            String[] bookData = plugin.getEnchantManager().getBookData(hand);
            if (bookData != null) {
                EnchantManager.SalvageReward reward = plugin.getEnchantManager().getSalvageRewardForEnchant(bookData[0]);
                agg.add(reward.levels(), reward.items(), multiplier);
                return agg;
            }
        }

        // 2. Nếu cầm trang bị có ép phù phép EnchantCraft
        Map<String, Integer> ecMap = plugin.getEnchantManager().getItemEnchants(hand);
        for (String ecId : ecMap.keySet()) {
            EnchantManager.SalvageReward reward = plugin.getEnchantManager().getSalvageRewardForEnchant(ecId);
            agg.add(reward.levels(), reward.items(), multiplier);
        }

        // 3. Cộng thêm cấp XP cho các phù phép Vanilla thực sự (trừ Unbreakable giả do plugin tạo)
        int vanillaCount = 0;
        for (Map.Entry<Enchantment, Integer> ve : hand.getEnchantments().entrySet()) {
            if (!ecMap.isEmpty() && ve.getKey().equals(Enchantment.UNBREAKING) && ve.getValue() == 1
                    && hand.hasItemMeta() && hand.getItemMeta().hasItemFlag(ItemFlag.HIDE_ENCHANTS)) {
                continue;
            }
            vanillaCount += ve.getValue();
        }
        if (vanillaCount > 0) {
            agg.levels += (int) Math.max(1, Math.round(vanillaCount * 3 * multiplier));
        }

        return agg;
    }

    private void grantSalvageReward(Player player, AggregatedSalvage agg) {
        if (agg.levels > 0) {
            player.giveExpLevels(agg.levels);
        }
        for (Map.Entry<Material, Integer> entry : agg.materials.entrySet()) {
            int remaining = entry.getValue();
            Material mat = entry.getKey();
            while (remaining > 0) {
                int stackAmt = Math.min(mat.getMaxStackSize(), remaining);
                ItemStack stack = new ItemStack(mat, stackAmt);
                HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(stack);
                for (ItemStack left : overflow.values()) {
                    player.getWorld().dropItemNaturally(player.getLocation(), left);
                }
                remaining -= stackAmt;
            }
        }
    }

    private void openSalvageGui(Player player) {
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            player.sendMessage("§cHãy cầm trang bị hoặc sách phù phép trên tay trước khi bấm!");
            return;
        }

        boolean isEcBook = hand.getType() == Material.ENCHANTED_BOOK && plugin.getEnchantManager().getBookData(hand) != null;
        int ecCount = plugin.getEnchantManager().countCustomEnchants(hand);
        int vanillaCount = hand.getEnchantments().size();

        if (!isEcBook && ecCount == 0 && vanillaCount == 0) {
            player.sendMessage("§cVật phẩm trên tay không có phù phép nào để phân rã!");
            return;
        }

        Inventory inv = Bukkit.createInventory(null, 27, TITLE_SALVAGE);

        if (isEcBook) {
            AggregatedSalvage full = calculateSalvage(hand, 1.0);
            List<String> lore = new ArrayList<>();
            lore.add("§7Nghiền nát 1 cuốn sách phù phép trên tay");
            lore.add("§7để thu hồi Cấp độ XP và nguyên liệu bậc tương ứng:");
            lore.add("");
            lore.addAll(full.formatLoreLines());
            lore.add("");
            lore.add("§e▶ Bấm để phân rã sách ngay");

            inv.setItem(13, createIcon(Material.GRINDSTONE, "§6§lPhân Rã Sách Phù Phép", lore));
        } else {
            AggregatedSalvage half = calculateSalvage(hand, 0.5);
            AggregatedSalvage full = calculateSalvage(hand, 1.0);

            List<String> lore1 = new ArrayList<>();
            lore1.add("§7Gỡ sạch toàn bộ phù phép Vanilla + EnchantCraft");
            lore1.add("§7Giữ nguyên trang bị gốc trên tay (50% thưởng):");
            lore1.add("");
            lore1.addAll(half.formatLoreLines());
            lore1.add("");
            lore1.add("§a▶ Bấm để tẩy phù phép & giữ đồ");

            List<String> lore2 = new ArrayList<>();
            lore2.add("§7Phá hủy vĩnh viễn trang bị để thu hồi 100% tài nguyên");
            lore2.add("§cCảnh báo: Món đồ trên tay sẽ biến mất hoàn toàn!");
            lore2.add("");
            lore2.addAll(full.formatLoreLines());
            lore2.add("");
            lore2.add("§c▶ Bấm để phân giải hoàn toàn");

            inv.setItem(11, createIcon(Material.GRINDSTONE, "§a§l[Lựa chọn 1] Tẩy Phù Phép & Giữ Đồ", lore1));
            inv.setItem(15, createIcon(Material.LAVA_BUCKET, "§c§l[Lựa chọn 2] Phân Giải Hoàn Toàn", lore2));
        }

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
                if (book != null) {
                    HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(book);
                    for (ItemStack left : overflow.values()) {
                        player.getWorld().dropItemNaturally(player.getLocation(), left);
                    }
                }
            } else if (plugin.getEnchantManager().isForbiddenEnchant(key)) {
                plugin.getForbiddenManager().releaseForbidden(player, key);
            }

            player.playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 1.0f, 1.1f);
            player.sendMessage("§aĐã gỡ phù phép thành công (tốn §e" + cost + " cấp XP§a)!");
            openSingleDisenchantGui(player);
            return;
        }

        if (title.equals(TITLE_SALVAGE)) {
            ItemStack hand = player.getInventory().getItemInMainHand();
            if (hand.getType().isAir()) {
                player.closeInventory();
                return;
            }

            // Trường hợp 1: Phân rã Sách Phù Phép
            if (hand.getType() == Material.ENCHANTED_BOOK && slot == 13) {
                String[] bookData = plugin.getEnchantManager().getBookData(hand);
                if (bookData == null) {
                    player.closeInventory();
                    return;
                }
                AggregatedSalvage reward = calculateSalvage(hand, 1.0);
                if (hand.getAmount() > 1) {
                    hand.setAmount(hand.getAmount() - 1);
                } else {
                    player.getInventory().setItemInMainHand(null);
                }

                if (plugin.getEnchantManager().isForbiddenEnchant(bookData[0])) {
                    plugin.getForbiddenManager().releaseForbidden(player, bookData[0]);
                }

                grantSalvageReward(player, reward);
                player.playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 1.0f, 1.2f);
                player.sendMessage("§aĐã phân rã sách phù phép thành công (§e+" + reward.levels + " Cấp XP §avà nguyên liệu)!");
                player.closeInventory();
                return;
            }

            // Trường hợp 2: Phân rã Trang Bị
            Map<String, Integer> ecMap = plugin.getEnchantManager().getItemEnchants(hand);
            if (ecMap.isEmpty() && hand.getEnchantments().isEmpty()) {
                player.closeInventory();
                return;
            }

            if (slot == 11) {
                AggregatedSalvage reward = calculateSalvage(hand, 0.5);
                for (String id : ecMap.keySet()) {
                    if (plugin.getEnchantManager().isForbiddenEnchant(id)) {
                        plugin.getForbiddenManager().releaseForbidden(player, id);
                    }
                }
                for (Enchantment e : new ArrayList<>(hand.getEnchantments().keySet())) {
                    hand.removeEnchantment(e);
                }
                plugin.getEnchantManager().clearAllCustomEnchants(hand);
                grantSalvageReward(player, reward);
                player.playSound(player.getLocation(), Sound.BLOCK_GRINDSTONE_USE, 1.0f, 1.2f);
                player.sendMessage("§aĐã tẩy sạch toàn bộ phù phép và giữ nguyên đồ (§e+" + reward.levels + " Cấp XP §avà nguyên liệu)!");
                player.closeInventory();
            } else if (slot == 15) {
                AggregatedSalvage reward = calculateSalvage(hand, 1.0);
                for (String id : ecMap.keySet()) {
                    if (plugin.getEnchantManager().isForbiddenEnchant(id)) {
                        plugin.getForbiddenManager().releaseForbidden(player, id);
                    }
                }
                hand.setAmount(0);
                grantSalvageReward(player, reward);
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 0.8f);
                player.sendMessage("§6Đã phân giải hoàn toàn trang bị nhận §e+" + reward.levels + " Cấp XP §6và nguyên liệu!");
                player.closeInventory();
            }
        }
    }

    private static String formatMaterialName(Material mat) {
        return switch (mat) {
            case EMERALD -> "Ngọc Lục Bảo";
            case DIAMOND -> "Kim Cương";
            case ANCIENT_DEBRIS -> "Mảnh Vỡ Cổ Đại";
            case NETHERITE_INGOT -> "Thỏi Netherite";
            case NETHERITE_BLOCK -> "Khối Netherite";
            case NETHER_STAR -> "Sao Nether";
            case GOLD_INGOT -> "Thỏi Vàng";
            default -> mat.name();
        };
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
