package com.amuseic.app.crash

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight local HTTP server hosted while CrashActivity is open on Android TV so users can
 * scan the QR code from a phone on the same LAN to view, copy, or download the crash report.
 */
internal class CrashWebServer(
    private val summary: String,
    private val fullReport: String,
) {
    private val running = AtomicBoolean(false)
    @Volatile
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null

    fun start(): String? {
        if (!running.compareAndSet(false, true)) return null
        val host = findLanIpv4Address() ?: run {
            running.set(false)
            return null
        }
        val socket = try {
            ServerSocket(PREFERRED_PORT, 8, InetAddress.getByName("0.0.0.0"))
        } catch (_: Exception) {
            try {
                ServerSocket(0, 8, InetAddress.getByName("0.0.0.0"))
            } catch (_: Exception) {
                running.set(false)
                return null
            }
        }
        serverSocket = socket
        val port = socket.localPort
        acceptThread = Thread({
            while (running.get() && !socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                Thread({ handleClient(client) }, "amuseic-crash-http-worker").apply {
                    isDaemon = true
                    start()
                }
            }
        }, "amuseic-crash-http").apply {
            isDaemon = true
            start()
        }
        return "http://$host:$port"
    }

    fun stop() {
        running.set(false)
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
    }

    private fun handleClient(client: Socket) {
        client.use { sock ->
            try {
                sock.soTimeout = 5_000
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                val requestLine = reader.readLine() ?: return
                val path = requestLine.split(' ').getOrNull(1)?.substringBefore('?') ?: "/"
                // Drain request headers
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                }
                val out = sock.getOutputStream()
                when (path) {
                    "/crash.txt" -> {
                        val body = fullReport.toByteArray(Charsets.UTF_8)
                        val headers = buildString {
                            append("HTTP/1.1 200 OK\r\n")
                            append("Content-Type: text/plain; charset=utf-8\r\n")
                            append("Content-Disposition: attachment; filename=\"amuseic-crash.txt\"\r\n")
                            append("Content-Length: ${body.size}\r\n")
                            append("Cache-Control: no-store\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        out.write(headers.toByteArray(Charsets.US_ASCII))
                        out.write(body)
                        out.flush()
                    }
                    else -> {
                        val body = buildHtmlPage(summary, fullReport).toByteArray(Charsets.UTF_8)
                        val headers = buildString {
                            append("HTTP/1.1 200 OK\r\n")
                            append("Content-Type: text/html; charset=utf-8\r\n")
                            append("Content-Length: ${body.size}\r\n")
                            append("Cache-Control: no-store\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        out.write(headers.toByteArray(Charsets.US_ASCII))
                        out.write(body)
                        out.flush()
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun buildHtmlPage(summary: String, report: String): String {
        val escapedSummary = escapeHtml(summary)
        val escapedReport = escapeHtml(report)
        return """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>AMuseic Crash Report</title>
<style>
  :root { color-scheme: dark; }
  body {
    margin: 0; padding: 20px 16px 32px;
    background: #101114; color: #f1f3f5;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
  }
  .wrap { max-width: 960px; margin: 0 auto; }
  h1 { margin: 0 0 6px; font-size: 22px; color: #ff6b6b; }
  .summary { margin: 0 0 16px; color: #c5c9d3; font-size: 14px; word-break: break-word; }
  .actions { display: flex; flex-wrap: wrap; gap: 10px; margin-bottom: 16px; }
  button, a.btn {
    appearance: none; border: 0; border-radius: 10px;
    padding: 10px 16px; font-size: 14px; font-weight: 600;
    text-decoration: none; cursor: pointer;
    background: #2b303b; color: #f1f3f5;
  }
  button.primary { background: #fa233b; color: #fff; }
  pre {
    margin: 0; padding: 14px; border-radius: 12px;
    background: #181a20; border: 1px solid #2a2e38;
    font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
    font-size: 12px; line-height: 1.45; overflow-x: auto;
    white-space: pre-wrap; word-break: break-word;
  }
</style>
</head>
<body>
<div class="wrap">
  <h1>AMuseic Crash Report</h1>
  <p class="summary">$escapedSummary</p>
  <div class="actions">
    <button class="primary" id="copyBtn" onclick="copyLog()">Copy Crash Log</button>
    <a class="btn" href="/crash.txt" download="amuseic-crash.txt">Download .txt</a>
  </div>
  <pre id="log">$escapedReport</pre>
</div>
<script>
function copyLog() {
  var text = document.getElementById('log').textContent;
  var btn = document.getElementById('copyBtn');
  function done() {
    btn.textContent = 'Copied!';
    setTimeout(function() { btn.textContent = 'Copy Crash Log'; }, 2000);
  }
  if (navigator.clipboard && window.isSecureContext) {
    navigator.clipboard.writeText(text).then(done, fallbackCopy);
  } else {
    fallbackCopy();
  }
  function fallbackCopy() {
    var ta = document.createElement('textarea');
    ta.value = text;
    ta.style.position = 'fixed';
    ta.style.opacity = '0';
    document.body.appendChild(ta);
    ta.focus();
    ta.select();
    try { document.execCommand('copy'); done(); } catch (e) {}
    document.body.removeChild(ta);
  }
}
</script>
</body>
</html>"""
    }

    private fun escapeHtml(input: String): String =
        buildString(input.length + 32) {
            for (ch in input) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&#39;")
                    else -> append(ch)
                }
            }
        }

    companion object {
        private const val PREFERRED_PORT = 8765

        fun findLanIpv4Address(): String? {
            return try {
                val candidates = mutableListOf<Pair<Int, String>>()
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
                for (iface in interfaces) {
                    if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                    val name = iface.name.lowercase()
                    val priority = when {
                        name.startsWith("wlan") || name.startsWith("eth") -> 0
                        name.startsWith("en") -> 1
                        else -> 2
                    }
                    for (addr in iface.inetAddresses) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                            val ip = addr.hostAddress ?: continue
                            val sitePriority = if (addr.isSiteLocalAddress) priority else priority + 10
                            candidates.add(sitePriority to ip)
                        }
                    }
                }
                candidates.minByOrNull { it.first }?.second
            } catch (_: Exception) {
                null
            }
        }
    }
}
