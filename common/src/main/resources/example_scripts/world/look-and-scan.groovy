// Read the world without touching Minecraft classes: m0.blockAt, m0.lookingAt, m0.nearbyEntities.

def hit = m0.lookingAt()      // null when nothing is under the crosshair
m0.message(hit == null ? "Looking at nothing"
        : "Looking at ${hit.type} ${hit.name} (${hit.id}) at ${hit.x}, ${hit.y}, ${hit.z}")

int x = (int) Math.floor(player.getX())
int y = (int) Math.floor(player.getY())
int z = (int) Math.floor(player.getZ())
m0.message("Standing on " + m0.blockAt(x, y - 1, z) + ", head in " + m0.blockAt(x, y + 1, z))

// Entities within 24 blocks, nearest first.
def near = m0.nearbyEntities(24)
m0.message("${near.size()} entities within 24 blocks")
near.take(5).each { e -> m0.print("${e.name} (${e.type}) ${e.distance} blocks away${e.hostile ? ' - hostile' : ''}") }

"Scanned."
