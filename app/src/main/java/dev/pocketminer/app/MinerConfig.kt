package dev.pocketminer.app

/** Builds the XMRig configuration file from the user's settings. */
object MinerConfig {

    /** Accepts "host:port" or a stratum URL and returns a clean "host:port". */
    fun normalizePool(raw: String): String? {
        var value = raw.trim()
        if (value.isEmpty()) return null
        for (prefix in listOf("stratum+tcp://", "stratum+ssl://", "stratum://", "tcp://", "ssl://")) {
            value = value.removePrefix(prefix)
        }
        if (value.contains("://") || value.contains('/')) return null
        val index = value.lastIndexOf(':')
        if (index <= 0 || index == value.length - 1) return null
        val host = value.substring(0, index)
        val port = value.substring(index + 1).toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        if (!host.matches(Regex("[A-Za-z0-9.-]+"))) return null
        return "$host:$port"
    }

    fun sanitizeWorker(raw: String): String =
        raw.trim().replace(Regex("[^A-Za-z0-9_-]"), "-").ifBlank("phone").take(32)

    private fun jsonEscape(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"")

    fun buildJson(wallet: String, pool: String, worker: String, threads: Int): String {
        val workerId = sanitizeWorker(worker)
        val user = "${jsonEscape(wallet.trim())}.$workerId"
        return """
            {
              "api": { "id": null, "worker-id": "$workerId" },
              "http": { "enabled": false },
              "autosave": false,
              "background": false,
              "colors": false,
              "title": false,
              "randomx": {
                "init": -1,
                "mode": "auto",
                "1gb-pages": false,
                "rdmsr": false,
                "wrmsr": false,
                "numa": false
              },
              "cpu": {
                "enabled": true,
                "huge-pages": true,
                "huge-pages-jit": false,
                "hw-aes": null,
                "priority": null,
                "memory-pool": false,
                "yield": true,
                "max-threads-hint": 100,
                "asm": true,
                "argon2-impl": null,
                "cn/0": false,
                "cn-lite/0": false
              },
              "donate-level": 1,
              "log-file": null,
              "pools": [
                {
                  "algo": "rx/0",
                  "coin": "monero",
                  "url": "${jsonEscape(pool)}",
                  "user": "$user",
                  "pass": "x",
                  "rig-id": "$workerId",
                  "nicehash": false,
                  "keepalive": true,
                  "enabled": true,
                  "tls": false,
                  "sni": false,
                  "daemon": false,
                  "socks5": null,
                  "self-select": null,
                  "submit-to-origin": false
                }
              ],
              "print-time": 20,
              "health-print-time": 60,
              "retries": 5,
              "retry-pause": 5,
              "syslog": false,
              "tls": { "enabled": false },
              "dns": { "ipv6": false, "ttl": 30 },
              "user-agent": null,
              "verbose": 0,
              "watch": true
            }
        """.trimIndent() + "\n"
    }
}
