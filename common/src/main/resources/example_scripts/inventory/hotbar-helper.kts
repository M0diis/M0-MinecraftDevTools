// m0.inventory: count, find and select items, or list everything you carry.
m0.print("Held: ${m0.inventory.held()} in slot ${m0.inventory.selectedSlot()}")
m0.print("Diamonds carried: ${m0.inventory.count("diamond")}")   // "minecraft:" is optional

listOf("diamond_pickaxe", "iron_pickaxe", "stone_pickaxe").firstOrNull { m0.inventory.selectItem(it) }

for (s in m0.inventory.slots()) {
    m0.print("slot ${s["slot"]}: ${s["count"]}x ${s["name"]}")
}

m0.clearHooks()
m0.on("item_lost") { e ->
    if ((e["count"] as Number).toInt() == 0) m0.actionbar("Out of " + e["itemName"] + "!")
}
"Holding " + m0.inventory.held()
