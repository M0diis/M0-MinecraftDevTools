// Read the world without touching Minecraft classes: m0.blockAt, m0.lookingAt, m0.nearbyEntities.

const hit = m0.lookingAt();      // null when nothing is under the crosshair
m0.message(hit == null ? "Looking at nothing"
    : "Looking at " + hit.get("type") + " " + hit.get("name") + " (" + hit.get("id") + ")");

const x = Math.floor(player.getX());
const y = Math.floor(player.getY());
const z = Math.floor(player.getZ());
m0.message("Standing on " + m0.blockAt(x, y - 1, z) + ", head in " + m0.blockAt(x, y + 1, z));

const near = m0.nearbyEntities(24);
m0.message(near.size() + " entities within 24 blocks");
for (let i = 0; i < Math.min(5, near.size()); i++) {
    const e = near.get(i);
    m0.print(e.get("name") + " (" + e.get("type") + ") " + e.get("distance") + " blocks away" + (e.get("hostile") ? " - hostile" : ""));
}

"Scanned.";
