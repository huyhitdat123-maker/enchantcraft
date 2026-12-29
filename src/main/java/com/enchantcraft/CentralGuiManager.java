package com.enchantcraft;

import com.enchantcraft.enchants.CustomEnchant;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerQuitEvent;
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
    private static final String TITLE_COMBO = "§8§lCOMBO PHÙ PHÉP ĐỀ XUẤT";
    private static final String TITLE_LIBRARY_PREFIX = "§8§lTHƯ VIỆN PHÙ PHÉP §8(";

    private final Map<UUID, Integer> libraryPage = new HashMap<>();
    // Trạng thái mở khóa lấy trực tiếp Combo Đề Xuất (/setecmokhoa)
    private final Set<UUID> unlockedComboOps = new HashSet<>();
    // Danh sách combo lẻ (hàng 1) & 5 set giáp đầy đủ (hàng 2)
    private List<ComboEntry> comboEntries;

    private record ComboItemSpec(Material material, String displayName, Map<String, Integer> enchants) {}

    private record ComboEntry(
            int slot,
            Material icon,
            String displayName,
            String role,
            boolean isArmorSet,
            List<ComboItemSpec> items
    ) {
        List<String> collectForbiddenIds(EnchantCraftPlugin plugin) {
            List<String> result = new ArrayList<>();
            for (ComboItemSpec spec : items) {
                for (String id : spec.enchants().keySet()) {
                    if (plugin.getForbiddenManager().isForbidden(id) && !result.contains(id)) {
                        result.add(id);
                    }
                }
            }
            return result;
        }
    }

    public CentralGuiManager(EnchantCraftPlugin plugin) {
        this.plugin = plugin;
        this.comboEntries = buildComboEntries();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        openMainHub(player);
        return true;
    }

    // =========================================================================
    // TRẠNG THÁI MỞ KHÓA /setecmokhoa
    // =========================================================================

    public boolean isComboUnlocked(UUID uuid) {
        return uuid != null && unlockedComboOps.contains(uuid);
    }

    public boolean toggleComboUnlock(Player player) {
        UUID uuid = player.getUniqueId();
        if (unlockedComboOps.remove(uuid)) {
            return false;
        }
        unlockedComboOps.add(uuid);
        return true;
    }

    public void setComboUnlock(Player player, boolean unlocked) {
        if (player == null) return;
        if (unlocked) {
            unlockedComboOps.add(player.getUniqueId());
        } else {
            unlockedComboOps.remove(player.getUniqueId());
        }
    }

    public void clearComboUnlocks() {
        unlockedComboOps.clear();
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        unlockedComboOps.remove(event.getPlayer().getUniqueId());
        libraryPage.remove(event.getPlayer().getUniqueId());
    }

    // =========================================================================
    // MENU CHÍNH (/ce)
    // =========================================================================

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

        inv.setItem(19, createIcon(Material.ENCHANTED_BOOK, "§e§lQuy Tắc Ép Sách", List.of(
                "§7Chuột phải sách vào trang bị trong túi đồ:",
                "§a• 50% Thành công: §7Khắc ấn phù phép lên đồ",
                "§e• 30% Thất bại an toàn: §7Mất sách, giữ nguyên đồ",
                "§c• 20% Quá tải nổ đồ: §7Mất sách và vỡ trang bị",
                "§8(7 sách Cấm Kỵ được bảo vệ không nổ đồ)"
        )));

        inv.setItem(21, createIcon(Material.NETHERITE_CHESTPLATE, "§c§l⚔ Combo Đề Xuất §e(v2.1)", List.of(
                "§7Gồm §f16 combo trang bị lẻ §7+ §b5 Set Giáp Đầy Đủ",
                "§7Mỗi món tối đa 6 phù phép & kèm §afull Vanilla max cấp",
                "§7OP gõ §e/setecmokhoa §7để chuột phải lấy trực tiếp!",
                "",
                "§e▶ Bấm để mở bảng Combo Đề Xuất"
        )));

        inv.setItem(23, createIcon(Material.NETHER_STAR, "§4§lBảng Vàng Tuyệt Học Cấm Kỵ", buildForbiddenStatusLore()));

        inv.setItem(25, createIcon(Material.BARRIER, "§c§lĐóng Menu", List.of(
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
        names.put("sat_thu", "§8Sát Thủ");
        names.put("hien_te", "§cHiến Tế");
        names.put("kiem_chi_cuc_tieu_thien", "§6Kiếm Chi Cực: Tiêu Thiên");

        // Đọc trực tiếp từ ForbiddenManager (nguồn dữ liệu chuẩn forbidden_owners.yml)
        for (Map.Entry<String, String> entry : names.entrySet()) {
            String ownerName = plugin.getForbiddenManager().getOwnerDisplayName(entry.getKey());
            String status = (ownerName == null) ? "§aVô chủ" : "§c" + ownerName;
            lore.add("§7• " + entry.getValue() + "§7: " + status);
        }
        return lore;
    }

    // =========================================================================
    // MENU COMBO PHÙ PHÉP ĐỀ XUẤT (9 MÓN LẺ + 5 SET GIÁP + FULL VANILLA)
    // =========================================================================

    public void openComboGui(Player player) {
        Inventory inv = Bukkit.createInventory(null, 36, TITLE_COMBO);
        boolean canTake = hasComboAdminPermission(player) && isComboUnlocked(player.getUniqueId());

        for (ComboEntry entry : comboEntries) {
            List<String> lore = new ArrayList<>();
            lore.add("§7Vai trò: §f" + entry.role());

            List<String> fbIds = entry.collectForbiddenIds(plugin);
            if (!fbIds.isEmpty()) {
                lore.add("§4⚠ Chứa Cấm Kỵ: §c" + formatEnchantName(fbIds.get(0)));
            }
            lore.add("");

            if (entry.isArmorSet()) {
                for (ComboItemSpec spec : entry.items()) {
                    lore.add("§b▸ " + formatMaterialShort(spec.material()) + " §7(" + spec.enchants().size() + " sách):");
                    lore.add(" §f" + formatEnchantList(spec.enchants()));
                }
            } else {
                ComboItemSpec spec = entry.items().get(0);
                lore.add("§7Trang bị: §f" + formatMaterialShort(spec.material()) + " §8(+Full Vanilla)");
                lore.add("§7Phù phép (" + spec.enchants().size() + " sách):");
                for (Map.Entry<String, Integer> e : spec.enchants().entrySet()) {
                    String prefix = plugin.getForbiddenManager().isForbidden(e.getKey()) ? "§4• " : "§e• ";
                    lore.add(prefix + formatEnchantName(e.getKey()) + " §7Cấp " + e.getValue());
                }
            }

            lore.add("");
            lore.add("§7• Chuột trái: §fGửi tóm tắt combo ra chat");
            if (canTake) {
                lore.add("§a• Chuột phải: §lNhận thẳng trang bị (kèm Vanilla)");
                lore.add("§b• Shift + Chuột phải: §lNhận trọn bộ sách rời");
            } else if (hasComboAdminPermission(player)) {
                lore.add("§e• Gõ /setecmokhoa để mở khóa chuột phải lấy đồ");
            } else {
                lore.add("§8🔒 Chế độ lấy nhanh đang khóa");
            }

            inv.setItem(entry.slot(), createIcon(entry.icon(), entry.displayName(), lore));
        }

        inv.setItem(30, createIcon(Material.ARROW, "§7« Quay lại Menu /ce", List.of()));

        if (canTake) {
            inv.setItem(32, createIcon(Material.LIME_DYE, "§a§lChế Độ Lấy Nhanh: ĐÃ MỞ", List.of(
                    "§7OP có thể §aChuột Phải §7nhận đồ kèm Vanilla",
                    "§7hoặc §bShift + Chuột Phải §7nhận sách rời.",
                    "§8Gõ /setecmokhoa off để khóa lại."
            )));
        } else {
            inv.setItem(32, createIcon(Material.GRAY_DYE, "§c§lChế Độ Lấy Nhanh: ĐANG KHÓA", List.of(
                    hasComboAdminPermission(player)
                            ? "§eGõ /setecmokhoa §7để mở khóa chuột phải."
                            : "§7Chỉ quản trị viên (OP) mới có thể lấy trực tiếp."
            )));
        }

        player.openInventory(inv);
        player.playSound(player.getLocation(), Sound.ITEM_ARMOR_EQUIP_NETHERITE, 0.8f, 1.1f);
    }

    private boolean hasComboAdminPermission(Player player) {
        return player.isOp() || player.hasPermission("enchantcraft.admin.combo");
    }

    private void handleComboClick(Player player, InventoryClickEvent event, int slot) {
        if (slot == 30) {
            openMainHub(player);
            return;
        }
        ComboEntry entry = null;
        for (ComboEntry ce : comboEntries) {
            if (ce.slot() == slot) {
                entry = ce;
                break;
            }
        }
        if (entry == null) return;

        // Chuột trái: in tóm tắt ra chat
        if (event.isLeftClick()) {
            player.sendMessage("§8§m----------------------------------------");
            player.sendMessage(entry.displayName() + " §7— " + entry.role());
            for (ComboItemSpec spec : entry.items()) {
                player.sendMessage("§b• " + formatMaterialShort(spec.material()) + "§7: §f" + formatEnchantList(spec.enchants()));
            }
            player.sendMessage("§8§m----------------------------------------");
            return;
        }

        if (!event.isRightClick()) return;

        if (!hasComboAdminPermission(player)) {
            player.sendMessage("§cChỉ OP mới có thể lấy trực tiếp Combo Đề Xuất!");
            return;
        }
        if (!isComboUnlocked(player.getUniqueId())) {
            player.sendMessage("§eChế độ lấy nhanh đang khóa! Hãy gõ §6/setecmokhoa §erồi vào lại menu.");
            return;
        }

        // Kiểm tra an toàn quyền sở hữu Cấm Kỵ (không cướp quyền của người chơi khác)
        List<String> fbIds = entry.collectForbiddenIds(plugin);
        for (String fbId : fbIds) {
            UUID owner = plugin.getForbiddenManager().getOwner(fbId);
            if (owner != null && !owner.equals(player.getUniqueId())) {
                String ownerName = plugin.getForbiddenManager().getOwnerDisplayName(fbId);
                player.sendMessage("§4[Cấm Kỵ] §cKhông thể lấy combo vì §e" + formatEnchantName(fbId)
                        + " §cđang thuộc về §f" + ownerName + "§c! (Dùng /ec resetforbidden " + fbId + " nếu muốn đặt lại)");
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                return;
            }
            String myOwned = plugin.getForbiddenManager().getPlayerForbidden(player.getUniqueId());
            if (myOwned != null && !myOwned.equals(fbId)) {
                player.sendMessage("§4[Cấm Kỵ] §cBạn đang sở hữu Cấm Kỵ §e" + formatEnchantName(myOwned)
                        + " §cnên không thể giữ thêm §e" + formatEnchantName(fbId) + "§c!");
                player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                return;
            }
        }

        int requiredSlots = event.isShiftClick() ? entry.items().stream().mapToInt(i -> i.enchants().size()).sum() : entry.items().size();
        long freeSlots = Arrays.stream(player.getInventory().getStorageContents()).filter(i -> i == null || i.getType().isAir()).count();
        if (freeSlots < requiredSlots) {
            player.sendMessage("§cCần ít nhất " + requiredSlots + " ô trống để nhận combo này.");
            return;
        }
        if (fbIds.size() > 1) {
            player.sendMessage("§cCombo chứa nhiều hơn một Cấm Kỵ.");
            return;
        }
        for (ComboItemSpec spec : entry.items()) {
            if (!plugin.getEnchantManager().validSet(spec.material(), spec.enchants())) {
                player.sendMessage("§cCombo không hợp lệ. Hãy báo quản trị viên.");
                return;
            }
        }
        if (!fbIds.isEmpty() && !plugin.getForbiddenManager().tryIssue(player, fbIds.get(0))) {
            player.sendMessage("§cCấm Kỵ đã được cấp hoặc bạn đã sở hữu một Cấm Kỵ.");
            return;
        }

        // Shift + Chuột phải: nhận trọn bộ sách rời
        if (event.isShiftClick()) {
            int givenBooks = 0;
            List<String> missingIds = new ArrayList<>();
            for (ComboItemSpec spec : entry.items()) {
                for (Map.Entry<String, Integer> e : spec.enchants().entrySet()) {
                    ItemStack book = plugin.getEnchantManager().createEnchantBook(e.getKey(), e.getValue());
                    if (book != null) {
                        giveItemOrDrop(player, book);
                        givenBooks++;
                    } else {
                        missingIds.add(e.getKey());
                    }
                }
            }
            for (String fbId : fbIds) {
                if (!plugin.getForbiddenManager().isAlreadyClaimed(fbId)) {
                    plugin.getForbiddenManager().claimForbidden(player, fbId);
                }
            }
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.2f);
            player.sendMessage("§a✔ Đã nhận §e" + givenBooks + " cuốn sách rời §acủa " + entry.displayName() + "§a!");
            if (!missingIds.isEmpty()) {
                player.sendMessage("§e⚠ Chưa có trong enchants.yml: §7" + String.join(", ", missingIds));
            }
            return;
        }

        // Chuột phải: nhận thẳng trang bị kèm FULL VANILLA MAX CẤP + phù phép EC (gọi trực tiếp EnchantManager.applyEnchant)
        int customAttached = 0;
        List<String> missingIds = new ArrayList<>();
        for (ComboItemSpec spec : entry.items()) {
            ItemStack item = createVanillaMaxItem(spec.material(), spec.displayName());
            for (Map.Entry<String, Integer> e : spec.enchants().entrySet()) {
                if (plugin.getEnchantManager().applyEnchant(item, e.getKey(), e.getValue())) {
                    customAttached++;
                } else {
                    if (!missingIds.contains(e.getKey())) {
                        missingIds.add(e.getKey());
                    }
                }
            }
            giveItemOrDrop(player, item);
        }

        for (String fbId : fbIds) {
            if (!plugin.getForbiddenManager().isAlreadyClaimed(fbId)) {
                plugin.getForbiddenManager().claimForbidden(player, fbId);
            }
        }

        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.2f);
        player.sendMessage("§a✔ Đã nhận " + entry.displayName() + " §a(đã gắn §e" + customAttached + " §aphù phép EC + full Vanilla max cấp)!");
        if (!missingIds.isEmpty()) {
            player.sendMessage("§e⚠ Các ID chưa có trong enchants.yml: §7" + String.join(", ", missingIds));
        }
    }

    /**
     * Gắn full phù phép Vanilla max cấp hợp lệ (không xung khắc, bỏ Thorns/Knockback để chuẩn PvP EC).
     * Thực hiện TRƯỚC khi ghi EC để EnchantManager không ẩn tooltip hay đè Unbreaking I giả.
     */
    private ItemStack createVanillaMaxItem(Material mat, String displayName) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        meta.setDisplayName(displayName);
        switch (mat) {
            case MACE -> {
                addVanilla(meta, "density", 5);
                addVanilla(meta, "wind_burst", 3);
                addVanilla(meta, "fire_aspect", 2);
                addVanilla(meta, "unbreaking", 3);
                addVanilla(meta, "mending", 1);
            }
            case NETHERITE_SWORD -> {
                addVanilla(meta, "sharpness", 5);
                addVanilla(meta, "sweeping_edge", 3);
                addVanilla(meta, "fire_aspect", 2);
                addVanilla(meta, "looting", 3);
                addVanilla(meta, "unbreaking", 3);
                addVanilla(meta, "mending", 1);
            }
            case NETHERITE_AXE -> {
                addVanilla(meta, "sharpness", 5);
                addVanilla(meta, "efficiency", 5);
                addVanilla(meta, "unbreaking", 3);
                addVanilla(meta, "mending", 1);
            }
            case BOW -> {
                addVanilla(meta, "power", 5);
                addVanilla(meta, "punch", 2);
                addVanilla(meta, "flame", 1);
                addVanilla(meta, "infinity", 1);
                addVanilla(meta, "unbreaking", 3);
            }
            case TRIDENT -> {
                addVanilla(meta, "loyalty", 3);
                addVanilla(meta, "impaling", 5);
                addVanilla(meta, "unbreaking", 3);
                addVanilla(meta, "mending", 1);
            }
            case FISHING_ROD -> {
                addVanilla(meta, "luck_of_the_sea", 3);
                addVanilla(meta, "lure", 3);
                addVanilla(meta, "unbreaking", 3);
                addVanilla(meta, "mending", 1);
            }
            case NETHERITE_PICKAXE -> {
                addVanilla(meta, "efficiency", 5);
                addVanilla(meta, "fortune", 3);
                addVanilla(meta, "unbreaking", 3);
                addVanilla(meta, "mending", 1);
            }
            case NETHERITE_HELMET -> {
                addVanilla(meta, "protection", 4);
                addVanilla(meta, "respiration", 3);
                addVanilla(meta, "aqua_affinity", 1);
                addVanilla(meta, "unbreaking", 3);
                addVanilla(meta, "mending", 1);
            }
            case NETHERITE_CHESTPLATE -> {
                addVanilla(meta, "protection", 4);
                addVanilla(meta, "unbreaking", 3);
                addVanilla(meta, "mending", 1);
            }
            case NETHERITE_LEGGINGS -> {
                addVanilla(meta, "protection", 4);
                addVanilla(meta, "swift_sneak", 3);
                addVanilla(meta, "unbreaking", 3);
                addVanilla(meta, "mending", 1);
            }
            case NETHERITE_BOOTS -> {
                addVanilla(meta, "protection", 4);
                addVanilla(meta, "feather_falling", 4);
                addVanilla(meta, "depth_strider", 3);
                addVanilla(meta, "soul_speed", 3);
                addVanilla(meta, "unbreaking", 3);
                addVanilla(meta, "mending", 1);
            }
            default -> {
                addVanilla(meta, "unbreaking", 3);
                addVanilla(meta, "mending", 1);
            }
        }
        item.setItemMeta(meta);
        return item;
    }

    private void addVanilla(ItemMeta meta, String minecraftKey, int level) {
        Enchantment ench = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(minecraftKey));
        if (ench != null) {
            meta.addEnchant(ench, level, false);
        }
    }

    private List<ComboEntry> buildComboEntries() {
        List<ComboEntry> list = new ArrayList<>();

        // --- HÀNG 1 (slots 0..8): 9 COMBO TRANG BỊ LẺ ---
        list.add(new ComboEntry(0, Material.MACE, "§6§lChùy Bộc Phá Liên Hoàn", "Dồn sát thương lao cao", false, List.of(
                new ComboItemSpec(Material.MACE, "§6§lChùy Bộc Phá Liên Hoàn", orderedMap(
                        "boc_pha", 3, "tram_hon", 5, "diet_than", 5,
                        "bom_no_mau", 3, "troi_chan", 5, "lien_ket", 1
                ))
        )));
        list.add(new ComboEntry(1, Material.NETHERITE_SWORD, "§4§lKhổ Kiếm Trảm Thiên", "Sát thương cực đại (1 Cấm Kỵ)", false, List.of(
                new ComboItemSpec(Material.NETHERITE_SWORD, "§4§lKhổ Kiếm Trảm Thiên", orderedMap(
                        "kiem_chi_cuc_tieu_thien", 1, "doan_lang", 3, "ao_anh_tram", 3,
                        "bach_ho", 3, "dinh_than_thuat", 3, "kiem_than", 1
                ))
        )));
        list.add(new ComboEntry(2, Material.NETHERITE_SWORD, "§5§lSát Thủ Bóng Đêm", "Cơ động ám sát & phản chiêu", false, List.of(
                new ComboItemSpec(Material.NETHERITE_SWORD, "§5§lSát Thủ Bóng Đêm", orderedMap(
                        "ao_anh_tram", 3, "bom_no_mau", 3, "doan_lang", 3,
                        "dinh_than_thuat", 3, "ke_ve_chieu_thuc", 1, "lien_ket", 1
                ))
        )));
        list.add(new ComboEntry(3, Material.NETHERITE_CHESTPLATE, "§b§lTank Thái Cực Bất Diệt", "Chống chịu & phản đòn", false, List.of(
                new ComboItemSpec(Material.NETHERITE_CHESTPLATE, "§b§lGiáp Thái Cực Bất Diệt", orderedMap(
                        "huyen_vu", 3, "thai_cuc", 3, "giap_gaia", 5,
                        "cuu_ngu_chi_ton", 3, "ky_lan", 3, "ke_mang_guong", 3
                ))
        )));
        list.add(new ComboEntry(4, Material.NETHERITE_BOOTS, "§a§lCơ Động Phản Công", "Tốc biến thủy lục & tua thời gian", false, List.of(
                new ComboItemSpec(Material.NETHERITE_BOOTS, "§a§lGiày Cơ Động Phản Công", orderedMap(
                        "bach_long_ma", 3, "can_dau_van", 4, "khinh_cong", 5,
                        "ban_co_sinh_co", 3, "nghich_ly_thoi_gian", 3, "lien_ket", 1
                ))
        )));
        list.add(new ComboEntry(5, Material.BOW, "§e§lXạ Thủ Khống Chế", "Gom mục tiêu & khóa kỹ năng", false, List.of(
                new ComboItemSpec(Material.BOW, "§e§lCung Xạ Thủ Khống Chế", orderedMap(
                        "lien_kich", 5, "tho_sao_bang", 3, "dao_lon_trong_luc", 3,
                        "chu_tuoc", 3, "ban_tia", 3, "vung_tinh_lang", 3
                ))
        )));
        list.add(new ComboEntry(6, Material.NETHERITE_HELMET, "§d§lMũ Nhãn Lực", "Soi xuyên tường & khắc chế skill", false, List.of(
                new ComboItemSpec(Material.NETHERITE_HELMET, "§d§lMũ Nhãn Lực", orderedMap(
                        "hoa_nhan_kim_tinh", 3, "thien_nhan", 3, "hoa_da_trung_phat", 3,
                        "can_can_trong_tai", 3, "cong_huong_am_thanh", 3, "lien_ket", 1
                ))
        )));
        list.add(new ComboEntry(7, Material.NETHERITE_PICKAXE, "§3§lThợ Mỏ Đại Gia", "Đào nhanh 3x3 & tự sửa XP", false, List.of(
                new ComboItemSpec(Material.NETHERITE_PICKAXE, "§3§lCuốc Thợ Mỏ Đại Gia", orderedMap(
                        "dao_3x3", 1, "dao_mach_quang", 5, "nung_quang", 1,
                        "khoi_hoa", 5, "chuot_chui", 5, "chiet_xuat_sinh_luc", 3
                ))
        )));
        list.add(new ComboEntry(8, Material.NETHERITE_AXE, "§c§lRìu Phá Khiên", "Câm lặng & phá giáp hạng nặng", false, List.of(
                new ComboItemSpec(Material.NETHERITE_AXE, "§c§lRìu Phá Khiên", orderedMap(
                        "cong_huong_am_thanh", 3, "thuong_khung", 3, "diet_than", 5,
                        "tram_hon", 5, "dao_lon_trong_luc", 3, "long_no", 3
                ))
        )));

        // --- HÀNG 2 (slots 11..15): 5 SET GIÁP ĐẦY ĐỦ (4 MÓN/SET) ---
        list.add(new ComboEntry(11, Material.GOLDEN_CHESTPLATE, "§6§lSet 1: Tứ Thánh Chân Long", "Tank đầu trận & bảo hộ team", true, List.of(
                new ComboItemSpec(Material.NETHERITE_HELMET, "§6§lMũ Tứ Thánh Chân Long", orderedMap(
                        "cuu_ngu_chi_ton", 3, "thien_nhan", 3, "ho_than", 5, "chuc_phuc", 5, "tu_sua", 5, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_CHESTPLATE, "§6§lÁo Tứ Thánh Chân Long", orderedMap(
                        "tu_thanh", 3, "giap_gaia", 5, "nguyen_phuong", 1, "ao_choang_ra", 5, "trau_bo", 5, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_LEGGINGS, "§6§lQuần Tứ Thánh Chân Long", orderedMap(
                        "huyen_vu", 3, "ky_lan", 3, "thai_cuc", 3, "phan_chan", 5, "giap_ao", 5, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_BOOTS, "§6§lGiày Tứ Thánh Chân Long", orderedMap(
                        "khinh_cong", 5, "can_dau_van", 4, "luot_gio", 3, "no_bung", 1, "phi_thien", 5, "lien_ket", 1
                ))
        )));

        list.add(new ComboEntry(12, Material.NETHERITE_CHESTPLATE, "§4§lSet 2: Ác Ma Thích Nghi", "Solo 1v1 câu máu (1 Cấm Kỵ)", true, List.of(
                new ComboItemSpec(Material.NETHERITE_HELMET, "§4§lMũ Ác Ma Thích Nghi", orderedMap(
                        "hoa_da_trung_phat", 3, "hoa_nhan_kim_tinh", 3, "thien_nhan", 3, "ho_than", 5, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_CHESTPLATE, "§4§lÁo Ác Ma Thích Nghi", orderedMap(
                        "thich_nghi", 1, "giap_gaia", 5, "ke_mang_guong", 3, "phan_chan", 5, "tu_sua", 5, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_LEGGINGS, "§4§lQuần Ác Ma Thích Nghi", orderedMap(
                        "thai_cuc", 3, "can_can_trong_tai", 3, "huyen_vu", 3, "nghich_ly_thoi_gian", 3, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_BOOTS, "§4§lGiày Ác Ma Thích Nghi", orderedMap(
                        "ban_co_sinh_co", 3, "khinh_cong", 5, "can_dau_van", 4, "luot_gio", 3, "lien_ket", 1
                ))
        )));

        list.add(new ComboEntry(13, Material.ECHO_SHARD, "§5§lSet 3: Thức Thần Phản Kích", "Triệu hồi Warden & chống hội đồng", true, List.of(
                new ComboItemSpec(Material.NETHERITE_HELMET, "§5§lMũ Thức Thần Phản Kích", orderedMap(
                        "hoa_nhan_kim_tinh", 3, "cuu_ngu_chi_ton", 3, "mat_sang", 5, "chuc_phuc", 5, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_CHESTPLATE, "§5§lÁo Thức Thần Phản Kích", orderedMap(
                        "thuc_than", 1, "ke_mang_guong", 3, "phuong_hoang", 1, "can_mon", 3, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_LEGGINGS, "§5§lQuần Thức Thần Phản Kích", orderedMap(
                        "huyen_vu", 3, "nghich_ly_thoi_gian", 3, "ky_lan", 3, "thai_cuc", 3, "can_khon", 5, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_BOOTS, "§5§lGiày Thức Thần Phản Kích", orderedMap(
                        "bach_long_ma", 3, "ban_co_sinh_co", 3, "khinh_cong", 5, "ki_sinh", 3, "lien_ket", 1
                ))
        )));

        list.add(new ComboEntry(14, Material.IRON_CHESTPLATE, "§8§lSet 4: Tĩnh Lặng Đấu Trường", "Khắc chế skill, ép đấu tay đôi", true, List.of(
                new ComboItemSpec(Material.NETHERITE_HELMET, "§8§lMũ Tĩnh Lặng Đấu Trường", orderedMap(
                        "hoa_da_trung_phat", 3, "hoa_nhan_kim_tinh", 3, "thien_nhan", 3, "ho_than", 5, "mat_sang", 5, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_CHESTPLATE, "§8§lÁo Tĩnh Lặng Đấu Trường", orderedMap(
                        "giap_gaia", 5, "ke_mang_guong", 3, "phan_chan", 5, "tu_sua", 5, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_LEGGINGS, "§8§lQuần Tĩnh Lặng Đấu Trường", orderedMap(
                        "vung_tinh_lang", 3, "can_can_trong_tai", 3, "thai_cuc", 3, "huyen_vu", 3, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_BOOTS, "§8§lGiày Tĩnh Lặng Đấu Trường", orderedMap(
                        "ban_co_sinh_co", 3, "khinh_cong", 5, "can_dau_van", 4, "luot_gio", 3, "lien_ket", 1
                ))
        )));

        list.add(new ComboEntry(15, Material.DIAMOND_CHESTPLATE, "§b§lSet 5: Thần Tốc Thủy Lục", "Cơ động truy sát mọi địa hình", true, List.of(
                new ComboItemSpec(Material.NETHERITE_HELMET, "§b§lMũ Thần Tốc Thủy Lục", orderedMap(
                        "thien_nhan", 3, "hoa_nhan_kim_tinh", 3, "doi_mat_bien_ca", 3, "ho_than", 5, "no_bung", 1, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_CHESTPLATE, "§b§lÁo Thần Tốc Thủy Lục", orderedMap(
                        "ke_mang_guong", 3, "tu_thanh", 3, "ao_choang_ra", 5, "can_mon", 3, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_LEGGINGS, "§b§lQuần Thần Tốc Thủy Lục", orderedMap(
                        "nghich_ly_thoi_gian", 3, "huyen_vu", 3, "thai_cuc", 3, "thuy_than", 5, "lien_ket", 1
                )),
                new ComboItemSpec(Material.NETHERITE_BOOTS, "§b§lGiày Thần Tốc Thủy Lục", orderedMap(
                        "bach_long_ma", 3, "can_dau_van", 4, "khinh_cong", 5, "buoc_nhay", 3, "luot_gio", 3, "lien_ket", 1
                ))
        )));

        addNewCombo(list, 18, Material.NETHERITE_SWORD, "Kiếm Khách Nghênh Kiếm", "Đỡ đòn chính xác", "nghenh_kiem", "bach_ho", "long_no", "cuong_ep");
        addNewCombo(list, 19, Material.NETHERITE_SWORD, "Trảm Ảnh Ma Kiếm", "Đánh bóng đối thủ", "tram_anh_doat_hon", "kiem_than", "hap_huyet", "long_no");
        addNewCombo(list, 20, Material.BOW, "Tam Tinh Thần Cung", "Bố trí trận địa tên", "tam_tinh_dinh_tien", "ban_tia", "tho_sao_bang");
        addNewCombo(list, 21, Material.MACE, "Chùy Địa Chấn", "Khống chế và giảm hồi máu", "dia_chan_hoan", "doan_mach", "diet_than", "tram_hon");
        addNewCombo(list, 22, Material.TRIDENT, "Chiến Kỳ Hải Thần", "Hỗ trợ bang hội", "chien_ky_bat_diet", "hoi_thuong", "thuong_xuyen_pha");
        addNewCombo(list, 23, Material.FISHING_ROD, "Cần Câu Thiên Môn", "Liên kết không gian", "luong_gioi_thien_mon");
        addNewCombo(list, 24, Material.NETHERITE_CHESTPLATE, "Thiên Luật Thần Giáp", "Ba hồi phán quyết", "thien_luat_tam_hoi_phan_quyet", "giap_gaia", "ho_lo_duoc_su", "chuc_phuc");
        return normalize(list);
    }

    private void addNewCombo(List<ComboEntry> list, int slot, Material mat, String name, String role, String... ids) {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (String id : ids) {
            CustomEnchant e = plugin.getEnchantManager().getEnchant(id);
            if (e != null) map.put(id, e.getMaxLevel());
        }
        list.add(new ComboEntry(slot, mat, "§6§l" + name, role, false, List.of(new ComboItemSpec(mat, "§6§l" + name, map))));
    }

    private List<ComboEntry> normalize(List<ComboEntry> source) {
        List<ComboEntry> result = new ArrayList<>();
        EnchantManager em = plugin.getEnchantManager();
        for (ComboEntry entry : source) {
            List<ComboItemSpec> items = new ArrayList<>();
            for (ComboItemSpec spec : entry.items()) {
                Map<String, Integer> legal = new LinkedHashMap<>();
                List<String> ids = new ArrayList<>(spec.enchants().keySet());
                if (entry.slot() == 3) ids.add(0, "thai_cuc");
                if (entry.slot() == 5) ids.add(0, "vung_tinh_lang");
                if (spec.material() == Material.NETHERITE_LEGGINGS) ids.add("co_thanh");
                if (spec.material() == Material.NETHERITE_HELMET) ids.add("thien_co_kha_trac");
                if (spec.material() == Material.NETHERITE_CHESTPLATE) ids.add("ho_lo_duoc_su");
                if (spec.material() == Material.NETHERITE_BOOTS) ids.add("vo_thanh");
                ids.addAll(List.of("chat_luong_cao", "bao_hanh", "lien_ket", "tu_sua", "chuc_phuc", "ho_than", "giap_ao", "phan_chan", "giap_gaia", "long_no", "hap_huyet", "kho_heo_hoa", "troi_chan", "loi_dinh", "chem_lan", "cung_no", "ban_tia", "lien_kich", "chuot_chui", "dao_mach_quang"));
                for (String id : ids) {
                    if (legal.size() >= 6) break;
                    CustomEnchant ce = em.getEnchant(id);
                    if (ce == null || legal.containsKey(id)) continue;
                    int lv = Math.min(ce.getMaxLevel(), spec.enchants().getOrDefault(id, ce.getMaxLevel()));
                    Map<String, Integer> trial = new LinkedHashMap<>(legal);
                    trial.put(id, lv);
                    if (em.validSet(spec.material(), trial)) legal.put(id, lv);
                }
                items.add(new ComboItemSpec(spec.material(), spec.displayName(), legal));
            }
            result.add(new ComboEntry(entry.slot(), entry.icon(), entry.displayName(), entry.role(), entry.isArmorSet(), items));
        }
        return result;
    }

    public void rebuildCombos() { comboEntries = buildComboEntries(); }

    public String checkCombos() {
        int count = 0, invalid = 0;
        for (ComboEntry e : comboEntries) for (ComboItemSpec spec : e.items()) {
            count++;
            if (!plugin.getEnchantManager().validSet(spec.material(), spec.enchants())) invalid++;
        }
        return count + " trang bị, " + invalid + " món vi phạm.";
    }

    private static Map<String, Integer> orderedMap(Object... kv) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put((String) kv[i], (Integer) kv[i + 1]);
        }
        return m;
    }

    private String formatEnchantName(String id) {
        CustomEnchant ce = plugin.getEnchantManager().getEnchant(id);
        return ce != null ? ce.getDisplayName() : id;
    }

    private String formatEnchantList(Map<String, Integer> enchants) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, Integer> e : enchants.entrySet()) {
            parts.add(formatEnchantName(e.getKey()) + " " + e.getValue());
        }
        return String.join(", ", parts);
    }

    private String formatMaterialShort(Material mat) {
        return switch (mat) {
            case MACE -> "Chùy (Mace)";
            case NETHERITE_SWORD -> "Kiếm Netherite";
            case NETHERITE_AXE -> "Rìu Netherite";
            case BOW -> "Cung (Bow)";
            case TRIDENT -> "Đinh ba";
            case FISHING_ROD -> "Cần câu";
            case NETHERITE_PICKAXE -> "Cuốc Netherite";
            case NETHERITE_HELMET -> "Mũ Netherite";
            case NETHERITE_CHESTPLATE -> "Áo Netherite";
            case NETHERITE_LEGGINGS -> "Quần Netherite";
            case NETHERITE_BOOTS -> "Giày Netherite";
            default -> mat.name();
        };
    }

    private void giveItemOrDrop(Player player, ItemStack stack) {
        HashMap<Integer, ItemStack> overflow = player.getInventory().addItem(stack);
        for (ItemStack left : overflow.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), left);
        }
    }

    // =========================================================================
    // THƯ VIỆN PHÙ PHÉP
    // =========================================================================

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
            boolean isForbidden = plugin.getEnchantManager().isForbiddenEnchant(ce.getId())
                    || plugin.getForbiddenManager().isForbidden(ce.getId());

            Material iconMat = isForbidden ? Material.NETHERITE_SCRAP : Material.ENCHANTED_BOOK;
            String color = isForbidden ? "§4§l" : "§e";

            List<String> lore = new ArrayList<>();
            lore.add("§7Trang bị: §f" + ce.getTargetType().getLabel() + " §8| §7Cấp tối đa: §b" + ce.getMaxLevel());
            lore.add("§7Loại: " + (ce.isActiveSkill() ? "§6Kỹ năng chủ động" : "§bNội tại"));
            if (ce.getCooldown() > 0) lore.add("§7Hồi chiêu: §e" + ce.getCooldown() + " giây");
            StringBuilder line = new StringBuilder();
            for (String word : ce.getDescription().split(" ")) {
                if (line.length() + word.length() > 50) { lore.add("§f" + line); line.setLength(0); }
                line.append(word).append(' ');
            }
            if (!line.isEmpty()) lore.add("§f" + line);

            if (isForbidden) {
                String ownerName = plugin.getForbiddenManager().getOwnerDisplayName(ce.getId());
                if (ownerName == null) {
                    lore.add("§aTrạng thái: Chưa có chủ nhân (Độc bản)");
                } else {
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
    // CƠ CHẾ PHÂN RÃ: HOÀN TRẢ CẤP XP + VẬT PHẨM THEO BẬC SÁCH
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

        if (hand.getType() == Material.ENCHANTED_BOOK) {
            String[] bookData = plugin.getEnchantManager().getBookData(hand);
            if (bookData != null) {
                EnchantManager.SalvageReward reward = plugin.getEnchantManager().getSalvageRewardForEnchant(bookData[0]);
                agg.add(reward.levels(), reward.items(), multiplier);
                return agg;
            }
        }

        Map<String, Integer> ecMap = plugin.getEnchantManager().getItemEnchants(hand);
        for (String ecId : ecMap.keySet()) {
            EnchantManager.SalvageReward reward = plugin.getEnchantManager().getSalvageRewardForEnchant(ecId);
            agg.add(reward.levels(), reward.items(), multiplier);
        }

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
                giveItemOrDrop(player, new ItemStack(mat, stackAmt));
                remaining -= stackAmt;
            }
        }
    }

    public void openSalvageGui(Player player) {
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
                && !title.equals(TITLE_SALVAGE) && !title.equals(TITLE_COMBO) && !isLibrary) {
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

        if (title.equals(TITLE_COMBO)) {
            handleComboClick(player, event, slot);
            return;
        }

        if (title.equals(TITLE_MAIN)) {
            if (slot == 10) plugin.getEnchantManager().openRandomGui(player);
            else if (slot == 12) openSingleDisenchantGui(player);
            else if (slot == 14) openSalvageGui(player);
            else if (slot == 16) openLibraryGui(player, 1);
            else if (slot == 21) openComboGui(player);
            else if (slot == 25) player.closeInventory();
            return;
        }

        if (slot == 22) {
            openMainHub(player);
            return;
        }

        if (title.equals(TITLE_REMOVE) && event.getCurrentItem() != null
                && event.getCurrentItem().getType() == Material.ENCHANTED_BOOK
                && event.getCurrentItem().hasItemMeta()) {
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
                    giveItemOrDrop(player, book);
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

    @EventHandler
    public void onMenuDrag(org.bukkit.event.inventory.InventoryDragEvent event) {
        String title = event.getView().getTitle();
        if (title.equals(TITLE_MAIN) || title.equals(TITLE_COMBO) || title.equals(TITLE_REMOVE) || title.equals(TITLE_SALVAGE) || title.startsWith(TITLE_LIBRARY_PREFIX)) event.setCancelled(true);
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
