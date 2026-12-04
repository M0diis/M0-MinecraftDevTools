// m0.inventory: count, find and select items, or list everything you carry.
m0.print("Held: " + m0.inventory.held() + " in slot " + m0.inventory.selectedSlot());
m0.print("Diamonds carried: " + m0.inventory.count("diamond"));   // "minecraft:" is optional

["diamond_pickaxe", "iron_pickaxe", "stone_pickaxe"].some(function (id) { return m0.inventory.selectItem(id); });

const slots = m0.inventory.slots();
for (let i = 0; i < slots.size(); i++) {
    const s = slots.get(i);
    m0.print("slot " + s.get("slot") + ": " + s.get("count") + "x " + s.get("name"));
}

m0.clearHooks();
m0.on("item_lost", function (e) {
    if (Number(e.get("count")) === 0) m0.actionbar("Out of " + e.get("itemName") + "!");
});
"Holding " + m0.inventory.held();
