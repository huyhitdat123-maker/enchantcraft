# frozen_string_literal: true

require "yaml"
require "set"

ROOT = File.expand_path("..", __dir__)
FILE = ARGV[0] || File.join(ROOT, "src/main/resources/enchants.yml")

EXPECTED = {
  "thuong" => 32,
  "hiem" => 23,
  "su_thi" => 28,
  "huyen_thoai" => 18,
  "truyen_thuyet" => 15,
  "vo_song" => 17,
  "thuong_co" => 10,
  "cam_ky" => 7
}.freeze

FORBIDDEN = %w[
  vu_dieu_nguyen_tu
  van_kiem_trieu_lai
  thich_nghi
  mat_kiem_soat
  sat_thu
  hien_te
  kiem_chi_cuc_tieu_thien
].freeze

TARGETS = %w[
  ALL ARMOR HELMET CHESTPLATE LEGGINGS BOOTS
  HELMET_CHESTPLATE LEGGINGS_BOOTS
  SWORD AXE_MACE MACE SWORD_AXE SWORD_PICKAXE
  WEAPON WEAPON_BOW WEAPON_TOOL
  BOW TRIDENT FISHING_ROD PICKAXE
  PICKAXE_SHOVEL HOE TOOL
].freeze

EXPANSION = {
  "thuong" => {
    "dep_co_coi" => ["SQUEAKY_STEPS", false, 1],
    "non_hung_mua" => ["RAIN_BOTTLE", false, 1],
    "thuoc_tho_xay" => ["BUILDER_RULER", false, 1],
    "can_cau_tu_ai" => ["MOODY_ROD", false, 1]
  },
  "hiem" => {
    "tui_tiep_lieu" => ["AUTO_REFILL", false, 1],
    "linh_cam_dia_nguc" => ["LAVA_WARNING", false, 1],
    "truyen_mam" => ["CROP_GROWTH", false, 3],
    "day_du_vuot_vuc" => ["GRAPPLE", true, 3]
  },
  "su_thi" => {
    "vo_thanh" => ["SILENT_STEPS", false, 1],
    "hoi_thuong" => ["LOYALTY_RETURN", false, 3],
    "khuc_xa" => ["RICOCHET", true, 3],
    "det_loi_hu_khong" => ["LIGHT_BRIDGE", true, 3]
  },
  "huyen_thoai" => {
    "nghenh_kiem" => ["PARRY", true, 3],
    "doan_mach" => ["HEAL_CUT", false, 3],
    "dia_chan_hoan" => ["QUAKE_RING", true, 3],
    "ho_lo_duoc_su" => ["OVERHEAL_SHARE", false, 3]
  },
  "truyen_thuyet" => {
    "chien_ky_bat_diet" => ["WAR_BANNER", true, 3],
    "thien_dien" => ["BLOCK_DISGUISE", true, 3],
    "co_thanh" => ["OUTNUMBERED", false, 3]
  },
  "vo_song" => {
    "tam_tinh_dinh_tien" => ["SUSPENDED_ARROWS", true, 3],
    "tram_anh_doat_hon" => ["SHADOW_STRIKE", true, 3],
    "thien_co_kha_trac" => ["COOLDOWN_VISION", false, 3]
  },
  "thuong_co" => {
    "luong_gioi_thien_mon" => ["LINKED_PORTALS", true, 1],
    "thien_luat_tam_hoi_phan_quyet" => ["DIVINE_BELLS", true, 1]
  }
}.freeze

def check(condition, message)
  return if condition

  warn "::error::#{message}"
  exit 1
end

def check_duplicate_keys(node, path = "")
  return if node.nil?

  if node.is_a?(Psych::Nodes::Mapping)
    found = Set.new

    node.children.each_slice(2) do |key, value|
      name = key.value.to_s
      full = path.empty? ? name : "#{path}.#{name}"

      check(found.add?(name), "Duplicate YAML key: #{full}")
      check_duplicate_keys(value, full)
    end
  elsif node.respond_to?(:children) && node.children
    node.children.each do |child|
      check_duplicate_keys(child, path)
    end
  end
end

puts "=============================================="
puts " ENCHANTCRAFT 2.1.0 - CATALOG VALIDATOR"
puts " Paper 1.21.11 / Java 21"
puts "=============================================="

check(File.file?(FILE), "Missing file: #{FILE}")

begin
  raw = File.read(FILE, encoding: "UTF-8")
  tree = Psych.parse_stream(raw)

  check(tree.children.length == 1, "Expected one YAML document")
  check_duplicate_keys(tree)

  cfg = YAML.safe_load(raw, aliases: false)
rescue Psych::Exception, SystemCallError => e
  warn "::error::Cannot read enchants.yml: #{e.message}"
  exit 1
end

check(cfg.is_a?(Hash), "Invalid YAML root")

books = cfg["enchants"]
tiers = cfg["random_tiers"]

check(books.is_a?(Hash), "Missing enchants section")
check(tiers.is_a?(Hash), "Missing random_tiers section")

puts "Loaded #{books.length} enchantments"

check(
  books.length == 150,
  "Expected 150 enchantments, found #{books.length}"
)

assigned = Set.new
used_slots = Set.new

EXPECTED.each do |name, count|
  tier = tiers[name]

  check(tier.is_a?(Hash), "Missing tier: #{name}")

  pool = tier["pool"]
  slot = tier["slot"]

  check(pool.is_a?(Array), "Missing pool: #{name}")

  check(
    pool.length == count,
    "#{name}: expected #{count} books, found #{pool.length}"
  )

  check(
    slot.is_a?(Integer) && slot.between?(0, 26),
    "Invalid GUI slot: #{name}"
  )

  check(used_slots.add?(slot), "Duplicate GUI slot: #{slot}")

  %w[cost_levels salvage_levels].each do |field|
    value = tier[field]

    check(
      value.is_a?(Integer) && value >= 0,
      "Invalid #{field}: #{name}"
    )
  end

  pool.each do |id|
    check(books.key?(id), "Unknown enchantment: #{id}")

    check(
      assigned.add?(id),
      "Duplicate enchantment in pools: #{id}"
    )

    check(
      FORBIDDEN.include?(id) == (name == "cam_ky"),
      "Incorrect forbidden tier: #{id}"
    )
  end

  puts "[OK] #{name}: #{pool.length} books"
end

check(
  assigned == books.keys.to_set,
  "Unassigned books: #{(books.keys.to_set - assigned).to_a.join(', ')}"
)

books.each do |id, book|
  check(book.is_a?(Hash), "Invalid enchantment: #{id}")

  check(
    id.is_a?(String) && id.match?(/\A[a-z0-9_]+\z/),
    "Invalid ID: #{id}"
  )

  %w[display_name target description trigger].each do |field|
    check(
      book[field].is_a?(String) && !book[field].strip.empty?,
      "Missing #{field}: #{id}"
    )
  end

  check(
    TARGETS.include?(book["target"]),
    "Invalid target #{book['target']}: #{id}"
  )

  level = book["max_level"]
  chance = book["chance"]
  cooldown = book["cooldown"]

  check(
    level.is_a?(Integer) && level.between?(1, 10),
    "Invalid max_level: #{id}"
  )

  check(
    chance.is_a?(Numeric) && chance.finite? &&
      chance.between?(0, 1),
    "Invalid chance: #{id}"
  )

  check(
    cooldown.is_a?(Integer) && cooldown >= 0,
    "Invalid cooldown: #{id}"
  )

  actions = book["actions"]

  check(
    actions.is_a?(Array) &&
      actions.all? { |a| a.is_a?(String) && !a.empty? },
    "Invalid actions: #{id}"
  )

  if book.key?("active_skill")
    check(
      [true, false].include?(book["active_skill"]),
      "active_skill must be boolean: #{id}"
    )
  end

  check(
    (book["forbidden"] == true) == FORBIDDEN.include?(id),
    "Incorrect forbidden flag: #{id}"
  )
end

actual_forbidden = books.select do |_, book|
  book["forbidden"] == true
end.keys.sort

check(
  actual_forbidden == FORBIDDEN.sort,
  "The seven forbidden enchantments do not match"
)

expansion_ids = []

EXPANSION.each do |tier, entries|
  entries.each do |id, data|
    action, active, maximum = data
    book = books[id]

    check(book.is_a?(Hash), "Missing new enchantment: #{id}")

    check(
      tiers[tier]["pool"].include?(id),
      "Incorrect tier for new enchantment: #{id}"
    )

    check(
      book["active_skill"] == active,
      "Incorrect active_skill: #{id}"
    )

    check(
      book["max_level"] == maximum,
      "Incorrect max_level: #{id}"
    )

    check(
      book["actions"].any? do |line|
        line.split(":").first == "EC150_#{action}"
      end,
      "Missing action EC150_#{action}: #{id}"
    )

    expansion_ids << id
  end
end

detected_expansion = books.select do |_, book|
  book["actions"].any? { |a| a.start_with?("EC150_") }
end.keys

check(
  detected_expansion.sort == expansion_ids.sort,
  "Unexpected or missing EC150 enchantments"
)

active_new = expansion_ids.count do |id|
  books[id]["active_skill"] == true
end

check(active_new == 11, "Expected 11 new active skills")
check(expansion_ids.length == 24, "Expected 24 new enchantments")

mystery = tiers["bi_an"]

check(mystery.is_a?(Hash), "Missing mystery tier")
check(mystery["pool"].is_a?(Array), "Missing mystery pool")

check(
  mystery["slot"].is_a?(Integer) &&
    mystery["slot"].between?(0, 26) &&
    used_slots.add?(mystery["slot"]),
  "Invalid mystery tier GUI slot"
)

check(
  mystery["cost_levels"].is_a?(Integer) &&
    mystery["cost_levels"] >= 0,
  "Invalid mystery cost"
)

weights = {}

mystery["pool"].each do |entry|
  check(entry.is_a?(String), "Invalid mystery entry")

  match = entry.match(/\ATIER:([a-z0-9_]+):(\d+)\z/)

  check(match, "Invalid mystery entry: #{entry}")

  name = match[1]
  weight = match[2].to_i

  check(EXPECTED.key?(name), "Unknown mystery tier: #{name}")
  check(name != "cam_ky", "Forbidden books in mystery pool")
  check(weight.positive?, "Invalid mystery weight: #{name}")
  check(!weights.key?(name), "Duplicate mystery tier: #{name}")

  weights[name] = weight
end

check(weights.length == 7, "Mystery pool must contain seven tiers")
check(weights.values.sum == 1000, "Mystery weights must total 1000")

active_total = books.count do |_, book|
  book["active_skill"] == true
end

puts
puts "=============================================="
puts " CATALOG VALIDATION PASSED"
puts "=============================================="
puts "Total enchantments : #{books.length}"
puts "Original books     : #{books.length - expansion_ids.length}"
puts "New books          : #{expansion_ids.length}"
puts "New active skills  : #{active_new}"
puts "All active skills  : #{active_total}"
puts "Other enchantments : #{books.length - active_total}"
puts "Forbidden books    : #{actual_forbidden.length}"
puts "Mystery books      : #{books.length - actual_forbidden.length}"
puts "Mystery weights    : #{weights.values.sum}"
puts "=============================================="
puts "Ready for Maven compilation."
