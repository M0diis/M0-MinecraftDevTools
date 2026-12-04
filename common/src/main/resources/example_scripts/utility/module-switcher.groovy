// Control the mod's own modules. m0.modules.list() has every id.
def ids = m0.modules.list()
m0.print("There are ${ids.size()} modules; the first ones: ${ids.take(8).join(', ')}")

// Flip X-Ray and say what it is now.
if (m0.modules.exists("xray")) {
    boolean on = m0.modules.toggle("xray")
    m0.actionbar("X-Ray is " + (on ? "ON" : "OFF"))
}

// enable(id), disable(id) and isEnabled(id) work the same way.
"Minimap enabled: " + m0.modules.isEnabled("minimap")
