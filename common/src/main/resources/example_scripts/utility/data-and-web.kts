// @async on
// Files, web and clipboard. '// @async on' is needed for m0.http so the game never waits on the network.
m0.fs.append("sessions.txt", m0.placeholders("{time(yyyy-MM-dd HH:mm:ss)}  {player.name}") + "\n")
val lines = m0.fs.read("sessions.txt")!!.lines().filter { it.isNotBlank() }
m0.print("sessions.txt has ${lines.size} line(s); last: ${lines.last()}")

val res = m0.http.get("https://api.modrinth.com/")
m0.print("Modrinth answered HTTP ${res.status()} (${if (res.ok()) "ok" else "not ok"})")

m0.setClipboard("Seen ${lines.size} time(s)")
"Done. Files in the folder: " + m0.fs.list()
