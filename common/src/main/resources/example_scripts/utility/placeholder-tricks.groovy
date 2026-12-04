// Placeholders can do arithmetic, conditions and formatting without a script:
//   {round(player.x,1)}  {calc(hp/max_hp*100)}  {if(hp<10,LOW,ok)}  {pad(var.runs,3,0)}
//   {time(HH:mm)}  {pick(a,b,c)}  {join(-,a,b)}  {default(var.x,none)}  {len(player.name)}
// The Placeholders tab lists every token with its live value.

// Your own placeholder: {hpbar} now works in macros, the HUD, messages and rules.
m0.definePlaceholder("hpbar", "{hp}/{max_hp} ({calc(hp/max_hp*100)}%)")

// Variables are placeholders too: {var.name}, {var.name:fallback}, {var.name|upper}.
m0.vars.set("greeting", "hello")
m0.message(m0.placeholders("{var.greeting|upper} {player.name}: {hpbar}"))
m0.message(m0.placeholders("Position {round(player.x,1)} {round(player.y,1)} {round(player.z,1)}, it is {time(HH:mm)}"))
m0.message(m0.placeholders("Health check: {if(hp<10,LOW,ok)}"))

"Defined {hpbar}. Remove it with m0.removePlaceholder('hpbar')"
