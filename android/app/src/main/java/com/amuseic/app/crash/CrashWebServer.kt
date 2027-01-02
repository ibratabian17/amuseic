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
        val lineCount = report.lineSequence().count()
        return """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>AMuseic Crash Report</title>
<style>
  :root {
    color-scheme: dark;
    --bg: #111318;
    --surface-lowest: #0c0e13;
    --surface-low: #191b22;
    --surface: #1e2028;
    --surface-high: #282b34;
    --on-surface: #e3e2e9;
    --on-surface-variant: #c4c6d0;
    --outline-variant: #44474f;
    --primary: #adc6ff;
    --on-primary: #102f60;
    --secondary-container: #3e4759;
    --on-secondary-container: #dae2f9;
    --error-container: #93000a;
    --on-error-container: #ffdad6;
  }
  * { box-sizing: border-box; }
  body {
    margin: 0;
    padding: 24px 16px 40px;
    background: var(--bg);
    color: var(--on-surface);
    font-family: "Inter", -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    -webkit-font-smoothing: antialiased;
  }
  .wrap { max-width: 920px; margin: 0 auto; display: flex; flex-direction: column; gap: 18px; }
  .hero { display: flex; align-items: center; gap: 16px; }
  .badge {
    flex: 0 0 54px; height: 54px; border-radius: 18px;
    background: var(--error-container); color: var(--on-error-container);
    display: grid; place-items: center; font-size: 24px; font-weight: 800;
  }
  h1 { margin: 0 0 4px; font-size: 24px; font-weight: 800; letter-spacing: -0.02em; }
  .summary { margin: 0; color: var(--on-surface-variant); font-size: 14px; line-height: 1.45; word-break: break-word; }
  .actions { display: flex; flex-wrap: wrap; gap: 10px; }
  button, a.btn {
    appearance: none; border: 0; border-radius: 999px;
    padding: 12px 22px; font-size: 14px; font-weight: 700;
    text-decoration: none; cursor: pointer;
    transition: border-radius 140ms ease, transform 140ms ease, background-color 140ms ease;
    background: var(--secondary-container); color: var(--on-secondary-container);
  }
  button.primary { background: var(--primary); color: var(--on-primary); }
  button:active, a.btn:active { border-radius: 14px; transform: scale(0.98); }
  .log-card {
    background: var(--surface-lowest);
    border: 1px solid var(--outline-variant);
    border-radius: 24px;
    overflow: hidden;
  }
  .log-head {
    display: flex; justify-content: space-between; align-items: center;
    padding: 12px 18px;
    background: var(--surface-low);
    border-bottom: 1px solid var(--outline-variant);
    font-size: 13px; font-weight: 700;
  }
  .log-head span:last-child { color: var(--on-surface-variant); font-weight: 500; }
  pre {
    margin: 0; padding: 16px 18px;
    font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
    font-size: 12px; line-height: 1.5; overflow-x: auto;
    white-space: pre-wrap; word-break: break-word;
  }
</style>
</head>
<body>
<div class="wrap">
  <div class="hero">
    <div class="badge">!</div>
    <div>
      <h1>AMuseic stopped</h1>
      <p class="summary">$escapedSummary</p>
    </div>
  </div>
  <div class="actions">
    <button class="primary" id="copyBtn" onclick="copyLog()">Copy crash log</button>
    <a class="btn" href="/crash.txt" download="amuseic-crash.txt">Download .txt</a>
  </div>
  <div class="log-card">
    <div class="log-head">
      <span>Diagnostic log</span>
      <span>$lineCount lines</span>
    </div>
    <pre id="log">$escapedReport</pre>
  </div>
</div>
<script>
function copyLog() {
  var text = document.getElementById('log').textContent;
  var btn = document.getElementById('copyBtn');
  function done() {
    btn.textContent = 'Copied!';
    setTimeout(function() { btn.textContent = 'Copy crash log'; }, 2200);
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
