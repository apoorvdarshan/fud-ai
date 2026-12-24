package com.apoorvdarshan.calorietracker.services.computerlink

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.nio.ByteBuffer

/**
 * Whole messages over one connection: plain JSON at first, encrypted once [secure] is called.
 * Reads and writes block, so they belong on a background thread.
 */
internal class ComputerLinkWire(private val socket: Socket) : Closeable {
    private val input = DataInputStream(socket.getInputStream().buffered())
    private val output = socket.getOutputStream()
    private var keys: ComputerLinkCrypto.Keys? = null
    private var sent = 0L
    private var received = 0L

    val plainMessages = mutableListOf<ByteArray>()

    /** The address on this phone the computer connected to. */
    val localAddress: InetAddress get() = socket.localAddress

    fun secure(keys: ComputerLinkCrypto.Keys) {
        this.keys = keys
    }

    fun send(message: JsonObject) {
        var body = message.toString().toByteArray()
        val keys = keys
        if (keys != null) {
            body = ComputerLinkCrypto.seal(body, keys.toComputer, sent)
            sent += 1
        } else {
            plainMessages += body
        }
        output.write(ByteBuffer.allocate(4 + body.size).putInt(body.size).put(body).array())
        output.flush()
    }

    fun receive(): JsonObject {
        val length = input.readInt()
        val keys = keys
        if (length <= 0 || length > (if (keys == null) MAXIMUM_PLAIN else MAXIMUM_SEALED)) throw IOException("Bad message")
        var body = ByteArray(length).also(input::readFully)
        if (keys != null) {
            body = ComputerLinkCrypto.open(body, keys.fromComputer, received)
            received += 1
        } else {
            plainMessages += body
        }
        return Json.parseToJsonElement(String(body)).jsonObject
    }

    /** Also ends a read that is waiting. */
    override fun close() {
        runCatching { socket.close() }
    }

    private companion object {
        const val MAXIMUM_PLAIN = 4 * 1024
        const val MAXIMUM_SEALED = 1024 * 1024
    }
}
