package com.waghitech.krapy

object LinkErrors {
    fun describe(e: Exception, host: String, port: Int): String = when (e) {
        is java.net.ConnectException ->
            "nothing listening at $host:$port (is krapy running on the PC? firewall?)"
        is java.net.SocketTimeoutException ->
            "no answer from $host:$port (same Wi‑Fi? firewall?)"
        is java.net.NoRouteToHostException ->
            "no route to $host (different network?)"
        else -> "${e.javaClass.simpleName}: ${e.message ?: "connect failed"}"
    }
}