// Timers: m0.every(ticks) repeats, m0.after(ticks) runs once. 20 ticks = 1 second.
m0.clearHooks()

val clock = m0.every(20) {
    m0.actionbar(m0.placeholders("{time(HH:mm:ss)}   HP {hp}/{max_hp}"))
}

m0.after(300) {
    m0.cancel(clock)
    m0.message("Clock stopped.")
}

"Clock started for 15 seconds."
