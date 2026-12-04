// Reacts to chat messages with a hook, and keeps a saved counter of how often your name came up.
m0.clearHooks();
const me = String(player.getName().getString()).toLowerCase();

m0.on("chat", function (e) {
    const text = String(e.get("message")).toLowerCase();
    if (text.indexOf(me) >= 0 && text.indexOf("<" + me + ">") !== 0) {
        const n = m0.vars.add("mentions", 1);
        m0.actionbar("Mentioned (" + Math.floor(n) + " so far): " + text.substring(0, 60));
    }
});

"Watching chat for your name. Stop with /runscript hooks clear";
