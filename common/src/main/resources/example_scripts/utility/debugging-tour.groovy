// Where to look when a script misbehaves:
//   Console tab        m0.print output and every failure (with the line when the engine knows it)
//   /runscript errors  the last failures with script name and line number
//   /runscript hooks   every hook and timer that is still running
//   /runscript running background scripts; /runscript stop stops them (Shift+F5)

m0.print("script: " + m0.scriptName() + ", async: " + m0.isAsync())

// try / catch keeps a script going and lets you report what went wrong.
try {
    m0.modules.enable("no_such_module")
} catch (Exception e) {
    m0.print("Caught: " + e.message)
}

// Hooks that fail 5 times in a row remove themselves; the failures are in /runscript errors.
def id = m0.every(40) { m0.print("tick " + m0.placeholders("{time(HH:mm:ss)}")) }
m0.after(130) { m0.cancel(id) }

// Uncomment to see how a real error is reported:
// m0.command(null.toString().missing())

"Open /runscript hooks while this runs."
