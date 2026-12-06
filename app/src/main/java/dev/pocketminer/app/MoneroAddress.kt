package dev.pocketminer.app

/**
 * Basic structural validation for Monero payout addresses.
 * Standard/subaddress: 95 chars, starts with 4 or 8.
 * Integrated: 106 chars, starts with 4.
 * The pool performs the authoritative checksum check.
 */
object MoneroAddress {

    private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    fun validate(address: String): String? {
        val value = address.trim()
        if (value.isEmpty()) return "Paste your Monero payout address"
        if (value.length != 95 && value.length != 106) {
            return "A Monero address has 95 characters (106 for integrated)"
        }
        if (value.first() != '4' && value.first() != '8') {
            return "Monero addresses start with 4 (standard) or 8 (subaddress)"
        }
        if (value.length == 106 && value.first() != '4') {
            return "Integrated addresses start with 4"
        }
        if (value.any { it !in ALPHABET }) {
            return "Address contains characters that are not valid Base58"
        }
        return null
    }
}
