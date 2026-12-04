// m0.inventory: count, find and select items, or list everything you carry.
m0.print("Held: " + m0.inventory.held() + " in slot " + m0.inventory.selectedSlot())
m0.print("Diamonds carried: " + m0.inventory.count("diamond"))   // "minecraft:" is optional

// Select a tool on the hotbar if there is one.
["diamond_pickaxe", "iron_pickaxe", "stone_pickaxe"].find { m0.inventory.selectItem(it) }

// Every non-empty slot: {slot, item, name, count}.
m0.inventory.slots().each { s -> m0.print("slot ${s.slot}: ${s.count}x ${s.name}") }

// Hook: be told when you run out of something.
m0.clearHooks()
m0.on("item_lost") { e ->
    if (e.count == 0) m0.actionbar("Out of " + e.itemName + "!")
}
"Holding " + m0.inventory.held()
