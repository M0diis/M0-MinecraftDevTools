// Counts the diamonds you pick up and shows the total on the action bar.
// m0.on("item_gained", fn) keeps running after the script ends: /runscript hooks lists it, /runscript hooks clear stops it.
// m0.vars is saved to disk, so the total survives restarts. Show it anywhere with {var.diamonds}.

m0.clearHooks();                                 // run again without stacking hooks
m0.vars.set("diamonds", m0.vars.number("diamonds", 0));

m0.on("item_gained", function (e) {
    // The event is a Java map: use get() for its fields.
    if (String(e.get("itemId")) === "minecraft:diamond") {
        const total = m0.vars.add("diamonds", Number(e.get("delta")));
        m0.actionbar("Diamonds collected: " + Math.floor(total));
    }
});

"Diamond counter is running. Stop it with /runscript hooks clear";
