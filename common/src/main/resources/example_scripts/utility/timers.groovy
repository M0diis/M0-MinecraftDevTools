// Timers: m0.every(ticks) repeats, m0.after(ticks) runs once. 20 ticks = 1 second.
// Both return an id for m0.cancel(id); m0.clearHooks() stops everything this script started.

m0.clearHooks()

// A clock on the action bar, using a placeholder function ({time(...)}) and a placeholder ({hp}).
def clock = m0.every(20) {
    m0.actionbar(m0.placeholders("{time(HH:mm:ss)}   HP {hp}/{max_hp}"))
}

// Stop the clock after 15 seconds, then say so once.
m0.after(300) {
    m0.cancel(clock)
    m0.message("Clock stopped.")
}

"Clock started for 15 seconds."
