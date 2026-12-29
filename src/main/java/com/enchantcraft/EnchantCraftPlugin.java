package com.enchantcraft;

import com.enchantcraft.listeners.CombatAndToolEnchantListener;
import com.enchantcraft.managers.ForbiddenManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class EnchantCraftPlugin extends JavaPlugin implements TabExecutor {

    private EnchantManager enchantManager;
    private ForbiddenManager forbiddenManager;
    private CentralGuiManager centralGuiManager;
    private CombatAndToolEnchantListener combatAndToolListener;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        saveResourceIfMissing("enchants.yml");
        syncMissingEnchants();

        // 1. Khởi tạo các Manager cốt lõi
        this.forbiddenManager = new ForbiddenManager(this);
        this.enchantManager = new EnchantManager(this);
        this.enchantManager.loadEnchants();
        this.centralGuiManager = new CentralGuiManager(this);

        // 2. Khởi tạo listener chiến đấu & công cụ
        this.combatAndToolListener = new CombatAndToolEnchantListener(this, forbiddenManager);

        // 3. Đăng ký Event Listeners
        getServer().getPluginManager().registerEvents(enchantManager.hits, this);
        getServer().getPluginManager().registerEvents(enchantManager.extra, this);
        getServer().getPluginManager().registerEvents(enchantManager, this);
        getServer().getPluginManager().registerEvents(centralGuiManager, this);
        Bukkit.getScheduler().runTaskTimer(this, enchantManager.extra::tick, 1L, 1L);
        getServer().getPluginManager().registerEvents(forbiddenManager, this);
        getServer().getPluginManager().registerEvents(combatAndToolListener, this);

        // 4. Đăng ký lệnh /ce, /ec, /phanra, /setecmokhoa
        registerCommand("ce");
        registerCommand("ec");
        registerCommand("phanra");
        registerCommand("setecmokhoa");

        // 5. Vòng lặp bị động mỗi 1 giây (20 ticks)
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (enchantManager != null) {
                enchantManager.tickPassives();
            }
        }, 20L, 20L);

        getLogger().info("EnchantCraft v" + getPluginMeta().getVersion() + " da bat thanh cong (Paper 1.21.11 - Java 21)!");
    }

    @Override
    public void onDisable() {
        if (enchantManager != null) {
            enchantManager.cleanupOnDisable();
        }
        if (centralGuiManager != null) {
            centralGuiManager.clearComboUnlocks();
        }
        if (forbiddenManager != null) {
            forbiddenManager.save();
        }
        getLogger().info("EnchantCraft v" + getPluginMeta().getVersion() + " da tat.");
    }

    private void registerCommand(String name) {
        PluginCommand cmd = getCommand(name);
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
    }

    private void saveResourceIfMissing(String resourceName) {
        File file = new File(getDataFolder(), resourceName);
        if (!file.exists()) {
            try {
                saveResource(resourceName, false);
            } catch (IllegalArgumentException e) {
                getLogger().warning("Chua tim thay file resource " + resourceName + " trong JAR: " + e.getMessage());
            }
        }
    }

    /**
     * Tự động đồng bộ các sách còn thiếu (11 sách cũ + 12 sách mới v2.0.0) vào enchants.yml
     * mà không ghi đè dữ liệu sách người dùng đã tùy chỉnh.
     */
    public void syncMissingEnchants() {
        File file = new File(getDataFolder(), "enchants.yml");
        if (!file.exists()) return;
        YamlConfiguration cfg = Catalog150.read(file);
        boolean changed = Catalog150.merge(this, cfg);

        // Nhóm 11 sách cũ từng đồng bộ (dùng String description đúng chuẩn enchants.yml)
        changed |= addEnchantIfMissing(cfg, "boc_pha", "Bộc Phá", "vo_song", "MACE", "INTERACT", 1.0, 10, 3, true, false,
                "[Kỹ năng] Bật nhảy 15 block, ưu tiên khóa người chơi trong 30 block, lao xuống đập liên hoàn x2→x5 (35%+12%/cấp)",
                Collections.emptyList());
        changed |= addEnchantIfMissing(cfg, "sat_thu", "Sát Thủ", "cam_ky", "BOW", "SHOOT", 1.0, 0, 1, true, true,
                "[Cấm Kỵ] Giữ chuột phải kéo cung tụ sát khí gây sát thương chuẩn cực đại; hạ gục nhận Tốc Độ + Hồi Phục + Tàng Hình 3s",
                Collections.emptyList());
        changed |= addEnchantIfMissing(cfg, "hien_te", "Hiến Tế", "cam_ky", "ALL", "DEFEND", 1.0, 120, 1, false, true,
                "[Cấm Kỵ] Bất tử 36 giây khi nhận đòn chí tử, hạ gục kẻ địch trong 36s để hồi sinh",
                Collections.emptyList());
        changed |= addEnchantIfMissing(cfg, "bach_ho", "Bạch Hổ", "truyen_thuyet", "SWORD", "ATTACK", 0.35, 0, 3, false, false,
                "Tăng tốc lướt +15%, sóng kiếm tầm 14 bước kèm phá giáp 3+cấp và đẩy lùi",
                Collections.emptyList());
        changed |= addEnchantIfMissing(cfg, "sau_nong", "Sáu Nòng", "huyen_thoai", "BOW", "INTERACT", 1.0, 22, 3, true, false,
                "[Kỹ năng] Chuột phải xả liên thanh 80 mũi tên tốc độ cao (hồi chiêu 22 giây)",
                Collections.emptyList());
        changed |= addEnchantIfMissing(cfg, "chat_luong_cao", "Chất Lượng Cao", "huyen_thoai", "ALL", "PASSIVE", 1.0, 0, 3, false, false,
                "Tăng 15–35% chỉ số trang bị và giảm 30% hao hụt độ bền",
                Collections.emptyList());
        changed |= addEnchantIfMissing(cfg, "hut_mau", "Hút Máu", "su_thi", "SWORD", "ATTACK", 0.40, 10, 3, true, false,
                "[Kỹ năng] Đánh thường hồi máu; chuột phải lao tới mục tiêu để hút máu",
                Collections.emptyList());
        changed |= addEnchantIfMissing(cfg, "cuong_ep", "Cưỡng Ép", "su_thi", "SWORD", "ATTACK", 0.30, 0, 3, false, false,
                "Đánh trúng ép địch đổi ô Hotbar và gây làm chậm cực mạnh",
                Collections.emptyList());
        changed |= addEnchantIfMissing(cfg, "khoi_hoa", "Khối Hóa", "su_thi", "PICKAXE", "MINE", 0.06, 0, 5, false, false,
                "Đào quặng thường (Than/Sắt/Đồng/Lapis/Redstone) có 6%+3%×cấp tỉ lệ rơi thẳng Block",
                Collections.emptyList());
        changed |= addEnchantIfMissing(cfg, "bao_hanh", "Bảo Hành", "hiem", "ALL", "PASSIVE", 1.0, 0, 2, false, false,
                "Tự hồi 50–100% độ bền khi trang bị xuống dưới 5% và tiêu hao 1 cấp sách",
                Collections.emptyList());
        changed |= addEnchantIfMissing(cfg, "chuc_phuc", "Chúc Phúc", "thuong", "ARMOR", "PASSIVE", 1.0, 0, 5, false, false,
                "Hồi phục sinh lực thụ động theo thời gian (tăng lượng hồi theo cấp)",
                Collections.emptyList());

        // Nhóm 12 sách mới v2.0.0
        changed |= addEnchantIfMissing(cfg, "chiet_xuat_sinh_luc", "Lò Nung Linh Hồn", "hiem", "TOOL", "PASSIVE", 1.0, 10, 3, false, false,
                "[Mới v2.0] Khi công cụ tụt dưới 5% độ bền, tự đốt 3 cấp XP để hồi ngay 50% độ bền (cần đủ 3 cấp XP)",
                List.of("SOUL_FORGE"));
        changed |= addEnchantIfMissing(cfg, "cong_huong_am_thanh", "Cộng Hưởng Âm Thanh", "su_thi", "ALL", "INTERACT", 1.0, 20, 3, true, false,
                "[Mới v2.0] Tạo cầu cộng hưởng 5s: địch trong 6 block vung vũ khí/bắn cung/ăn táo vàng sẽ nổ sóng âm & câm lặng kỹ năng 2s",
                List.of("SONIC_RESONANCE"));
        changed |= addEnchantIfMissing(cfg, "ban_co_sinh_co", "Bẫy Đầm Lầy", "su_thi", "BOOTS", "SNEAK_INTERACT", 1.0, 18, 3, true, false,
                "[Mới v2.0] Biến vùng 5x5 dưới chân địch thành bùn lầy ảo 5s (cấm nhảy, hoàn khối gốc 100%); bạn lướt tăng Tốc Độ II",
                List.of("SWAMP_TRAP"));
        changed |= addEnchantIfMissing(cfg, "ke_mang_guong", "Kẻ Mang Gương", "huyen_thoai", "CHESTPLATE", "SNEAK", 1.0, 25, 3, true, false,
                "[Mới v2.0] Bấm Shift tạo phân thân ảo 4s và tàng hình lùi 3 block; địch chém trúng phân thân vỡ kính, Mù 2s + Phát sáng 5s",
                List.of("MIRROR_CLONE"));
        changed |= addEnchantIfMissing(cfg, "bom_no_mau", "Bom Nợ Máu", "huyen_thoai", "WEAPON", "ATTACK", 1.0, 22, 3, false, false,
                "[Mới v2.0] Chém gắn ấn nợ 5s dồn sát thương lại; hết 5s hoặc địch chạy quá 18 block nổ dồn +15% lãi suất (trần PvP)",
                List.of("BLOOD_DEBT"));
        changed |= addEnchantIfMissing(cfg, "tho_sao_bang", "Dây Xích Sao Băng", "huyen_thoai", "BOW", "ATTACK", 1.0, 20, 3, false, false,
                "[Mới v2.0] Bắn trúng 2 mục tiêu trong 6s nối xích ánh sáng 7s: không tách quá 6 block & lan 35% sát thương giữa 2 bên",
                List.of("METEOR_CHAIN"));
        changed |= addEnchantIfMissing(cfg, "dao_lon_trong_luc", "Đảo Lộn Trọng Lực", "truyen_thuyet", "WEAPON_BOW", "ATTACK", 1.0, 18, 3, false, false,
                "[Mới v2.0] Gắn ấn 3s: hất bổng địch lơ lửng 1.5s rồi kéo sầm xuống đất gây sát thương rơi & khóa Khiên 3s",
                List.of("GRAVITY_FLIP"));
        changed |= addEnchantIfMissing(cfg, "hoa_da_trung_phat", "Ánh Mắt Medusa", "vo_song", "HELMET", "SNEAK_INTERACT", 1.0, 30, 3, true, false,
                "[Mới v2.0] Bật 4s: kẻ nhìn thẳng mặt bị hóa đá (-80% tốc đánh, -35% dmg vật lý nhưng x2.5 dmg nếu đập bằng Cúp)",
                List.of("MEDUSA_GAZE"));
        changed |= addEnchantIfMissing(cfg, "vung_tinh_lang", "Vùng Tĩnh Lặng", "vo_song", "ALL", "SNEAK_INTERACT", 1.0, 40, 3, true, false,
                "[Mới v2.0] Mở vùng 7 block trong 6s: tắt toàn bộ kỹ năng chủ động EnchantCraft của CẢ BẠN LẪN ĐỊCH",
                List.of("SILENCE_ZONE"));
        changed |= addEnchantIfMissing(cfg, "ke_ve_chieu_thuc", "Sao Chép Bóng Ma", "vo_song", "SWORD", "SNEAK_INTERACT", 1.0, 30, 1, true, false,
                "[Mới v2.0] Trúng chiêu chủ động địch sẽ ghi nhớ 15s; Shift + Chuột phải bắn lại ở 75% uy lực (Cấm Kỵ: 50%, mất 40% HP)",
                List.of("MIRROR_SKILL"));
        changed |= addEnchantIfMissing(cfg, "nghich_ly_thoi_gian", "Nghịch Lý Thời Gian", "thuong_co", "ARMOR", "SNEAK_INTERACT", 1.0, 45, 3, true, false,
                "[Mới v2.0] Shift + Chuột phải lưu điểm neo; trong 5s bấm lại (hoặc tự kích khi máu < 30%) tua ngược & hoàn 50% máu đã mất",
                List.of("TIME_PARADOX"));
        changed |= addEnchantIfMissing(cfg, "can_can_trong_tai", "Cán Cân Trọng Tài", "thuong_co", "ARMOR", "SNEAK_INTERACT", 1.0, 45, 3, true, false,
                "[Mới v2.0] Chọn 1 địch trong 12 block: kéo máu cả 2 về trung bình cộng (tối đa tụt 50% Max HP địch) & đồng bộ tốc độ 4s",
                List.of("ARBITER_SCALE"));

        if (changed) {
            try {
                Catalog150.write(cfg, file);
                getLogger().info("Da dong bo danh muc 150 sach vao enchants.yml!");
            } catch (IOException e) {
                throw new IllegalStateException("Không thể lưu enchants.yml", e);
            }
        }
    }

    private boolean addEnchantIfMissing(FileConfiguration cfg, String id, String displayName, String tier,
                                        String target, String trigger, double chance, int cooldown,
                                        int maxLevel, boolean activeSkill, boolean forbidden,
                                        String desc, List<String> actions) {
        boolean modified = false;
        String path = "enchants." + id;
        if (!cfg.contains(path)) {
            cfg.set(path + ".display_name", displayName);
            cfg.set(path + ".target", target);
            cfg.set(path + ".description", desc);
            cfg.set(path + ".trigger", trigger);
            cfg.set(path + ".chance", chance);
            cfg.set(path + ".cooldown", cooldown);
            cfg.set(path + ".max_level", maxLevel);
            cfg.set(path + ".active_skill", activeSkill);
            if (forbidden) {
                cfg.set(path + ".forbidden", true);
            }
            cfg.set(path + ".actions", actions);
            modified = true;
        }

        String poolPath = "random_tiers." + tier + ".pool";
        if (cfg.contains(poolPath)) {
            List<String> pool = cfg.getStringList(poolPath);
            if (!pool.contains(id)) {
                pool.add(id);
                cfg.set(poolPath, pool);
                modified = true;
            }
        }
        return modified;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        // Lệnh /ce
        if (cmd.equals("ce")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text("Lệnh này chỉ dành cho người chơi!", NamedTextColor.RED));
                return true;
            }
            centralGuiManager.openMainHub(player);
            return true;
        }

        // Lệnh /phanra
        if (cmd.equals("phanra")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text("Lệnh này chỉ dành cho người chơi!", NamedTextColor.RED));
                return true;
            }
            centralGuiManager.openSalvageGui(player);
            return true;
        }

        // Lệnh /setecmokhoa [on|off|status] (mở khóa chuột phải lấy trực tiếp Combo Đề Xuất cho OP)
        if (cmd.equals("setecmokhoa")) {
            if (!sender.hasPermission("enchantcraft.admin.combo") && !sender.isOp()) {
                sender.sendMessage(Component.text("Bạn không có quyền sử dụng lệnh /setecmokhoa!", NamedTextColor.RED));
                return true;
            }
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text("Lệnh /setecmokhoa chỉ dành cho người chơi OP trong game!", NamedTextColor.RED));
                return true;
            }

            if (args.length == 0) {
                boolean nowUnlocked = centralGuiManager.toggleComboUnlock(player);
                sendComboUnlockStatus(player, nowUnlocked);
                return true;
            }

            String arg = args[0].toLowerCase(Locale.ROOT);
            switch (arg) {
                case "on", "bat", "true" -> {
                    centralGuiManager.setComboUnlock(player, true);
                    sendComboUnlockStatus(player, true);
                }
                case "off", "tat", "false" -> {
                    centralGuiManager.setComboUnlock(player, false);
                    sendComboUnlockStatus(player, false);
                }
                case "status", "check" -> {
                    boolean active = centralGuiManager.isComboUnlocked(player.getUniqueId());
                    sender.sendMessage(Component.text(active
                                    ? "Trạng thái /setecmokhoa: ĐANG MỞ (chuột phải trong Combo Đề Xuất để lấy trực tiếp)."
                                    : "Trạng thái /setecmokhoa: ĐANG KHÓA (gõ /setecmokhoa để mở).",
                            active ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
                }
                default -> sender.sendMessage(Component.text("Sử dụng: /setecmokhoa [on | off | status]", NamedTextColor.YELLOW));
            }
            return true;
        }

        // Lệnh /ec <tên_sách> [cấp_độ] [số_lượng] (hoặc /ec reload | /ec resetforbidden)
        if (cmd.equals("ec")) {
            if (!sender.hasPermission("enchantcraft.admin") && !sender.isOp()) {
                sender.sendMessage(Component.text("Bạn không có quyền sử dụng lệnh này!", NamedTextColor.RED));
                return true;
            }

            if (args.length == 0) {
                sender.sendMessage(Component.text("Sử dụng: /ec <tên_sách> [cấp_độ] [số_lượng] | /ec <reload | resetforbidden>", NamedTextColor.YELLOW));
                return true;
            }

            String sub = args[0].toLowerCase(Locale.ROOT);

            if (sub.equals("reload")) {
                try {
                    syncMissingEnchants();
                    reloadConfig();
                    forbiddenManager.load();
                    enchantManager.loadEnchants();
                    combatAndToolListener.reloadEnchantsConfig();
                    centralGuiManager.rebuildCombos();
                } catch (RuntimeException ex) {
                    getLogger().log(java.util.logging.Level.SEVERE, "Lỗi tải cấu hình", ex);
                    sender.sendMessage(Component.text("Không thể reload: " + ex.getMessage(), NamedTextColor.RED));
                    return true;
                }
                sender.sendMessage(Component.text("✔ Đã tải lại toàn bộ cấu hình EnchantCraft v" + getPluginMeta().getVersion() + "!", NamedTextColor.GREEN));
                return true;
            }

            if (sub.equals("checkcombo")) {
                sender.sendMessage(Component.text("Kiểm tra combo: " + centralGuiManager.checkCombos()));
                if (sender instanceof Player p) {
                    int bad = 0;
                    for (ItemStack item : p.getInventory().getContents()) {
                        if (item != null && !enchantManager.validEquipment(item)) bad++;
                    }
                    sender.sendMessage(Component.text("Trang bị trong túi vi phạm giới hạn: " + bad));
                }
                return true;
            }

            if (sub.equals("resetforbidden")) {
                if (args.length >= 2) {
                    String id = args[1].toLowerCase(Locale.ROOT);
                    forbiddenManager.releaseOwner(id);
                    sender.sendMessage(Component.text("✔ Đã đặt lại chủ sở hữu Cấm Kỵ: " + id, NamedTextColor.GREEN));
                } else {
                    forbiddenManager.resetAll();
                    sender.sendMessage(Component.text("✔ Đã đặt lại chủ sở hữu toàn bộ tuyệt học Cấm Kỵ!", NamedTextColor.GREEN));
                }
                return true;
            }

            if (sub.equals("give") && args.length >= 3) {
                Player target = Bukkit.getPlayerExact(args[1]);
                if (target == null) {
                    sender.sendMessage(Component.text("Không tìm thấy người chơi: " + args[1], NamedTextColor.RED));
                    return true;
                }
                String enchantId = args[2].toLowerCase(Locale.ROOT);
                int level = args.length >= 4 ? parsePositiveInt(args[3], 1, 10) : 1;
                int amount = args.length >= 5 ? parsePositiveInt(args[4], 1, 64) : 1;
                giveBooksToPlayer(sender, target, enchantId, level, amount);
                return true;
            }

            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text("Chỉ người chơi trong game mới có thể nhận sách trực tiếp bằng /ec <tên_sách>!", NamedTextColor.RED));
                return true;
            }

            String enchantId = sub;
            int level = 1;
            int amount = 1;

            if (args.length >= 2) {
                try {
                    level = Math.max(1, Integer.parseInt(args[1]));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Component.text("Cấp độ phải là số nguyên (ví dụ: /ec " + enchantId + " 3 1)!", NamedTextColor.RED));
                    return true;
                }
            }
            if (args.length >= 3) {
                try {
                    amount = Math.min(64, Math.max(1, Integer.parseInt(args[2])));
                } catch (NumberFormatException e) {
                    sender.sendMessage(Component.text("Số lượng phải là số nguyên từ 1 đến 64!", NamedTextColor.RED));
                    return true;
                }
            }

            giveBooksToPlayer(sender, player, enchantId, level, amount);
            return true;
        }

        return false;
    }

    private void sendComboUnlockStatus(Player player, boolean unlocked) {
        if (unlocked) {
            player.sendMessage(Component.text("✔ Đã mở khóa lấy trực tiếp Combo Đề Xuất! Vào lại /ce -> Combo Đề Xuất và Chuột Phải để nhận đồ (Shift+Chuột Phải nhận sách rời).", NamedTextColor.GREEN));
        } else {
            player.sendMessage(Component.text("✖ Đã khóa lại chế độ lấy trực tiếp Combo Đề Xuất.", NamedTextColor.YELLOW));
        }
    }

    private int parsePositiveInt(String raw, int def, int max) {
        try {
            int val = Integer.parseInt(raw);
            return Math.min(max, Math.max(1, val));
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private void giveBooksToPlayer(CommandSender sender, Player target, String enchantId, int level, int amount) {
        ItemStack sample = enchantManager.createEnchantBook(enchantId, level);
        if (sample == null) {
            sender.sendMessage(Component.text("Không tìm thấy ID sách phù phép: " + enchantId, NamedTextColor.RED));
            return;
        }
        if (forbiddenManager.isForbidden(enchantId)) {
            if (amount != 1 || target.getInventory().firstEmpty() < 0 || !forbiddenManager.tryIssue(target, enchantId)) {
                sender.sendMessage(Component.text("Không thể cấp Cấm Kỵ: đã có chủ, trùng sở hữu, túi đầy hoặc số lượng khác 1.", NamedTextColor.RED));
                return;
            }
        }
        level = Math.min(level, enchantManager.getEnchant(enchantId).getMaxLevel());
        for (int i = 0; i < amount; i++) {
            ItemStack book = enchantManager.createEnchantBook(enchantId, level);
            if (book != null) {
                target.getInventory().addItem(book).values()
                        .forEach(drop -> target.getWorld().dropItemNaturally(target.getLocation(), drop));
            }
        }
        sender.sendMessage(Component.text("✔ Đã nhận " + amount + "x sách [" + enchantId + "] cấp " + level + "!", NamedTextColor.GREEN));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        if (cmd.equals("setecmokhoa")) {
            if (!sender.hasPermission("enchantcraft.admin.combo") && !sender.isOp()) {
                return Collections.emptyList();
            }
            if (args.length == 1) {
                return filterPrefix(List.of("on", "off", "status"), args[0]);
            }
            return Collections.emptyList();
        }

        if (cmd.equals("ec")) {
            if (!sender.hasPermission("enchantcraft.admin") && !sender.isOp()) {
                return Collections.emptyList();
            }
            if (args.length == 1) {
                List<String> suggestions = new ArrayList<>(getAllConfiguredEnchantIds());
                suggestions.add("reload");
                suggestions.add("give");
                suggestions.add("checkcombo");
                suggestions.add("resetforbidden");
                return filterPrefix(suggestions, args[0]);
            }
            if (args.length == 2) {
                if (args[0].equalsIgnoreCase("resetforbidden")) {
                    return filterPrefix(new ArrayList<>(ForbiddenManager.FORBIDDEN_IDS), args[1]);
                }
                if (args[0].equalsIgnoreCase("give")) {
                    List<String> names = new ArrayList<>();
                    for (Player p : Bukkit.getOnlinePlayers()) names.add(p.getName());
                    return filterPrefix(names, args[1]);
                }
                if (!args[0].equalsIgnoreCase("reload")) {
                    return filterPrefix(List.of("1", "2", "3", "4", "5"), args[1]);
                }
            }
            if (args.length == 3) {
                if (args[0].equalsIgnoreCase("give")) {
                    return filterPrefix(getAllConfiguredEnchantIds(), args[2]);
                }
                if (!args[0].equalsIgnoreCase("reload") && !args[0].equalsIgnoreCase("resetforbidden")) {
                    return filterPrefix(List.of("1", "2", "5", "10", "16", "64"), args[2]);
                }
            }
            if (args.length == 4 && args[0].equalsIgnoreCase("give")) {
                return filterPrefix(List.of("1", "2", "3", "4", "5"), args[3]);
            }
            if (args.length == 5 && args[0].equalsIgnoreCase("give")) {
                return filterPrefix(List.of("1", "2", "5", "10", "64"), args[4]);
            }
        }

        return Collections.emptyList();
    }

    private List<String> getAllConfiguredEnchantIds() {
        if (enchantManager == null) return Collections.emptyList();
        return enchantManager.getAllEnchants().stream().map(com.enchantcraft.enchants.CustomEnchant::getId).toList();
    }

    private List<String> filterPrefix(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        List<String> result = new ArrayList<>();
        for (String opt : options) {
            if (opt.toLowerCase(Locale.ROOT).startsWith(lower)) {
                result.add(opt);
            }
        }
        return result;
    }

    public EnchantManager getEnchantManager() {
        return enchantManager;
    }

    public ForbiddenManager getForbiddenManager() {
        return forbiddenManager;
    }

    public CentralGuiManager getCentralGuiManager() {
        return centralGuiManager;
    }

    public CombatAndToolEnchantListener getCombatAndToolListener() {
        return combatAndToolListener;
    }
}
