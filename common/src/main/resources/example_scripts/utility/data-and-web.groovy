// @async on
// Files, web and clipboard. '// @async on' is needed for m0.http so the game never waits on the network.
//
// m0.fs works in config/m0-dev-tools/script-data (names: letters, digits, _ . - ; 1 MB per file).

m0.fs.append("sessions.txt", m0.placeholders("{time(yyyy-MM-dd HH:mm:ss)}  {player.name}") + "\n")
def lines = m0.fs.read("sessions.txt").readLines()
m0.print("sessions.txt has ${lines.size()} line(s); last: ${lines.last()}")

// A simple GET. The response has status(), body() and ok().
def res = m0.http.get("https://api.modrinth.com/")
m0.print("Modrinth answered HTTP ${res.status()} (${res.ok() ? 'ok' : 'not ok'})")

// Clipboard: read what you copied, or put something there.
m0.setClipboard("Seen " + lines.size() + " time(s)")
"Done. Files in the folder: " + m0.fs.list()
