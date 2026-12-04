// @async on
// Files, web and clipboard. '// @async on' is needed for m0.http so the game never waits on the network.
m0.fs.append("sessions.txt", m0.placeholders("{time(yyyy-MM-dd HH:mm:ss)}  {player.name}") + "\n");
const lines = String(m0.fs.read("sessions.txt")).split("\n").filter(function (l) { return l.trim() !== ""; });
m0.print("sessions.txt has " + lines.length + " line(s); last: " + lines[lines.length - 1]);

const res = m0.http.get("https://api.modrinth.com/");
m0.print("Modrinth answered HTTP " + res.status() + " (" + (res.ok() ? "ok" : "not ok") + ")");

m0.setClipboard("Seen " + lines.length + " time(s)");
"Done. Files in the folder: " + m0.fs.list();
