// Control the mod's own modules. m0.modules.list() has every id.
val ids = m0.modules.list()
m0.print("There are ${ids.size} modules; the first ones: ${ids.take(8).joinToString(", ")}")

if (m0.modules.exists("xray")) {
    val on = m0.modules.toggle("xray")
    m0.actionbar("X-Ray is " + (if (on) "ON" else "OFF"))
}

"Minimap enabled: " + m0.modules.isEnabled("minimap")
