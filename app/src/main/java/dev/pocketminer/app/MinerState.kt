package dev.pocketminer.app

/**
 * Shared, in-process mining state. The service writes it on the main thread and
 * the activity listens to it, so no binder plumbing is needed for live stats.
 */
object MinerState {

    enum class Status { IDLE, STARTING, MINING, STOPPING, ERROR }

    data class Snapshot(
        val status: Status = Status.IDLE,
        val hashrate: Double = 0.0,
        val accepted: Long = 0,
        val rejected: Long = 0,
        val uptimeMs: Long = 0,
        val lastLog: String = "",
        val error: String? = null,
    )

    private val listeners = ArrayList<(Snapshot) -> Unit>()

    @Volatile
    var snapshot: Snapshot = Snapshot()
        private set

    fun update(block: (Snapshot) -> Snapshot) {
        snapshot = block(snapshot)
        val current = snapshot
        listeners.toList().forEach { it(current) }
    }

    fun reset() = update { Snapshot() }

    fun addListener(listener: (Snapshot) -> Unit) {
        if (!listeners.contains(listener)) listeners.add(listener)
        listener(snapshot)
    }

    fun removeListener(listener: (Snapshot) -> Unit) {
        listeners.remove(listener)
    }
}
