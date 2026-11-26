package com.example.p2p.transport

import com.example.p2p.model.LogCategory
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolConstants
import com.example.p2p.protocol.ProtocolMessage
import java.io.BufferedOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

interface TransportCallbacks {
  fun onSocketConnected(remoteAddress: String)
  fun onLineReceived(rawLine: String)
  fun onSocketDisconnected(reason: String)
  fun onSocketError(code: String, message: String)
  fun onLog(category: LogCategory, message: String)
}

/**
 * Native TCP socket transport with UTF-8 newline framing and heartbeat monitoring.
 * Uses a single active connection at a time and restricts server binding to the P2P
 * interface address whenever provided by WifiP2pInfo.
 */
class SocketTransport(
  private val scope: CoroutineScope,
  private val callbacks: TransportCallbacks
) {
  private val writeMutex = Mutex()
  private val isClosed = AtomicBoolean(false)

  @Volatile private var serverSocket: ServerSocket? = null
  @Volatile private var activeSocket: Socket? = null
  @Volatile private var outputStream: BufferedOutputStream? = null
  @Volatile private var acceptJob: Job? = null
  @Volatile private var ioJob: Job? = null
  @Volatile private var heartbeatJob: Job? = null
  @Volatile private var lastInboundActivityMs: Long = 0L
  @Volatile private var activeSessionIdProvider: () -> String = { "" }

  fun startServer(
    bindAddress: InetAddress?,
    port: Int = ProtocolConstants.SERVICE_PORT,
    sessionIdProvider: () -> String
  ) {
    val previousAccept = acceptJob
    val previousIo = ioJob
    val previousHb = heartbeatJob
    acceptJob = null
    ioJob = null
    heartbeatJob = null
    val oldOut = outputStream
    val oldSock = activeSocket
    val oldServer = serverSocket
    outputStream = null
    activeSocket = null
    serverSocket = null

    isClosed.set(false)
    activeSessionIdProvider = sessionIdProvider

    acceptJob =
      scope.launch(Dispatchers.IO) {
        previousHb?.cancel()
        previousIo?.cancel()
        previousAccept?.cancel()
        runCatching { oldOut?.close() }
        runCatching { oldSock?.close() }
        runCatching { oldServer?.close() }

        try {
          val server = bindServerWithRetry(bindAddress, port)
          server.soTimeout = 1000
          serverSocket = server

          while (isActive && !isClosed.get()) {
            val client =
              try {
                server.accept()
              } catch (_: SocketTimeoutException) {
                continue
              } catch (e: IOException) {
                if (!isClosed.get()) {
                  callbacks.onSocketError("SERVER_ACCEPT_FAILED", e.message ?: "Accept error")
                }
                break
              }

            if (activeSocket != null && activeSocket?.isClosed == false) {
              callbacks.onLog(
                LogCategory.SOCK,
                "Rejected extra client ${client.inetAddress.hostAddress}: session already active"
              )
              try {
                val err =
                  ProtocolCodec.encodeLine(
                    ProtocolMessage.ErrorMsg(
                      sessionId = activeSessionIdProvider(),
                      messageId = UUID.randomUUID().toString(),
                      code = "SECOND_CLIENT_REJECTED",
                      message = "Only one active peer is supported"
                    )
                  )
                client.getOutputStream().write(err.toByteArray(Charsets.UTF_8))
                client.getOutputStream().flush()
              } catch (_: Exception) {
              } finally {
                runCatching { client.close() }
              }
              continue
            }

            attachSocket(client)
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          if (!isClosed.get()) {
            callbacks.onSocketError(
              "SERVER_BIND_FAILED",
              "Failed to start TCP server on port $port: ${e.message}"
            )
          }
        }
      }
  }

  private suspend fun bindServerWithRetry(bindAddress: InetAddress?, port: Int): ServerSocket {
    var lastError: IOException? = null
    val maxAttempts = 8
    repeat(maxAttempts) { attempt ->
      if (bindAddress != null) {
        val specificServer = ServerSocket()
        specificServer.reuseAddress = true
        try {
          specificServer.bind(InetSocketAddress(bindAddress, port), 4)
          callbacks.onLog(
            LogCategory.SOCK,
            "TCP ServerSocket bound to P2P interface ${bindAddress.hostAddress}:$port"
          )
          return specificServer
        } catch (e: IOException) {
          lastError = e
          runCatching { specificServer.close() }
          callbacks.onLog(
            LogCategory.SOCK,
            "Bind to ${bindAddress.hostAddress}:$port failed on attempt ${attempt + 1}/$maxAttempts (${e.message})"
          )
          // After giving the P2P interface one brief retry to bring up 192.168.49.1,
          // fall back to a FRESH wildcard ServerSocket (Android closes a ServerSocket when bind() fails).
          if (attempt >= 1) {
            val wildcardServer = ServerSocket()
            wildcardServer.reuseAddress = true
            try {
              wildcardServer.bind(InetSocketAddress(port), 4)
              callbacks.onLog(
                LogCategory.SOCK,
                "TCP ServerSocket bound to wildcard 0.0.0.0:$port (fallback after ${bindAddress.hostAddress} bind failed)"
              )
              return wildcardServer
            } catch (wildcardErr: IOException) {
              lastError = wildcardErr
              runCatching { wildcardServer.close() }
              callbacks.onLog(
                LogCategory.SOCK,
                "Wildcard bind :$port failed on attempt ${attempt + 1}/$maxAttempts (${wildcardErr.message})"
              )
            }
          }
        }
      } else {
        val wildcardServer = ServerSocket()
        wildcardServer.reuseAddress = true
        try {
          wildcardServer.bind(InetSocketAddress(port), 4)
          callbacks.onLog(LogCategory.SOCK, "TCP ServerSocket bound on port $port")
          return wildcardServer
        } catch (e: IOException) {
          lastError = e
          runCatching { wildcardServer.close() }
        }
      }
      if (attempt < maxAttempts - 1) {
        delay(350L)
      }
    }
    throw lastError ?: IOException("Unable to bind ServerSocket on port $port")
  }

  fun connectClient(
    hostAddress: String,
    port: Int = ProtocolConstants.SERVICE_PORT,
    connectTimeoutMs: Int = 3_500,
    sessionIdProvider: () -> String
  ) {
    val previousAccept = acceptJob
    val previousIo = ioJob
    val previousHb = heartbeatJob
    acceptJob = null
    ioJob = null
    heartbeatJob = null
    val oldOut = outputStream
    val oldSock = activeSocket
    val oldServer = serverSocket
    outputStream = null
    activeSocket = null
    serverSocket = null

    isClosed.set(false)
    activeSessionIdProvider = sessionIdProvider

    ioJob =
      scope.launch(Dispatchers.IO) {
        previousHb?.cancel()
        previousIo?.cancel()
        previousAccept?.cancel()
        runCatching { oldOut?.close() }
        runCatching { oldSock?.close() }
        runCatching { oldServer?.close() }

        var lastException: Exception? = null
        val maxAttempts = 8
        for (attempt in 1..maxAttempts) {
          if (!isActive || isClosed.get()) return@launch
          var socket: Socket? = null
          try {
            callbacks.onLog(
              LogCategory.SOCK,
              "Connecting TCP client to $hostAddress:$port (attempt $attempt/$maxAttempts)..."
            )
            socket = Socket()
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(hostAddress, port), connectTimeoutMs)
            attachSocket(socket)
            return@launch
          } catch (e: CancellationException) {
            runCatching { socket?.close() }
            throw e
          } catch (e: Exception) {
            runCatching { socket?.close() }
            lastException = e
            callbacks.onLog(
              LogCategory.SOCK,
              "TCP connect attempt $attempt/$maxAttempts failed: ${e.message}"
            )
            if (attempt < maxAttempts && !isClosed.get()) {
              delay(650L)
            }
          }
        }
        if (!isClosed.get() && lastException != null) {
          callbacks.onSocketError(
            "SOCKET_CONNECT_FAILED",
            "TCP connect to $hostAddress:$port failed: ${lastException.message}"
          )
          callbacks.onSocketDisconnected("Connect failed: ${lastException.message}")
        }
      }
  }

  private fun attachSocket(socket: Socket) {
    socket.tcpNoDelay = true
    socket.soTimeout = 0
    activeSocket = socket
    outputStream = BufferedOutputStream(socket.getOutputStream())
    lastInboundActivityMs = System.currentTimeMillis()

    val remote = "${socket.inetAddress?.hostAddress ?: "unknown"}:${socket.port}"
    callbacks.onLog(LogCategory.SOCK, "TCP socket connected with $remote")
    callbacks.onSocketConnected(remote)

    startHeartbeatMonitor(socket)
    startReaderLoop(socket)
  }

  private fun startReaderLoop(socket: Socket) {
    ioJob =
      scope.launch(Dispatchers.IO) {
        val reader = LineFrameReader(ProtocolConstants.MAX_FRAME_BYTES)
        val buffer = ByteArray(4096)
        var disconnectReason = "Remote closed connection"
        try {
          val input = socket.getInputStream()
          while (isActive && !isClosed.get() && !socket.isClosed) {
            val read = input.read(buffer)
            if (read == -1) {
              disconnectReason = "EOF from peer"
              break
            }
            if (read > 0) {
              lastInboundActivityMs = System.currentTimeMillis()
              val events = reader.feed(buffer, read)
              for (event in events) {
                when (event) {
                  is LineFrameReader.FrameEvent.Line -> callbacks.onLineReceived(event.text)
                  is LineFrameReader.FrameEvent.OversizedError -> {
                    callbacks.onLog(
                      LogCategory.ERR,
                      "Rejected oversized frame (> ${ProtocolConstants.MAX_FRAME_BYTES} bytes)"
                    )
                    callbacks.onSocketError(
                      "FRAME_TOO_LARGE",
                      "Incoming JSON frame exceeded 16 KiB limit"
                    )
                  }
                }
              }
            }
          }
        } catch (e: IOException) {
          if (!isClosed.get()) {
            disconnectReason = e.message ?: "Socket read IOException"
          }
        } finally {
          cleanupActiveSocketOnly()
          if (!isClosed.get()) {
            callbacks.onSocketDisconnected(disconnectReason)
          }
        }
      }
  }

  private fun startHeartbeatMonitor(socket: Socket) {
    heartbeatJob?.cancel()
    heartbeatJob =
      scope.launch(Dispatchers.IO) {
        while (isActive && !isClosed.get() && activeSocket === socket && !socket.isClosed) {
          delay(ProtocolConstants.HEARTBEAT_INTERVAL_MS)
          if (activeSocket !== socket || socket.isClosed || isClosed.get()) break

          val sessionId = activeSessionIdProvider()
          if (sessionId.isNotBlank()) {
            sendRawLine(
              ProtocolCodec.encodeLine(
                ProtocolMessage.Ping(
                  sessionId = sessionId,
                  messageId = UUID.randomUUID().toString()
                )
              )
            )
          }

          val idleMs = System.currentTimeMillis() - lastInboundActivityMs
          if (idleMs > ProtocolConstants.HEARTBEAT_TIMEOUT_MS) {
            callbacks.onLog(
              LogCategory.ERR,
              "Heartbeat timeout (${idleMs}ms > ${ProtocolConstants.HEARTBEAT_TIMEOUT_MS}ms)"
            )
            callbacks.onSocketError("HEARTBEAT_TIMEOUT", "No heartbeat response within 6s")
            runCatching { socket.close() }
            break
          }
        }
      }
  }

  suspend fun sendMessage(message: ProtocolMessage): Boolean {
    return sendRawLine(ProtocolCodec.encodeLine(message))
  }

  suspend fun sendRawLine(lineWithNewline: String): Boolean {
    val line = if (lineWithNewline.endsWith("\n")) lineWithNewline else "$lineWithNewline\n"
    val bytes = line.toByteArray(Charsets.UTF_8)
    if (bytes.size > ProtocolConstants.MAX_FRAME_BYTES + 1) {
      callbacks.onSocketError("OUTBOUND_FRAME_TOO_LARGE", "Outbound frame exceeded 16 KiB")
      return false
    }
    return withContext(Dispatchers.IO) {
      writeMutex.withLock {
        val out = outputStream
        val sock = activeSocket
        if (out == null || sock == null || sock.isClosed) {
          false
        } else {
          try {
            out.write(bytes)
            out.flush()
            true
          } catch (e: IOException) {
            callbacks.onLog(LogCategory.ERR, "Socket write failed: ${e.message}")
            false
          }
        }
      }
    }
  }

  fun isServerRunning(): Boolean =
    !isClosed.get() && serverSocket != null && serverSocket?.isClosed == false

  private fun cleanupActiveSocketOnly() {
    heartbeatJob?.cancel()
    heartbeatJob = null
    val out = outputStream
    val sock = activeSocket
    outputStream = null
    activeSocket = null
    if (out != null || sock != null) {
      scope.launch(Dispatchers.IO + NonCancellable) {
        runCatching { out?.close() }
        runCatching { sock?.close() }
      }
    }
  }

  fun stop() {
    isClosed.set(true)
    acceptJob?.cancel()
    acceptJob = null
    ioJob?.cancel()
    ioJob = null
    val srv = serverSocket
    serverSocket = null
    cleanupActiveSocketOnly()
    if (srv != null) {
      scope.launch(Dispatchers.IO + NonCancellable) {
        runCatching { srv.close() }
      }
    }
  }
}
