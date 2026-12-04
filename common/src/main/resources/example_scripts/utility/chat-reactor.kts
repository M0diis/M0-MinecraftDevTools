// Reacts to chat messages with a hook, and keeps a saved counter of how often your name came up.
m0.clearHooks()
val me = player!!.getName().getString().lowercase()

m0.on("chat") { e ->
    val text = (e["message"] as String).lowercase()
    if (text.contains(me) && !text.startsWith("<$me>")) {
        val n = m0.vars.add("mentions", 1.0)
        m0.actionbar("Mentioned (${n.toInt()} so far): " + text.take(60))
    }
}

"Watching chat for your name. Stop with /runscript hooks clear"
