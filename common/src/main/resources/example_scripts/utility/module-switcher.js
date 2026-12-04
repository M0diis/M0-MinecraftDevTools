// Control the mod's own modules. m0.modules.list() has every id.
const ids = m0.modules.list();
m0.print("There are " + ids.size() + " modules; the first ones: " + ids.subList(0, Math.min(8, ids.size())));

if (m0.modules.exists("xray")) {
    const on = m0.modules.toggle("xray");
    m0.actionbar("X-Ray is " + (on ? "ON" : "OFF"));
}

"Minimap enabled: " + m0.modules.isEnabled("minimap");
