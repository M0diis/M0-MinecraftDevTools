// Counts the diamonds you pick up and shows the total on the action bar.
// m0.on("item_gained") keeps running after the script ends: /runscript hooks lists it, /runscript hooks clear stops it.
// m0.vars is saved to disk, so the total survives restarts. Show it anywhere with {var.diamonds}.

m0.clearHooks()                                  // run again without stacking hooks
m0.vars.set("diamonds", m0.vars.number("diamonds", 0.0))

m0.on("item_gained") { e ->
    if (e["itemId"] == "minecraft:diamond") {
        val total = m0.vars.add("diamonds", (e["delta"] as Number).toDouble())
        m0.actionbar("Diamonds collected: " + total.toInt())
    }
}

"Diamond counter is running. Stop it with /runscript hooks clear"
