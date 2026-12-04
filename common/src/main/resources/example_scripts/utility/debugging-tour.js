// Where to look when a script misbehaves:
//   Console tab        m0.print output and every failure (with the line when the engine knows it)
//   /runscript errors  the last failures with script name and line number
//   /runscript hooks   every hook and timer that is still running
//   /runscript running background scripts; /runscript stop stops them (Shift+F5)

m0.print("script: " + m0.scriptName() + ", async: " + m0.isAsync());

try {
    m0.modules.enable("no_such_module");
} catch (e) {
    m0.print("Caught: " + e);
}

const id = m0.every(40, function () { m0.print("tick " + m0.placeholders("{time(HH:mm:ss)}")); });
m0.after(130, function () { m0.cancel(id); });

"Open /runscript hooks while this runs.";
