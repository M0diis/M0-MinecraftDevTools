// Reacts to chat messages with a hook, and keeps a saved counter of how often your name came up.
// Event names: chat, tick, move, join, leave, death, health, food, level, key, time, item_gained,
// item_lost, entity_nearby, variable_changed. The event 'e' is a map of its fields (e.message for chat).

m0.clearHooks()
def me = player.getName().getString().toLowerCase()

m0.on("chat") { e ->
    def text = e.message.toLowerCase()
    if (text.contains(me) && !text.startsWith("<" + me + ">")) {
        def n = m0.vars.add("mentions", 1)
        m0.actionbar("Mentioned (" + (int) n + " so far): " + e.message.take(60))
        player.playSound(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, 0.6f, 1.4f)
    }
}

"Watching chat for your name. Stop with /runscript hooks clear"
