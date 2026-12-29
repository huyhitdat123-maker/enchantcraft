package com.enchantcraft;

import com.enchantcraft.CentralGuiManager.ComboEntry;
import com.enchantcraft.CentralGuiManager.ComboItemSpec;
import com.enchantcraft.enchants.CustomEnchant;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public final class Armory211 implements Listener {

    private final EnchantCraftPlugin plugin;
    private final EnchantManager em;
    private final CentralGuiManager gui;

    private List<ComboEntry> singles = List.of();
    private List<ComboEntry> sets = List.of();
    private List<ComboEntry> kits = List.of();

    private int generation;

    private static final Material[] ARMOR = {
            Material.NETHERITE_HELMET,
            Material.NETHERITE_CHESTPLATE,
            Material.NETHERITE_LEGGINGS,
            Material.NETHERITE_BOOTS
    };

    private static final String[] PARTS = {
            "Mũ", "Áo", "Quần", "Giày"
    };

    private static final String[] BONUSES = {
            "Trên 50% máu: giảm 5% sát thương.",
            "Dưới 50% máu: giảm 8% sát thương.",
            "Có 2 địch gần: giảm 10% sát thương.",
            "Bị Câm Lặng: giảm 9% sát thương.",
            "Dưới nước: giảm 8% sát thương.",
            "Giảm 30% sát thương lửa và dung nham.",
            "Dưới 40% máu: tăng 8% hồi phục.",
            "Đứng yên: giảm 8% sát thương.",
            "Cúi người: giảm 8% sát thương.",
            "Giảm 15% sát thương vụ nổ.",
            "Gần đồng đội: tăng 8% hồi phục.",
            "20% cơ hội giáp không mất độ bền.",
            "Chạy nhanh: giảm 12% sát thương đạn.",
            "Dưới Y=0: giảm 12% sát thương quái.",
            "Cuồng hóa: giảm thêm 10% sát thương."
    };

    private static final String DATA = """
L|NETHERITE_SWORD|Đoạn Lãng Kiếm Khách|Lướt chém xuyên đội hình|doan_lang bach_ho long_no kiem_than hap_huyet lien_ket
L|NETHERITE_SWORD|Tung Hoành Thiên Hạ|Kiếm trận diện rộng|tung_hoanh kiem_than bom_no_mau long_no chat_luong_cao lien_ket
L|NETHERITE_SWORD|Long Ngục Trấn Áp|Gom và khống chế mục tiêu|tu_long bach_ho troi_chan bang_phong long_no lien_ket
L|NETHERITE_SWORD|Kiếm Tiên Vạn Kiếm|Tấn công từ khoảng cách xa|van_kiem kiem_than loi_dinh hap_huyet chat_luong_cao lien_ket
L|BOW|Thần Cung Sát Thủ|Tụ lực và kết liễu|sat_thu ban_tia cung_no kho_heo_hoa chat_luong_cao lien_ket
L|NETHERITE_AXE|Rìu Tĩnh Lặng|Khắc chế hồi máu và kỹ năng|vung_tinh_lang doan_mach diet_than tram_hon long_no lien_ket
L|BOW|Khúc Xạ Thần Cung|Bắn nảy qua góc tường|khuc_xa kho_heo_hoa cung_no chat_luong_cao bao_hanh lien_ket
L|NETHERITE_PICKAXE|Kiến Trúc Sư Hư Không|Xây cầu và đo công trình|det_loi_hu_khong thuoc_tho_xay linh_cam_dia_nguc chuot_chui tu_sua lien_ket
L|NETHERITE_HOE|Thần Nông Đại Địa|Thu hoạch và phát triển cây|than_nong truyen_mam chiet_xuat_sinh_luc bao_hanh tu_sua lien_ket
L|FISHING_ROD|Dây Đu Thiên Không|Di chuyển bằng quán tính|day_du_vuot_vuc chat_luong_cao bao_hanh tu_sua lien_ket
L|NETHERITE_LEGGINGS|Quần Cô Thành|Phòng thủ khi bị hội đồng|can_can_trong_tai co_thanh giap_gaia phan_chan chat_luong_cao lien_ket
L|NETHERITE_HELMET|Ẩn Diện Thần Bí|Ngụy trang và trinh sát|thien_dien thien_nhan thien_co_kha_trac mat_than ho_than lien_ket
L|NETHERITE_SWORD|Thiên Kiếm Triều Lai|Kiếm trận Cấm Kỵ|van_kiem_trieu_lai kiem_than bach_ho long_no chat_luong_cao lien_ket
L|BOW|Chu Tước Liệt Hỏa|Cầu lửa và hỏa lực tầm xa|chu_tuoc cung_no lien_kich kho_heo_hoa chat_luong_cao lien_ket
A|Viêm Đế Phần Thiên|Thiêu đốt và khống chế diện rộng|hoa_nhan_kim_tinh thien_nhan mat_sang ho_than lien_ket|tu_thanh ao_choang_ra nguyen_phuong giap_gaia trau_bo lien_ket|cong_huong_am_thanh gai_doc giap_ao co_thanh tu_sua lien_ket|luot_gio khinh_cong phi_thien chuc_phuc bao_hanh lien_ket
A|Huyết Ma Bất Tử|Hồi phục và giao tranh kéo dài|cuu_ngu_chi_ton thien_nhan chuc_phuc ho_than lien_ket|can_mon phuong_hoang giap_gaia ho_lo_duoc_su trau_bo lien_ket|nghich_ly_thoi_gian co_thanh phan_chan giap_ao tu_sua lien_ket|ki_sinh khinh_cong phi_thien no_bung bao_hanh lien_ket
A|Thiên Luật Chí Tôn|Kiểm soát chiến trường bằng chuông|hoa_da_trung_phat thien_nhan thien_co_kha_trac ho_than tu_sua lien_ket|thien_luat_tam_hoi_phan_quyet giap_gaia trau_bo phan_chan chuc_phuc lien_ket|can_can_trong_tai co_thanh giap_ao chat_luong_cao tu_sua lien_ket|ban_co_sinh_co khinh_cong phi_thien vo_thanh no_bung lien_ket
A|Ảnh Ma Vô Hình|Ngụy trang và phục kích|thien_dien thien_nhan thien_co_kha_trac mat_than ho_than lien_ket|ke_mang_guong giap_gaia phan_chan chuc_phuc tu_sua lien_ket|nghich_ly_thoi_gian co_thanh can_khon giap_ao bao_hanh lien_ket|luot_gio vo_thanh khinh_cong phi_thien chat_luong_cao lien_ket
A|Thời Không Nghịch Chuyển|Tua thời gian và đổi vị trí|hoa_nhan_kim_tinh thien_nhan thien_co_kha_trac mat_sang tu_sua lien_ket|nghich_ly_thoi_gian can_khon giap_gaia phuong_hoang trau_bo lien_ket|can_can_trong_tai co_thanh phan_chan giap_ao chuc_phuc lien_ket|buoc_nhay khinh_cong phi_thien vo_thanh bao_hanh lien_ket
A|Thánh Y Cứu Thế|Hồi phục và bảo hộ đồng đội|ky_lan thien_nhan thien_co_kha_trac chuc_phuc ho_than lien_ket|can_mon ho_lo_duoc_su giap_gaia nguyen_phuong trau_bo lien_ket|huyen_vu co_thanh giap_ao phan_chan tu_sua lien_ket|bach_long_ma khinh_cong no_bung vo_thanh bao_hanh lien_ket
A|Kim Cang Bất Hoại|Chống chịu và phản sát thương|cuu_ngu_chi_ton ho_than chuc_phuc giap_ao tu_sua lien_ket|thai_cuc giap_gaia trau_bo phan_chan thuc_than lien_ket|huyen_vu co_thanh giap_ao chat_luong_cao bao_hanh lien_ket|buoc_nhay khinh_cong no_bung tu_sua bao_hanh lien_ket
A|Phong Thần Tốc Ảnh|Truy đuổi và né đòn|hoa_nhan_kim_tinh thien_nhan thien_co_kha_trac ho_than bao_hanh lien_ket|can_mon giap_gaia ao_choang_ra chat_luong_cao tu_sua lien_ket|nghich_ly_thoi_gian co_thanh thuy_than giap_ao chuc_phuc lien_ket|luot_gio khinh_cong phi_thien vo_thanh chat_luong_cao lien_ket
A|Ẩn Sĩ Vực Sâu|Khám phá hang động và Deep Dark|thien_dien mat_than mat_sang thien_co_kha_trac tu_sua lien_ket|ke_mang_guong giap_gaia thuc_than ho_lo_duoc_su chuc_phuc lien_ket|nghich_ly_thoi_gian tui_tiep_lieu thuy_than giap_ao bao_hanh lien_ket|can_dau_van vo_thanh khinh_cong phi_thien no_bung lien_ket
A|Ma Thần Cấm Kỵ|Cuồng hóa và áp đảo đối thủ|mat_kiem_soat thien_nhan thien_co_kha_trac ho_than chuc_phuc lien_ket|tu_thanh giap_gaia ao_choang_ra nguyen_phuong trau_bo lien_ket|huyen_vu co_thanh phan_chan giap_ao chat_luong_cao lien_ket|ki_sinh khinh_cong phi_thien vo_thanh bao_hanh lien_ket
P|Chiến Thần Chân Long|Tank và kiếm khách|1|17|23
P|Sát Ma Bóng Đêm|Solo và phục kích|2|3|12
P|Thiên Luật Phán Quan|Khống chế giao tranh tổng|8|13|14
P|Thánh Y Hộ Pháp|Hỗ trợ đồng đội|11|10|30
P|Phong Thần Sát Thủ|Truy đuổi và bắn tỉa|13|19|21
""";

    private static final class Menu implements InventoryHolder {
        Inventory inventory;
        final UUID viewer;
        final int tab;
        final int index;
        final int generation;

        Menu(UUID viewer, int tab, int index, int generation) {
            this.viewer = viewer;
            this.tab = tab;
            this.index = index;
            this.generation = generation;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    Armory211(EnchantCraftPlugin plugin, CentralGuiManager gui) {
        this.plugin = plugin;
        this.em = plugin.getEnchantManager();
        this.gui = gui;
    }

    private ComboItemSpec spec(Material material, String name,
                               String ids) {
        Map<String, Integer> map = new LinkedHashMap<>();

        for (String id : ids.trim().split("\\s+")) {
            CustomEnchant ce = em.getEnchant(id);

            if (ce == null || map.put(id, ce.getMaxLevel()) != null) {
                throw new IllegalStateException(
                        "CE thiếu hoặc trùng: " + id + " / " + name);
            }
        }

        if (!em.validSet(material, map)) {
            throw new IllegalStateException(
                    "Trang bị không hợp lệ: " + name + " " + map);
        }

        return new ComboItemSpec(
                material, "§6§l" + name,
                Collections.unmodifiableMap(map));
    }

    void install(List<ComboEntry> original) {
        List<ComboEntry> one = new ArrayList<>();
        List<ComboEntry> armor = new ArrayList<>();
        List<ComboEntry> pvp = new ArrayList<>();

        for (ComboEntry entry : original) {
            if (entry.isArmorSet()) armor.add(entry);
            else one.add(entry);
        }

        if (one.size() != 16 || armor.size() != 5) {
            throw new IllegalStateException(
                    "Cần đúng 16 combo lẻ và 5 set gốc.");
        }

        for (String line : DATA.lines().toList()) {
            if (line.isBlank()) continue;

            String[] f = line.split("\\|");

            switch (f[0]) {
                case "L" -> {
                    Material material = Material.valueOf(f[1]);

                    one.add(new ComboEntry(
                            one.size(), material, "§6§l" + f[2],
                            f[3], false,
                            List.of(spec(material, f[2], f[4]))));
                }

                case "A" -> {
                    List<ComboItemSpec> pieces = new ArrayList<>();

                    for (int i = 0; i < 4; i++) {
                        pieces.add(spec(
                                ARMOR[i], PARTS[i] + " " + f[1],
                                f[i + 3]));
                    }

                    armor.add(new ComboEntry(
                            armor.size(),
                            Material.NETHERITE_CHESTPLATE,
                            "§6§lSet " + (armor.size() + 1) + ": " + f[1],
                            f[2], true, List.copyOf(pieces)));
                }

                case "P" -> {
                    int suit = Integer.parseInt(f[3]) - 1;
                    int melee = Integer.parseInt(f[4]) - 1;
                    int ranged = Integer.parseInt(f[5]) - 1;

                    List<ComboItemSpec> pieces = new ArrayList<>(
                            armor.get(suit).items());

                    pieces.addAll(one.get(melee).items());
                    pieces.addAll(one.get(ranged).items());

                    pvp.add(new ComboEntry(
                            pvp.size(), Material.NETHERITE_SWORD,
                            "§c§l" + f[1], f[2],
                            true, List.copyOf(pieces)));
                }

                default -> throw new IllegalStateException(
                        "Dòng combo không hợp lệ: " + line);
            }
        }

        if (one.size() != 30 || armor.size() != 15 || pvp.size() != 5) {
            throw new IllegalStateException(
                    "Sai tổng số combo v2.1.1");
        }

        for (List<ComboEntry> group : List.of(one, armor, pvp)) {
            for (ComboEntry entry : group) {
                int forbidden = 0;

                for (ComboItemSpec item : entry.items()) {
                    if (!em.validSet(item.material(), item.enchants())) {
                        throw new IllegalStateException(
                                "Combo sai: " + entry.displayName());
                    }

                    for (String id : item.enchants().keySet()) {
                        if (em.isForbiddenEnchant(id)) forbidden++;
                    }
                }

                if (forbidden > 1) {
                    throw new IllegalStateException(
                            "Combo chứa nhiều Cấm Kỵ: "
                                    + entry.displayName());
                }
            }
        }

        singles = List.copyOf(one);
        sets = List.copyOf(armor);
        kits = List.copyOf(pvp);
        generation++;
    }

    String check() {
        int total = 0;
        int invalid = 0;

        for (List<ComboEntry> group : List.of(singles, sets, kits)) {
            for (ComboEntry entry : group) {
                for (ComboItemSpec spec : entry.items()) {
                    total++;

                    if (!em.validSet(spec.material(), spec.enchants())) {
                        invalid++;
                    }
                }
            }
        }

        return singles.size() + " combo lẻ, "
                + sets.size() + " set giáp, "
                + kits.size() + " bộ PvP. "
                + total + " lượt trang bị, "
                + invalid + " món vi phạm.";
    }

    private List<ComboEntry> group(int tab) {
        return switch (tab) {
            case 1 -> sets;
            case 2 -> kits;
            default -> singles;
        };
    }

    private boolean canTake(Player p) {
        return (p.isOp()
                || p.hasPermission("enchantcraft.admin.combo"))
                && gui.isComboUnlocked(p.getUniqueId());
    }

    private ItemStack icon(Material type, String name, List<String> lore) {
        ItemStack stack = new ItemStack(type);
        ItemMeta meta = stack.getItemMeta();

        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            meta.addItemFlags(
                    ItemFlag.HIDE_ATTRIBUTES,
                    ItemFlag.HIDE_ENCHANTS);
            stack.setItemMeta(meta);
        }

        return stack;
    }

    private static String shortText(String raw) {
        String value = raw.replaceAll("\\[[^\\]]*\\]", "")
                .replaceAll("\\s+", " ").trim();

        if (value.length() <= 54) return value;

        int cut = value.lastIndexOf(' ', 53);

        return value.substring(0, cut > 24 ? cut : 51) + "…";
    }

    private List<String> itemLore(ComboItemSpec item) {
        List<String> lore = new ArrayList<>();
        int active = 0;

        for (var e : item.enchants().entrySet()) {
            CustomEnchant ce = em.getEnchant(e.getKey());
            if (ce == null) continue;

            if (ce.isActiveSkill()) active++;

            String prefix = em.isForbiddenEnchant(ce.getId())
                    ? "§4✦ " : ce.isActiveSkill() ? "§6⚡ " : "§b◆ ";

            lore.add(prefix + ce.getDisplayName()
                    + " §f" + e.getValue());

            lore.add(" §8└ §7" + shortText(ce.getDescription()));

            if (ce.isActiveSkill()
                    && CustomEnchant.TargetType.ARMOR
                    .matches(item.material())) {
                lore.add(" §8└ §e" + Armor211.gesture(ce)
                        + " §7| CD: " + Armor211.cooldown(ce) + "s");
            } else if (ce.getCooldown() > 0) {
                lore.add(" §8└ §7Hồi chiêu: "
                        + ce.getCooldown() + "s");
            }
        }

        lore.add("");
        lore.add("§6Kỹ năng: " + active + "/1");
        lore.add("§dPhù phép: " + item.enchants().size() + "/6");
        lore.add("§eNhấn trái để xem mô tả đầy đủ.");

        return lore;
    }

    void open(Player p) {
        open(p, 0, -1);
    }

    private void open(Player p, int tab, int index) {
        List<ComboEntry> entries = group(tab);

        if (index >= entries.size()) return;

        Menu holder = new Menu(
                p.getUniqueId(), tab, index, generation);

        Inventory inv = Bukkit.createInventory(holder, 54,
                index < 0
                        ? "§8§lEC • COMBO ĐỀ XUẤT"
                        : "§8§lEC • CHI TIẾT TRANG BỊ");

        holder.inventory = inv;

        inv.setItem(1, icon(Material.NETHERITE_SWORD,
                "§6§l30 TRANG BỊ LẺ",
                List.of("§7Vũ khí, giáp và công cụ")));

        inv.setItem(4, icon(Material.NETHERITE_CHESTPLATE,
                "§b§l15 SET GIÁP",
                List.of("§7Mặc đủ 4 món để cộng hưởng")));

        inv.setItem(7, icon(Material.NETHER_STAR,
                "§c§l5 BỘ PVP",
                List.of("§7Giáp và vũ khí hoàn chỉnh")));

        if (index < 0) {
            for (int i = 0; i < entries.size(); i++) {
                ComboEntry entry = entries.get(i);

                List<String> lore = new ArrayList<>();

                lore.add("§7" + entry.role());
                lore.add("§7Số trang bị: §f" + entry.items().size());

                if (tab == 1) {
                    lore.add("");
                    lore.add("§6✦ Cộng hưởng [4/4]");
                    lore.add("§e" + BONUSES[i]);
                }

                for (String id : entry.collectForbiddenIds(plugin)) {
                    CustomEnchant ce = em.getEnchant(id);

                    if (ce != null) {
                        lore.add("§4Cấm Kỵ: §c" + ce.getDisplayName());
                    }
                }

                lore.add("");
                lore.add("§eTrái: Xem từng trang bị");
                lore.add("§7Shift + Trái: Tóm tắt ra chat");

                if (canTake(p)) {
                    lore.add("§aPhải: Nhận trang bị");
                    lore.add("§bShift + Phải: Nhận sách rời");
                }

                inv.setItem(9 + i,
                        icon(entry.icon(), entry.displayName(), lore));
            }
        } else {
            ComboEntry entry = entries.get(index);

            int position = 19;

            for (ComboItemSpec item : entry.items()) {
                inv.setItem(position++,
                        icon(item.material(),
                                item.displayName(), itemLore(item)));
            }

            if (tab == 1) {
                inv.setItem(31, icon(Material.BEACON,
                        "§6§lCỘNG HƯỞNG SET GIÁP",
                        List.of(
                                "§7Yêu cầu đủ bốn món đúng bộ.",
                                "§7Không phụ thuộc tên trang bị.",
                                "§e" + BONUSES[index],
                                "§8Không chiếm slot CE."
                        )));
            }

            if (canTake(p)) {
                inv.setItem(39, icon(Material.LIME_DYE,
                        "§a§lNhận trang bị",
                        List.of("§7Nhận cả bộ kèm Vanilla.")));

                inv.setItem(41, icon(Material.ENCHANTED_BOOK,
                        "§b§lNhận sách rời",
                        List.of("§7Nhận toàn bộ sách của combo.")));
            }
        }

        inv.setItem(45, icon(Material.ARROW,
                "§7« Quay lại", List.of()));

        inv.setItem(49, icon(Material.ARMOR_STAND,
                "§d§lKiểm tra giáp đang mặc",
                List.of(
                        "§7Xem kỹ năng thực tế trên từng món.",
                        "§7Lệnh: /ce giap",
                        "§eNhấn để kiểm tra."
                )));

        inv.setItem(53, icon(
                canTake(p) ? Material.LIME_DYE : Material.GRAY_DYE,
                canTake(p)
                        ? "§aLấy nhanh: ĐÃ MỞ"
                        : "§7Lấy nhanh: ĐANG KHÓA",
                List.of("§7/setecmokhoa on")));

        p.openInventory(inv);
    }

    private void describe(Player p, ComboItemSpec item) {
        p.sendMessage("§8§m-----------------------------");
        p.sendMessage(item.displayName());

        for (var entry : item.enchants().entrySet()) {
            CustomEnchant ce = em.getEnchant(entry.getKey());

            if (ce == null) continue;

            p.sendMessage((ce.isActiveSkill() ? "§6⚡ " : "§b◆ ")
                    + ce.getDisplayName() + " §f" + entry.getValue());

            p.sendMessage("§7  " + ce.getDescription());
        }
    }

    private void give(Player p, ComboEntry entry, boolean books) {
        if (!canTake(p)) {
            p.sendMessage("§cChế độ lấy nhanh chưa mở.");
            return;
        }

        List<ItemStack> result = new ArrayList<>();

        for (ComboItemSpec spec : entry.items()) {
            if (!em.validSet(spec.material(), spec.enchants())) {
                p.sendMessage("§cCombo không hợp lệ.");
                return;
            }

            if (books) {
                for (var e : spec.enchants().entrySet()) {
                    ItemStack book = em.createEnchantBook(
                            e.getKey(), e.getValue());

                    if (book == null) {
                        p.sendMessage("§cKhông tạo được sách " + e.getKey());
                        return;
                    }

                    if (p.isOp() && em.isForbiddenEnchant(e.getKey())) {
                        plugin.getForbiddenManager().markOpCopy(book);
                    }

                    result.add(book);
                }
            } else {
                ItemStack stack = gui.createVanillaMaxItem(
                        spec.material(), spec.displayName());

                for (var e : spec.enchants().entrySet()) {
                    if (!em.applyEnchant(stack, e.getKey(), e.getValue())) {
                        p.sendMessage("§cKhông thể gắn " + e.getKey());
                        return;
                    }
                }

                if (p.isOp() && em.getForbiddenKeyOnItem(stack) != null) {
                    plugin.getForbiddenManager().markOpCopy(stack);
                }

                result.add(stack);
            }
        }

        List<Integer> free = new ArrayList<>();

        for (int i = 0; i < 36; i++) {
            ItemStack current = p.getInventory().getItem(i);

            if (current == null || current.getType().isAir()) {
                free.add(i);
            }
        }

        if (free.size() < result.size()) {
            p.sendMessage("§cCần " + result.size()
                    + " ô trống, hiện có " + free.size() + ".");
            return;
        }

        List<String> forbidden = entry.collectForbiddenIds(plugin);

        if (forbidden.size() > 1 && !p.isOp()) return;

        if (!p.isOp() && !forbidden.isEmpty()
                && !plugin.getForbiddenManager()
                .tryIssue(p, forbidden.getFirst())) {

            p.sendMessage("§cKhông thể cấp Cấm Kỵ độc bản.");
            return;
        }

        for (int i = 0; i < result.size(); i++) {
            p.getInventory().setItem(free.get(i), result.get(i));
        }

        p.playSound(p.getLocation(),
                Sound.ENTITY_PLAYER_LEVELUP, .8f, 1.3f);

        p.sendMessage("§aĐã nhận " + entry.displayName()
                + " §7(" + result.size()
                + (books ? " sách)." : " trang bị)."));

        if (!books) {
            p.sendMessage("§eHãy mặc trang bị trước khi dùng kỹ năng.");
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void click(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory()
                .getHolder() instanceof Menu menu)) return;

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player p)
                || !menu.viewer.equals(p.getUniqueId())) return;

        int slot = event.getRawSlot();

        if (slot < 0 || slot >= 54) return;

        ClickType click = event.getClick();

        if (click != ClickType.LEFT
                && click != ClickType.RIGHT
                && click != ClickType.SHIFT_LEFT
                && click != ClickType.SHIFT_RIGHT) return;

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline()
                    || menu.generation != generation
                    || p.getOpenInventory().getTopInventory()
                    .getHolder() != menu) return;

            if (slot == 1) {
                open(p, 0, -1);
                return;
            }

            if (slot == 4) {
                open(p, 1, -1);
                return;
            }

            if (slot == 7) {
                open(p, 2, -1);
                return;
            }

            if (slot == 45) {
                if (menu.index < 0) gui.openMainHub(p);
                else open(p, menu.tab, -1);
                return;
            }

            if (slot == 49) {
                em.armor211.command(p, new String[]{"giap"});
                return;
            }

            List<ComboEntry> entries = group(menu.tab);

            if (menu.index < 0) {
                int index = slot - 9;

                if (index < 0 || index >= entries.size()) return;

                ComboEntry entry = entries.get(index);

                if (click == ClickType.LEFT) {
                    open(p, menu.tab, index);
                } else if (click == ClickType.SHIFT_LEFT) {
                    for (ComboItemSpec item : entry.items()) {
                        describe(p, item);
                    }
                } else {
                    give(p, entry, click == ClickType.SHIFT_RIGHT);
                }

                return;
            }

            ComboEntry entry = entries.get(menu.index);

            if (slot >= 19 && slot < 19 + entry.items().size()) {
                describe(p, entry.items().get(slot - 19));
            } else if (slot == 39 && canTake(p)) {
                give(p, entry, false);
            } else if (slot == 41 && canTake(p)) {
                give(p, entry, true);
            }
        });
    }

    @EventHandler
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory()
                .getHolder() instanceof Menu) {
            event.setCancelled(true);
        }
    }

    private int active(Player p) {
        if (!plugin.getConfig().getBoolean(
                "sets.resonance-enabled", true)) return -1;

        ItemStack[] worn = {
                p.getInventory().getHelmet(),
                p.getInventory().getChestplate(),
                p.getInventory().getLeggings(),
                p.getInventory().getBoots()
        };

        List<Map<String, Integer>> actual = new ArrayList<>(4);

        for (int i = 0; i < 4; i++) {
            ItemStack item = worn[i];

            if (item == null || item.getType() != ARMOR[i]) {
                return -1;
            }

            var map = em.getItemEnchants(item);

            if (map.isEmpty() || !em.validEquipment(item)) {
                return -1;
            }

            for (String id : map.keySet()) {
                if (em.isForbiddenEnchant(id)
                        && !plugin.getForbiddenManager()
                        .mayUse(p, item, id)) return -1;
            }

            actual.add(map);
        }

        for (int set = 0; set < sets.size(); set++) {
            List<ComboItemSpec> required = sets.get(set).items();

            if (required.size() != 4) continue;

            boolean match = true;

            for (int i = 0; i < 4 && match; i++) {
                ComboItemSpec spec = required.get(i);

                if (spec.material() != ARMOR[i]) {
                    match = false;
                    break;
                }

                for (var entry : spec.enchants().entrySet()) {
                    // Bảo Hành có thể bị tiêu hao trong lúc sử dụng.
                    if (entry.getKey().equals("bao_hanh")) continue;

                    if (actual.get(i).getOrDefault(entry.getKey(), 0)
                            < entry.getValue()) {
                        match = false;
                        break;
                    }
                }
            }

            if (match) return set;
        }

        return -1;
    }

    String resonance(Player p) {
        int index = active(p);

        if (index < 0) return "§7Chưa đủ bộ";

        return sets.get(index).displayName()
                + " §a[4/4] §7" + BONUSES[index];
    }

    private double healthRatio(Player p) {
        var attribute = p.getAttribute(Attribute.MAX_HEALTH);

        double maximum = attribute == null ? 20 : attribute.getValue();

        return p.getHealth() / Math.max(1, maximum);
    }

    private boolean hasNearby(Player p, boolean friendly, int required) {
        int count = 0;

        for (Entity entity : p.getNearbyEntities(6, 6, 6)) {
            if (!(entity instanceof Player other)
                    || other.isDead()
                    || other.getGameMode() == GameMode.SPECTATOR
                    || other.getGameMode() == GameMode.CREATIVE
                    || !p.canSee(other)
                    || other.getLocation()
                    .distanceSquared(p.getLocation()) > 36) continue;

            if (Expansion150.ally(p, other) != friendly) continue;

            if (++count >= required) return true;
        }

        return false;
    }

    @EventHandler(priority = EventPriority.NORMAL,
            ignoreCancelled = true)
    public void defense(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player p)
                || event.getDamage() <= 0) return;

        int set = active(p);
        if (set < 0) return;

        var cause = event.getCause();

        if (cause == EntityDamageEvent.DamageCause.VOID
                || cause == EntityDamageEvent.DamageCause.KILL) return;

        double reduction = switch (set + 1) {
            case 1 -> healthRatio(p) > .5 ? .05 : 0;
            case 2 -> healthRatio(p) < .5 ? .08 : 0;

            case 3 -> hasNearby(p, false, 2) ? .10 : 0;

            case 4 -> em.isSilenced(p.getUniqueId()) ? .09 : 0;

            case 5 -> p.isInWater() ? .08 : 0;

            case 6 -> switch (cause) {
                case FIRE, FIRE_TICK, LAVA, HOT_FLOOR -> .30;
                default -> 0;
            };

            case 8 -> {
                var input = p.getCurrentInput();

                boolean still = !input.isForward()
                        && !input.isBackward()
                        && !input.isLeft()
                        && !input.isRight()
                        && !input.isJump()
                        && p.isOnGround();

                yield still ? .08 : 0;
            }

            case 9 -> p.isSneaking() ? .08 : 0;

            case 10 -> switch (cause) {
                case ENTITY_EXPLOSION, BLOCK_EXPLOSION -> .15;
                default -> 0;
            };

            case 13 -> p.isSprinting()
                    && event instanceof EntityDamageByEntityEvent by
                    && by.getDamager() instanceof Projectile
                    ? .12 : 0;

            case 14 -> {
                if (p.getLocation().getY() >= 0
                        || !(event instanceof EntityDamageByEntityEvent by)) {
                    yield 0;
                }

                Entity attacker = by.getDamager();

                if (attacker instanceof Projectile projectile
                        && projectile.getShooter() instanceof Entity shooter) {
                    attacker = shooter;
                }

                yield attacker instanceof Monster ? .12 : 0;
            }

            case 15 -> plugin.getForbiddenManager()
                    .rampaging211(p) ? .10 : 0;

            default -> 0;
        };

        if (reduction > 0) {
            event.setDamage(event.getDamage() * (1 - reduction));
        }
    }

    @EventHandler(priority = EventPriority.NORMAL,
            ignoreCancelled = true)
    public void healing(EntityRegainHealthEvent event) {
        if (!(event.getEntity() instanceof Player p)
                || event.getAmount() <= 0) return;

        int set = active(p) + 1;

        if ((set == 7 && healthRatio(p) < .40)
                || (set == 11 && hasNearby(p, true, 1))) {

            event.setAmount(event.getAmount() * 1.08);
        }
    }

    @EventHandler(priority = EventPriority.NORMAL,
            ignoreCancelled = true)
    public void durability(PlayerItemDamageEvent event) {
        if (!Armor211.piece(event.getItem())) return;

        if (active(event.getPlayer()) == 11
                && ThreadLocalRandom.current().nextDouble() < .20) {
            event.setCancelled(true);
        }
    }
}
// END ARMORY211