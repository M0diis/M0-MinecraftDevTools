// Timers: m0.every(ticks, fn) repeats, m0.after(ticks, fn) runs once. 20 ticks = 1 second.
m0.clearHooks();

const clock = m0.every(20, function () {
    m0.actionbar(m0.placeholders("{time(HH:mm:ss)}   HP {hp}/{max_hp}"));
});

m0.after(300, function () {
    m0.cancel(clock);
    m0.message("Clock stopped.");
});

"Clock started for 15 seconds.";
