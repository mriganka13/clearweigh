package io.github.mriganka13.clearweigh.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.os.Build
import java.util.ArrayDeque
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Serializes Android BLE GATT operations so only ONE operation is ever in flight.
 *
 * Android's BluetoothGatt silently returns false or drops callbacks when multiple
 * writeDescriptor/writeCharacteristic/readCharacteristic calls overlap—the #1 cause
 * of flaky connections in legacy smart-scale apps.
 */
class GattOperationQueue(
    private val scheduler: ScheduledExecutorService,
    private val timeoutMillis: Long = 5_000L,
    private val onEvent: (direction: String, target: String, payload: String, note: String) -> Unit,
) {
    private sealed class Operation(val label: String) {
        abstract fun execute(gatt: BluetoothGatt): Boolean

        class EnableNotify(
            val char: BluetoothGattCharacteristic,
            val useIndication: Boolean,
        ) : Operation("Enable ${if (useIndication) "indicate" else "notify"} ${ByteCodec.shortHexLabel(char.uuid)}") {
            @SuppressLint("MissingPermission")
            override fun execute(gatt: BluetoothGatt): Boolean {
                val localOk = gatt.setCharacteristicNotification(char, true)
                if (!localOk) return false
                val descriptor = char.getDescriptor(BleUuids.CLIENT_CHARACTERISTIC_CONFIG)
                    ?: return true // No CCCD; nothing further to wait for (caller completes immediately)
                val value = if (useIndication) {
                    BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                } else {
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                }
                return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(descriptor, value) == android.bluetooth.BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    descriptor.value = value
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(descriptor)
                }
            }
        }

        class WriteCharacteristic(
            val char: BluetoothGattCharacteristic,
            val payload: ByteArray,
            val writeLabel: String,
            val preferNoResponse: Boolean,
        ) : Operation(writeLabel) {
            @SuppressLint("MissingPermission")
            override fun execute(gatt: BluetoothGatt): Boolean {
                val canNoRsp = (char.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                val canDefault = (char.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0
                val writeType = when {
                    preferNoResponse && canNoRsp -> BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                    canDefault -> BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    else -> BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                }
                return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeCharacteristic(char, payload, writeType) == android.bluetooth.BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    char.writeType = writeType
                    @Suppress("DEPRECATION")
                    char.value = payload
                    @Suppress("DEPRECATION")
                    gatt.writeCharacteristic(char)
                }
            }
        }
    }

    private val lock = Any()
    private val queue = ArrayDeque<Operation>()
    private var activeGatt: BluetoothGatt? = null
    private var inFlight: Operation? = null
    private var timeoutFuture: ScheduledFuture<*>? = null
    private var onDrained: (() -> Unit)? = null

    fun attach(gatt: BluetoothGatt) {
        synchronized(lock) {
            activeGatt = gatt
        }
    }

    fun enqueueEnableNotifications(
        char: BluetoothGattCharacteristic,
        useIndication: Boolean,
    ) {
        enqueue(Operation.EnableNotify(char, useIndication))
    }

    fun enqueueWrite(
        char: BluetoothGattCharacteristic,
        payload: ByteArray,
        label: String,
        preferNoResponse: Boolean = false,
    ) {
        enqueue(Operation.WriteCharacteristic(char, payload, label, preferNoResponse))
    }

    fun whenDrained(callback: () -> Unit) {
        val callNow: Boolean
        synchronized(lock) {
            if (inFlight == null && queue.isEmpty()) {
                callNow = true
            } else {
                onDrained = callback
                callNow = false
            }
        }
        if (callNow) callback()
    }

    fun completeCurrent(success: Boolean, status: Int) {
        val opLabel: String?
        synchronized(lock) {
            timeoutFuture?.cancel(false)
            timeoutFuture = null
            opLabel = inFlight?.label
            inFlight = null
        }
        if (opLabel != null) {
            onEvent(
                if (success) "INFO" else "ERROR",
                "GATT",
                "status=$status",
                "$opLabel ${if (success) "OK" else "failed"}",
            )
        }
        pumpNext()
    }

    fun clear() {
        synchronized(lock) {
            timeoutFuture?.cancel(false)
            timeoutFuture = null
            queue.clear()
            inFlight = null
            onDrained = null
            activeGatt = null
        }
    }

    private fun enqueue(op: Operation) {
        synchronized(lock) {
            queue.addLast(op)
        }
        pumpNext()
    }

    private fun pumpNext() {
        val gatt: BluetoothGatt
        val next: Operation
        val drainedCallback: (() -> Unit)?
        synchronized(lock) {
            if (inFlight != null) return
            val g = activeGatt ?: return
            if (queue.isEmpty()) {
                drainedCallback = onDrained
                onDrained = null
                drainedCallback?.invoke()
                return
            }
            next = queue.removeFirst()
            inFlight = next
            gatt = g
            timeoutFuture = scheduler.schedule(
                {
                    onEvent("ERROR", "GATT", "timeout", "${next.label} timed out after ${timeoutMillis}ms")
                    completeCurrent(success = false, status = -1)
                },
                timeoutMillis,
                TimeUnit.MILLISECONDS,
            )
        }

        val started = try {
            next.execute(gatt)
        } catch (e: Exception) {
            onEvent("ERROR", "GATT", e.message ?: "exception", "${next.label} threw ${e.javaClass.simpleName}")
            false
        }

        if (!started) {
            completeCurrent(success = false, status = -2)
        } else if (next is Operation.EnableNotify &&
            next.char.getDescriptor(BleUuids.CLIENT_CHARACTERISTIC_CONFIG) == null
        ) {
            // No CCCD write was triggered, so no onDescriptorWrite callback will arrive.
            completeCurrent(success = true, status = 0)
        } else if (next is Operation.WriteCharacteristic) {
            onEvent(
                "TX",
                ByteCodec.shortHexLabel(next.char.uuid),
                ByteCodec.toHex(next.payload),
                next.writeLabel,
            )
        }
    }
}
