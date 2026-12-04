// Counts the diamonds you pick up and shows the total on the action bar.
//
// m0.on("item_gained") { ... } keeps running after this script has finished, until you cancel it:
//   /runscript hooks          lists what is running
//   /runscript hooks clear    stops every hook
// m0.vars is saved to disk, so the total survives restarts. Show it anywhere with {var.diamonds}.
// If something goes wrong, /runscript errors lists the failures with their line numbers.

m0.clearHooks()                                   // run the script again without stacking hooks
m0.vars.set("diamonds", m0.vars.number("diamonds", 0))

m0.on("item_gained") { e ->
    if (e.itemId == "minecraft:diamond") {
        def total = m0.vars.add("diamonds", e.delta)
        m0.actionbar("Diamonds collected: " + (int) total)
    }
}

m0.message("Diamond counter is running. Stop it with /runscript hooks clear")
