package com.example.p2p.wired.ethernet

import android.net.Network
import com.example.p2p.model.LogCategory
import com.example.p2p.protocol.ProtocolCodec
import com.example.p2p.protocol.ProtocolConstants
import com.example.p2p.protocol.ProtocolMessage
import com.example.p2p.transport.LineFrameReader
import java.io.BufferedOutputStream
import java.io.IOException
import java.net.Inet4Address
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

interface EthernetTransportCallbacks {
  fun onEthernetSocketConnected(localEndpoint: String, remoteEndpoint: String)
  fun onEthernetLineReceived(rawLine: String)
  fun onEthernetSocketDisconnected(reason: String)
  fun onEthernetSocketError(code: String, message: String)
  fun onEthernetLog(category: LogCategory, message: String)
}

/**
 * TCP transport strictly bound to Android's TRANSPORT_ETHERNET Network & IPv4 address.
 * Never binds the entire process and never falls back to Wi-Fi or cellular interfaces.
 */
class EthernetTcpTransport(
  private val scope: CoroutineScope,
  private val callbacks: EthernetTransportCallbacks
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
    localIpv4: String,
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
          val bindAddr = InetAddress.getByName(localIpv4)
          if (bindAddr !is Inet4Address || bindAddr.isLoopbackAddress) {
            callbacks.onEthernetSocketError(
              "INVALID_ETH_BIND_IP",
              "Refused to bind server to non-Ethernet IPv4: $localIpv4"
            )
            return@launch
          }
          val server = ServerSocket()
          server.reuseAddress = true
          server.bind(InetSocketAddress(bindAddr, port), 4)
          server.soTimeout = 1000
          serverSocket = server
          callbacks.onEthernetLog(
            LogCategory.SOCK,
            "Ethernet TCP ServerSocket bound strictly to $localIpv4:$port"
          )

          while (isActive && !isClosed.get()) {
            val client =
              try {
                server.accept()
              } catch (_: SocketTimeoutException) {
                continue
              } catch (e: IOException) {
                if (!isClosed.get()) {
                  callbacks.onEthernetSocketError("ETH_ACCEPT_FAILED", e.message ?: "Accept error")
                }
                break
              }

            if (activeSocket != null && activeSocket?.isClosed == false) {
              callbacks.onEthernetLog(
                LogCategory.SOCK,
                "Rejected extra Ethernet client ${client.inetAddress.hostAddress}: session already active"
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

            attachSocket(client, expectedLocalIp = localIpv4)
          }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          if (!isClosed.get()) {
            callbacks.onEthernetSocketError(
              "ETH_SERVER_BIND_FAILED",
              "Ethernet TCP bind $localIpv4:$port failed: ${e.message}"
            )
          }
        }
      }
  }

  fun connectClient(
    network: Network,
    expectedLocalIp: String?,
    targetHost: String,
    port: Int = ProtocolConstants.SERVICE_PORT,
    connectTimeoutMs: Int = ProtocolConstants.WIRED_CONNECT_TIMEOUT_MS.toInt(),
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

        var socket: Socket? = null
        try {
          callbacks.onEthernetLog(
            LogCategory.SOCK,
            "Connecting Ethernet TCP client via netHandle=${network.networkHandle} to $targetHost:$port ..."
          )
          socket = network.socketFactory.createSocket()
          socket.tcpNoDelay = true
          runCatching { network.bindSocket(socket) }
          socket.connect(InetSocketAddress(targetHost, port), connectTimeoutMs)

          val actualLocal = socket.localAddress?.hostAddress
          if (!expectedLocalIp.isNullOrBlank() && actualLocal != null && actualLocal != expectedLocalIp) {
            callbacks.onEthernetLog(
              LogCategory.ERR,
              "Blocked non-Ethernet route: local=$actualLocal expected=$expectedLocalIp"
            )
            runCatching { socket.close() }
            callbacks.onEthernetSocketError(
              "NON_ETHERNET_ROUTE",
              "连接实际走到了非以太网地址 ($actualLocal != $expectedLocalIp)，已拒绝回退无线网络"
            )
            callbacks.onEthernetSocketDisconnected("Route validation failed ($actualLocal)")
            return@launch
          }

          attachSocket(socket, expectedLocalIp = expectedLocalIp)
        } catch (e: CancellationException) {
          runCatching { socket?.close() }
          throw e
        } catch (e: Exception) {
          runCatching { socket?.close() }
          if (!isClosed.get()) {
            callbacks.onEthernetSocketError(
              "ETH_CONNECT_FAILED",
              "Ethernet TCP connect to $targetHost:$port failed: ${e.message}"
            )
            callbacks.onEthernetSocketDisconnected("Connect failed: ${e.message}")
          }
        }
      }
  }

  private fun attachSocket(socket: Socket, expectedLocalIp: String?) {
    socket.tcpNoDelay = true
    socket.soTimeout = 0
    activeSocket = socket
    outputStream = BufferedOutputStream(socket.getOutputStream())
    lastInboundActivityMs = System.currentTimeMillis()

    val localEndpoint = "${socket.localAddress?.hostAddress ?: expectedLocalIp ?: "?"}:${socket.localPort}"
    val remoteEndpoint = "${socket.inetAddress?.hostAddress ?: "?"}:${socket.port}"
    callbacks.onEthernetLog(
      LogCategory.SOCK,
      "Ethernet TCP socket connected: local=$localEndpoint <-> remote=$remoteEndpoint"
    )
    callbacks.onEthernetSocketConnected(localEndpoint, remoteEndpoint)

    startHeartbeatMonitor(socket)
    startReaderLoop(socket)
  }

  private fun startReaderLoop(socket: Socket) {
    ioJob =
      scope.launch(Dispatchers.IO) {
        val reader = LineFrameReader(ProtocolConstants.MAX_FRAME_BYTES)
        val buffer = ByteArray(4096)
        var disconnectReason = "Remote closed Ethernet TCP connection"
        try {
          val input = socket.getInputStream()
          while (isActive && !isClosed.get() && !socket.isClosed) {
            val read = input.read(buffer)
            if (read == -1) {
              disconnectReason = "EOF from Ethernet peer"
              break
            }
            if (read > 0) {
              lastInboundActivityMs = System.currentTimeMillis()
              val events = reader.feed(buffer, read)
              for (event in events) {
                when (event) {
                  is LineFrameReader.FrameEvent.Line -> callbacks.onEthernetLineReceived(event.text)
                  is LineFrameReader.FrameEvent.OversizedError -> {
                    callbacks.onEthernetLog(
                      LogCategory.ERR,
                      "Rejected oversized Ethernet frame (> ${ProtocolConstants.MAX_FRAME_BYTES} bytes)"
                    )
                    callbacks.onEthernetSocketError(
                      "FRAME_TOO_LARGE",
                      "Incoming JSON frame exceeded 16 KiB limit"
                    )
                    runCatching { socket.close() }
                    return@launch
                  }
                }
              }
            }
          }
        } catch (e: IOException) {
          if (!isClosed.get()) {
            disconnectReason = e.message ?: "Ethernet socket read IOException"
          }
        } finally {
          cleanupActiveSocketOnly()
          if (!isClosed.get()) {
            callbacks.onEthernetSocketDisconnected(disconnectReason)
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
            callbacks.onEthernetLog(
              LogCategory.ERR,
              "Ethernet heartbeat timeout (${idleMs}ms > ${ProtocolConstants.HEARTBEAT_TIMEOUT_MS}ms)"
            )
            callbacks.onEthernetSocketError("HEARTBEAT_TIMEOUT", "连续 3 次心跳超时 (6s)")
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
      callbacks.onEthernetSocketError("OUTBOUND_FRAME_TOO_LARGE", "Outbound frame exceeded 16 KiB")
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
            callbacks.onEthernetLog(LogCategory.ERR, "Ethernet write failed: ${e.message}")
            false
          }
        }
      }
    }
  }

  fun isServerRunning(): Boolean =
    !isClosed.get() && serverSocket != null && serverSocket?.isClosed == false

  fun isSocketConnected(): Boolean =
    !isClosed.get() && activeSocket != null && activeSocket?.isClosed == false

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
