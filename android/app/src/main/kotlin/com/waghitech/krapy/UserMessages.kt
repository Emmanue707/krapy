package com.waghitech.krapy

object UserMessages {
    fun connectProblem(line: String): String {
        val lower = line.lowercase()
        return when {
            lower.contains("nothing listening") ->
                "$line\nOn the PC run krapy pair or krapy connect, and check the firewall."
            lower.contains("same wi-fi") || lower.contains("no answer") ->
                "$line\nUse the same network as the PC, or USB with krapy connect --usb."
            lower.contains("different network") || lower.contains("no route") ->
                "$line\nJoin the same Wi-Fi as the PC, or pair again on the network you use now."
            lower.contains("pair again") ->
                "$line\nScan a fresh QR from that PC."
            else -> line
        }
    }

    fun pairingError(message: String): String = when {
        message.contains("empty uri", ignoreCase = true) ->
            "Paste the full krapy:// link from the PC terminal."
        message.contains("invalid uri", ignoreCase = true) ->
            "That link looks broken. Copy it again from krapy pair on the PC."
        message.contains("scheme must be krapy", ignoreCase = true) ->
            "Links must start with krapy://. Copy the one from krapy pair."
        message.contains("missing", ignoreCase = true) ->
            "$message\nCopy the full link from the PC, not just part of it."
        else -> message
    }

    fun captureDenied(): String =
        "Screen capture was cancelled. Tap a desktop to try again, and allow recording when Android asks."

    fun capturePermissionRevoked(): String =
        "Screen capture stopped. Open krapy and tap Start again to share the screen."
}