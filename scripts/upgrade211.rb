# frozen_string_literal: true
# EnchantCraft 2.1.0 -> 2.1.1
# Run from repository root, before Maven compilation.

require "yaml"

ROOT = File.expand_path("..", __dir__)
JAVA = File.join(ROOT, "src/main/java/com/enchantcraft")
RES = File.join(ROOT, "src/main/resources")

def read(path)
  File.read(path, encoding: "UTF-8").gsub("\r\n", "\n")
end

def change(text, key, replacement, label)
  return if text.sub!(key) { replacement }

  abort "::error::Không tìm thấy vị trí vá: #{label}"
end

def section(text, first, last, replacement, label)
  start = text.index(first)
  abort "::error::Thiếu đầu đoạn: #{label}" unless start

  finish = text.index(last, start + first.length)
  abort "::error::Thiếu cuối đoạn: #{label}" unless finish

  text[start...finish] = replacement
end

def verify(condition, message)
  abort "::error::#{message}" unless condition
end

puts "=============================================="
puts " EnchantCraft upgrade 2.1.1"
puts " Armor fixes / 50 combos / OP forbidden copies"
puts "=============================================="

paths = {
  pom: File.join(ROOT, "pom.xml"),
  plugin_yml: File.join(RES, "plugin.yml"),
  config: File.join(RES, "config.yml"),
  plugin: File.join(JAVA, "EnchantCraftPlugin.java"),
  em: File.join(JAVA, "EnchantManager.java"),
  gui: File.join(JAVA, "CentralGuiManager.java"),
  fm: File.join(JAVA, "managers/ForbiddenManager.java"),
  combat: File.join(JAVA, "listeners/CombatAndToolEnchantListener.java"),
  extra: File.join(JAVA, "Expansion150.java")
}

files = paths.transform_values { |p| read(p) }

armor = read(File.join(JAVA, "Armor211.java"))
armory = read(File.join(JAVA, "Armory211.java"))

verify(armor.include?("// END ARMOR211"), "Armor211.java chưa đầy đủ")
verify(armory.include?("// END ARMORY211"), "Armory211.java chưa đầy đủ")

cfg = YAML.safe_load(read(File.join(RES, "enchants.yml")))
books = cfg.fetch("enchants")

rows = armory.lines.map(&:strip).select do |line|
  line.match?(/\A[LAP]\|/)
end

verify(rows.count { |r| r.start_with?("L|") } == 14,
       "Phải có 14 combo lẻ bổ sung")

verify(rows.count { |r| r.start_with?("A|") } == 10,
       "Phải có 10 set giáp bổ sung")

verify(rows.count { |r| r.start_with?("P|") } == 5,
       "Phải có 5 bộ PvP")

def check_spec(ids, books, name)
  list = ids.split

  verify(list.size.between?(1, 6), "Quá 6 CE: #{name}")
  verify(list.uniq.size == list.size, "CE trùng: #{name}")

  list.each do |id|
    verify(books.key?(id), "Không tồn tại CE #{id}: #{name}")
  end

  skills = list.count { |id| books[id]["active_skill"] == true }

  verify(skills <= 1, "Nhiều hơn 1 kỹ năng: #{name}")
end

rows.each do |row|
  f = row.split("|")

  case f[0]
  when "L"
    verify(f.length == 5, "Sai cấu trúc combo: #{row}")
    check_spec(f[4], books, f[2])

  when "A"
    verify(f.length == 7, "Sai cấu trúc set: #{row}")

    f[3, 4].each_with_index do |ids, i|
      check_spec(ids, books, "#{f[1]} / #{i + 1}")
    end

  when "P"
    verify(f.length == 6, "Sai cấu trúc kit: #{row}")
    verify(f[3].to_i.between?(1, 15), "Sai set trong kit")
    verify(f[4].to_i.between?(1, 30), "Sai vũ khí trong kit")
    verify(f[5].to_i.between?(1, 30), "Sai trang bị trong kit")
  end
end

puts "[OK] New combo definitions checked."

if files[:pom].include?("<version>2.1.1</version>")
  verify(files[:em].include?("castArmor211("),
         "Source 2.1.1 thiếu tích hợp Armor211")

  verify(files[:fm].include?("markOpCopy("),
         "Source 2.1.1 thiếu tích hợp OP")

  verify(files[:gui].include?("armory211.install("),
         "Source 2.1.1 thiếu tích hợp Armory211")

  puts "[OK] Source already upgraded."
  exit 0
end

verify(files[:pom].include?("<version>2.1.0</version>"),
       "Bản vá chỉ dành cho source EnchantCraft 2.1.0")

verify(files[:em].include?("extends RestoredEffects"),
       "EnchantManager.java không phải bản 2.1.0")

# -------------------------------------------------------
# Version and configuration
# -------------------------------------------------------

files[:pom].gsub!("2.1.0", "2.1.1")
files[:plugin_yml].gsub!("2.1.0", "2.1.1")
files[:config].gsub!("2.1.0", "2.1.1")

unless files[:config].match?(/^sets:/)
  files[:config] << <<~CONFIG

    # EnchantCraft 2.1.1 - Cộng hưởng set giáp
    sets:
      resonance-enabled: true
  CONFIG
end

# -------------------------------------------------------
# ForbiddenManager
# -------------------------------------------------------

fm = files[:fm]

change(fm,
       "    private boolean dataLoaded;",
       <<'JAVA', "ForbiddenManager OP copies")
    private boolean dataLoaded;

    private org.bukkit.NamespacedKey opKey211() {
        return new org.bukkit.NamespacedKey(plugin, "op_forbidden_copy");
    }

    public boolean opCopy(ItemStack item) {
        return item != null && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer()
                .has(opKey211(), org.bukkit.persistence.PersistentDataType.BYTE);
    }

    public void markOpCopy(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return;

        var meta = item.getItemMeta();

        meta.getPersistentDataContainer().set(
                opKey211(),
                org.bukkit.persistence.PersistentDataType.BYTE,
                (byte) 1);

        List<String> lore = meta.hasLore() && meta.getLore() != null
                ? new ArrayList<>(meta.getLore())
                : new ArrayList<>();

        lore.removeIf(line -> line.contains("[OP-EC]"));
        lore.add("§c[OP-EC] Bản quản trị • Chỉ OP sử dụng");

        meta.setLore(lore);
        item.setItemMeta(meta);
    }

    public void cleanOpMarker(org.bukkit.inventory.meta.ItemMeta meta) {
        meta.getPersistentDataContainer().remove(opKey211());

        if (meta.hasLore() && meta.getLore() != null) {
            List<String> lore = new ArrayList<>(meta.getLore());
            lore.removeIf(line -> line.contains("[OP-EC]"));
            meta.setLore(lore);
        }
    }

    public boolean mayUse(Player p, ItemStack item, String id) {
        if (p == null || item == null || id == null) return false;
        if (!isForbidden(id)) return true;

        if (opCopy(item)) return p.isOp();

        return isCurrent(item, id)
                && p.getUniqueId().equals(getOwner(id));
    }

    public boolean rampaging211(Player p) {
        return rampagingPlayers.contains(p.getUniqueId());
    }

    public void refreshArmor211(Player p) {
        if (hasAdaptation211(p)) return;
        adaptationStates.remove(p.getUniqueId());
    }

    private boolean hasAdaptation211(Player p) {
        for (ItemStack item : p.getInventory().getArmorContents()) {
            if (item == null) continue;

            if (plugin.getEnchantManager()
                    .getEnchantLevel(item, "thich_nghi") > 0
                    && mayUse(p, item, "thich_nghi")) return true;
        }

        return false;
    }
JAVA

change(fm,
       "    public boolean isCurrent(ItemStack item, String id) {",
       <<'JAVA', "OP copy generation")
    public boolean isCurrent(ItemStack item, String id) {
        if (isForbidden(id) && opCopy(item)) return true;
JAVA

change(fm,
       "    public boolean tryIssue(Player player, String id) {",
       <<'JAVA', "Real forbidden ownership")
    public boolean tryIssue(Player player, String id) {
        // OP nhận bản quản trị riêng, không chiếm bản độc quyền.
        if (player != null && player.isOp()) return false;
JAVA

change(fm,
       "    public void claimForbidden(Player player, String enchantId) {",
       <<'JAVA', "Prevent OP automatic claim")
    public void claimForbidden(Player player, String enchantId) {
        if (player != null && player.isOp()) return;
JAVA

section(fm,
        "        boolean hasThichNghi =",
        "        boolean isPvp =",
        <<'JAVA', "Adaptation equipped armor")
        if (!hasAdaptation211(player)) {
            adaptationStates.remove(player.getUniqueId());
            return;
        }

JAVA

change(fm,
       'canHoldForbidden(killer, "sat_thu")',
       'mayUse(killer, hand, "sat_thu")',
       "Forbidden kill owner")

change(fm,
       "        String forbiddenId = plugin.getEnchantManager().getForbiddenKeyOnItem(stack);",