package com.enchantcraft;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

public class EnchantCraftPlugin extends JavaPlugin {

    private EnchantManager enchantManager;
    private ForbiddenManager forbiddenManager;
    private GearMechanicListener gearMechanicListener;
    private CentralGuiManager centralGuiManager;

    @Override
    public void onEnable() {
        // 1. Nạp file cấu hình mặc định config.yml & enchants.yml
        saveDefaultConfig();
        saveResource("enchants.yml", false);

        // 2. Khởi tạo các bộ quản lý lõi
        this.enchantManager = new EnchantManager(this);
        this.forbiddenManager = new ForbiddenManager(this);
        this.gearMechanicListener = new GearMechanicListener(this);
        this.centralGuiManager = new CentralGuiManager(this);

        // 3. Đăng ký lệnh trung tâm duy nhất /ce (và /enchantcraft)
        if (getCommand("enchantcraft") != null) {
            getCommand("enchantcraft").setExecutor(centralGuiManager);
        }

        // 4. Đăng ký toàn bộ sự kiện (Listener)
        getServer().getPluginManager().registerEvents(enchantManager, this);
        getServer().getPluginManager().registerEvents(forbiddenManager, this);
        getServer().getPluginManager().registerEvents(gearMechanicListener, this);
        getServer().getPluginManager().registerEvents(centralGuiManager, this);

        // Cập nhật danh hiệu Cấm Kỵ cho người chơi đang online nếu reload plugin
        for (Player online : Bukkit.getOnlinePlayers()) {
            forbiddenManager.updateTabTitle(online);
        }

        getLogger().info("========================================");
        getLogger().info(" EnchantCraft v1.2.0 da kich hoat thanh cong!");
        getLogger().info(" Tong so phu phep: 91 (Bao gom 4 tuyet hoc Cam Ky)");
        getLogger().info(" Lenh trung tam duy nhat: /ce");
        getLogger().info("========================================");
    }

    @Override
    public void onDisable() {
        saveConfig();
        getLogger().info("EnchantCraft v1.2.0 da tat an toan.");
    }

    // Xử lý nhanh các lệnh quản trị dành cho OP khi gõ /ce <tham_số>
    public boolean handleAdminCommand(Player player, String[] args) {
        String sub = args[0].toLowerCase();

        switch (sub) {
            case "reload" -> {
                reloadConfig();
                enchantManager.reloadEnchants();
                player.sendMessage("§a[EnchantCraft] Đã tải lại toàn bộ config.yml và enchants.yml (91 phù phép)!");
                return true;
            }
            case "give" -> {
                if (args.length < 2) {
                    player.sendMessage("§eCách dùng: /ce give <mã_sách> [cấp_độ] [tên_người_chơi]");
                    return true;
                }
                String key = args[1].toLowerCase();
                int level = (args.length >= 3) ? parseIntSafe(args[2], 1) : 1;
                Player target = (args.length >= 4) ? Bukkit.getPlayer(args[3]) : player;

                if (target == null) {
                    player.sendMessage("§cKhông tìm thấy người chơi trực tuyến!");
                    return true;
                }
                ItemStack book = enchantManager.createBook(key, level);
                if (book == null) {
                    player.sendMessage("§cMã sách không tồn tại trong enchants.yml!");
                    return true;
                }
                target.getInventory().addItem(book);
                player.sendMessage("§aĐã trao sách §e" + key + " (Cấp " + level + ") §acho §f" + target.getName() + "§a!");
                return true;
            }
            case "resetforbidden" -> {
                for (String fKey : new String[]{"vu_dieu_nguyen_tu", "van_kiem_trieu_lai", "thich_nghi", "mat_kiem_soat"}) {
                    getConfig().set("forbidden." + fKey + ".claimed", false);
                    getConfig().set("forbidden." + fKey + ".owner-uuid", "");
                }
                saveConfig();
                player.sendMessage("§4§l[EnchantCraft] §cĐã đặt lại trạng thái vô chủ cho toàn bộ 4 tuyệt học Cấm Kỵ!");
                return true;
            }
            default -> {
                centralGuiManager.openMainHub(player);
                return true;
            }
        }
    }

    private int parseIntSafe(String input, int fallback) {
        try {
            return Integer.parseInt(input);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public EnchantManager getEnchantManager() {
        return enchantManager;
    }

    public ForbiddenManager getForbiddenManager() {
        return forbiddenManager;
    }

    public GearMechanicListener getGearMechanicListener() {
        return gearMechanicListener;
    }

    public CentralGuiManager getCentralGuiManager() {
        return centralGuiManager;
    }
}
