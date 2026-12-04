// Read the world without touching Minecraft classes: m0.blockAt, m0.lookingAt, m0.nearbyEntities.

val hit = m0.lookingAt()      // null when nothing is under the crosshair
m0.message(if (hit == null) "Looking at nothing"
        else "Looking at ${hit["type"]} ${hit["name"]} (${hit["id"]}) at ${hit["x"]}, ${hit["y"]}, ${hit["z"]}")

val x = Math.floor(player!!.getX()).toInt()
val y = Math.floor(player.getY()).toInt()
val z = Math.floor(player.getZ()).toInt()
m0.message("Standing on " + m0.blockAt(x, y - 1, z) + ", head in " + m0.blockAt(x, y + 1, z))

val near = m0.nearbyEntities(24.0)
m0.message("${near.size} entities within 24 blocks")
for (e in near.take(5)) {
    m0.print("${e["name"]} (${e["type"]}) ${e["distance"]} blocks away" + (if (e["hostile"] == true) " - hostile" else ""))
}

"Scanned."
