package io.github.mriganka13.clearweigh

import io.github.mriganka13.clearweigh.ble.BleUuids
import io.github.mriganka13.clearweigh.ble.ByteCodec
import io.github.mriganka13.clearweigh.ble.ParseContext
import io.github.mriganka13.clearweigh.ble.ScaleMeasurementAssembler
import io.github.mriganka13.clearweigh.ble.protocols.BluetoothSigProtocol
import io.github.mriganka13.clearweigh.ble.protocols.ChipseaFff0Protocol
import io.github.mriganka13.clearweigh.ble.protocols.LefuFfb0Protocol
import io.github.mriganka13.clearweigh.ble.protocols.Medisana78b2Protocol
import io.github.mriganka13.clearweigh.ble.protocols.ProtocolRegistry
import io.github.mriganka13.clearweigh.ble.protocols.QnScaleFfe0Protocol
import io.github.mriganka13.clearweigh.ble.protocols.YunmaiFfe0Protocol
import io.github.mriganka13.clearweigh.domain.BodyMetricsCalculator
import io.github.mriganka13.clearweigh.domain.CsvExporter
import io.github.mriganka13.clearweigh.model.ScaleProtocolType
import io.github.mriganka13.clearweigh.model.WeightUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class BleProtocolAndMetricsTest {
    private val fixedNow = Instant.parse("2026-12-19T14:00:00Z")
    private val ctx = ParseContext(now = fixedNow, zoneId = ZoneOffset.UTC)

    @Test
    fun byteCodec_uuidAndHexRoundTrip() {
        val wss = ByteCodec.uuid16(0x181D)
        assertEquals(UUID.fromString("0000181d-0000-1000-8000-00805f9b34fb"), wss)
        assertEquals(0x181D, ByteCodec.shortUuid(wss))
        assertNull(ByteCodec.shortUuid(UUID.fromString("12345678-1234-5678-9abc-def012345678")))

        val bytes = ByteCodec.fromHex("0A FF-1B:00 2C")
        assertArrayEquals(byteArrayOf(0x0A, 0xFF.toByte(), 0x1B, 0x00, 0x2C), bytes)
        assertEquals("0A FF 1B 00 2C", ByteCodec.toHex(bytes))
        assertArrayEquals(byteArrayOf(0x0A, 0xFF.toByte()), ByteCodec.fromHex("0aff"))
    }

    @Test
    fun byteCodec_bleDateTimeAndChecksum() {
        // 2026-12-19 14:30:45
        val dt = byteArrayOf(0xEA.toByte(), 0x07, 12, 19, 14, 30, 45)
        val parsed = ByteCodec.parseBleDateTime(dt, 0, ZoneOffset.UTC)
        assertEquals(Instant.parse("2026-12-19T14:30:45Z"), parsed)

        val invalid = byteArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)
        assertNull(ByteCodec.parseBleDateTime(invalid, 0, ZoneOffset.UTC))

        val raw = byteArrayOf(0x0D, 0x10, 0x06, 0x01, 0x17)
        assertEquals(0x10 xor 0x06 xor 0x01, ByteCodec.xorChecksum(raw, 1, 4))
    }

    @Test
    fun bluetoothSig_weightMeasurement_siWithOptionalFields() {
        val protocol = BluetoothSigProtocol()
        // flags = 0x0E (SI + timestamp + userId + bmi/height)
        // weight = 75.50 kg -> 75.50 / 0.005 = 15100 = 0x3AFC LE -> FC 3A
        // timestamp = 2026-12-19 08:15:00
        // userId = 2
        // bmi = 24.2 -> 242 = 0x00F2 LE -> F2 00
        // height = 1.766 m -> 1766 = 0x06E6 LE -> E6 06
        val payload = ByteCodec.fromHex(
            "0E FC 3A EA 07 0C 13 08 0F 00 02 F2 00 E6 06",
        )
        val frame = protocol.parse(
            BleUuids.SERVICE_WEIGHT_SCALE,
            BleUuids.CHAR_WEIGHT_MEASUREMENT,
            payload,
            ctx,
        )
        assertNotNull(frame)
        assertTrue(frame!!.isFinal)
        assertEquals(75.5, frame.weightKg!!, 0.01)
        assertEquals(2, frame.scaleUserId)
        assertEquals(24.2, frame.bmi!!, 0.05)
        assertEquals(176.6, frame.heightCm!!, 0.1)
        assertEquals(Instant.parse("2026-12-19T08:15:00Z"), frame.timestamp)
    }

    @Test
    fun bluetoothSig_weightMeasurement_imperial() {
        val protocol = BluetoothSigProtocol()
        // flags = 0x01 (imperial), weight = 180.00 lb -> 18000 = 0x4650 LE -> 50 46
        val payload = ByteCodec.fromHex("01 50 46")
        val frame = protocol.parse(
            BleUuids.SERVICE_WEIGHT_SCALE,
            BleUuids.CHAR_WEIGHT_MEASUREMENT,
            payload,
            ctx,
        )
        assertNotNull(frame)
        assertEquals(180.0 * 0.45359237, frame!!.weightKg!!, 0.02)
    }

    @Test
    fun bluetoothSig_bodyComposition_parsesAllSelectedFlags() {
        val protocol = BluetoothSigProtocol()
        // flags = 0x0008 (BMR) | 0x0020 (muscle mass) | 0x0100 (water mass) | 0x0200 (impedance) = 0x0328 LE -> 28 03
        // fat = 21.5% -> 215 = D7 00
        // BMR = 7113 kJ (~1700 kcal) -> C9 1B
        // muscle mass = 35.0 kg -> 7000 = 58 1B
        // water mass = 42.0 kg -> 8400 = D0 20
        // impedance = 512.0 ohm -> 5120 = 00 14
        val payload = ByteCodec.fromHex(
            "28 03 D7 00 C9 1B 58 1B D0 20 00 14",
        )
        val frame = protocol.parse(
            BleUuids.SERVICE_BODY_COMPOSITION,
            BleUuids.CHAR_BODY_COMPOSITION_MEASUREMENT,
            payload,
            ctx,
        )
        assertNotNull(frame)
        assertEquals(21.5, frame!!.bodyFatPercent!!, 0.01)
        assertEquals(1700.0, frame.bmrKcalPerDay!!, 1.0)
        assertEquals(35.0, frame.muscleMassKg!!, 0.01)
        assertEquals(42.0, frame.bodyWaterMassKg!!, 0.01)
        assertEquals(512.0, frame.impedanceOhm!!, 0.1)
    }

    @Test
    fun medisana78b2_weightAndBodyCompAndInitCommand() {
        val protocol = Medisana78b2Protocol()
        val initCmds = protocol.buildInitCommands(ctx)
        assertEquals(1, initCmds.size)
        assertEquals(0x02, initCmds[0].payload[0].toInt() and 0xFF)
        assertEquals(5, initCmds[0].payload.size)

        // 0x8A21 weight: 82.40 kg -> 8240 = 0x2030 LE -> 30 20, timestamp 2026-12-19T14:00:00Z, person = 3
        val tsBytes = ByteCodec.putU32Le(fixedNow.epochSecond)
        val weightPayload = byteArrayOf(0x00, 0x30, 0x20, 0x00, 0x00) + tsBytes + byteArrayOf(0, 0, 0, 0, 3)
        val wFrame = protocol.parse(BleUuids.SERVICE_MEDISANA_78B2, BleUuids.CHAR_MEDISANA_WEIGHT, weightPayload, ctx)
        assertNotNull(wFrame)
        assertEquals(82.40, wFrame!!.weightKg!!, 0.01)
        assertEquals(3, wFrame.scaleUserId)

        // 0x8A22 body: person=3, kcal=1750 (0x06D6), fat=22.4% (0xF0E0 masked), water=54.2% (0xF21E), muscle=40.1% (0xF191), bone=3.1kg (0xF01F)
        val bodyPayload = byteArrayOf(0x00) + tsBytes + byteArrayOf(
            3,
            0xD6.toByte(), 0x06,
            0xE0.toByte(), 0xF0.toByte(),
            0x1E, 0xF2.toByte(),
            0x91.toByte(), 0xF1.toByte(),
            0x1F, 0xF0.toByte(),
        )
        val bFrame = protocol.parse(BleUuids.SERVICE_MEDISANA_78B2, BleUuids.CHAR_MEDISANA_BODY, bodyPayload, ctx)
        assertNotNull(bFrame)
        assertEquals(1750.0, bFrame!!.bmrKcalPerDay!!, 0.1)
        assertEquals(22.4, bFrame.bodyFatPercent!!, 0.01)
        assertEquals(54.2, bFrame.bodyWaterPercent!!, 0.01)
        assertEquals(40.1, bFrame.musclePercent!!, 0.01)
        assertEquals(3.1, bFrame.boneMassKg!!, 0.01)
    }

    @Test
    fun vendorProtocols_chipseaYunmaiLefu() {
        // Chipsea-BLE 0xFFF1: 0xA0 idle/zero beacon should NOT produce a reading
        val chipsea = ChipseaFff0Protocol()
        val idleBeacon = ByteCodec.fromHex("CA A0 F3 01 04 00 00 00 00 00 00 00 00 00 00 00 00 00 00 9C")
        assertNull(chipsea.parse(BleUuids.SERVICE_CHIPSEA_FFF0, BleUuids.CHAR_CHIPSEA_RX_FFF1, idleBeacon, ctx))

        // Chipsea-BLE Conair/WW 0xA0 F3 live weight (88.95 kg = 196.1 lb)
        val a0Live = ByteCodec.fromHex("CA A0 F3 01 04 22 BF 00 00 00 00 00 00 00 00 00 00 00 00 01")
        val a0LiveFrame = chipsea.parse(BleUuids.SERVICE_CHIPSEA_FFF0, BleUuids.CHAR_CHIPSEA_RX_FFF1, a0Live, ctx)
        assertNotNull(a0LiveFrame)
        assertFalse(a0LiveFrame!!.isFinal)
        assertEquals(88.95, a0LiveFrame.weightKg!!, 0.01)

        // Chipsea-BLE Conair/WW 0xA0 F4 final part 1/2 + part 2/2 (merged & deduplicated!)
        val a0Part1 = ByteCodec.fromHex("CA A0 F4 01 05 22 BF 01 4A 01 EA 01 79 00 00 00 00 00 4C 93")
        val a0Part2 = ByteCodec.fromHex("CA A0 F4 01 85 01 53 00 00 00 00 00 00 00 00 00 00 00 00 48")
        val p1 = chipsea.parse(BleUuids.SERVICE_CHIPSEA_FFF0, BleUuids.CHAR_CHIPSEA_RX_FFF1, a0Part1, ctx)!!
        val p2 = chipsea.parse(BleUuids.SERVICE_CHIPSEA_FFF0, BleUuids.CHAR_CHIPSEA_RX_FFF1, a0Part2, ctx)!!
        assertTrue(p1.isFinal)
        assertEquals(88.95, p1.weightKg!!, 0.01)
        assertEquals(33.0, p1.bodyFatPercent!!, 0.01)
        assertEquals(49.0, p1.bodyWaterPercent!!, 0.01)
        assertEquals(37.7, p1.musclePercent!!, 0.01)
        assertEquals(7.6 * 0.45359237, p1.boneMassKg!!, 0.02)
        assertEquals(33.9, p2.bmi!!, 0.01)

        val a0Assembler = ScaleMeasurementAssembler(zoneIdProvider = { ZoneOffset.UTC })
        val firstSave = a0Assembler.ingest(p1, "Chipsea-BLE", "E8:CB:ED:AE:B8:BC", receivedAtMillis = 1_000L)
        val mergedSave = a0Assembler.ingest(p2, "Chipsea-BLE", "E8:CB:ED:AE:B8:BC", receivedAtMillis = 1_250L)
        assertNotNull(firstSave)
        assertNotNull(mergedSave)
        assertEquals(firstSave!!.clientKey, mergedSave!!.clientKey)
        assertEquals(33.9, mergedSave.bmi!!, 0.01)
        // Repeated broadcast frames add no new metrics -> ignored (no duplicates!)
        assertNull(a0Assembler.ingest(p1, "Chipsea-BLE", "E8:CB:ED:AE:B8:BC", receivedAtMillis = 1_550L))
        assertNull(a0Assembler.ingest(p2, "Chipsea-BLE", "E8:CB:ED:AE:B8:BC", receivedAtMillis = 1_850L))

        // Bad XOR checksum on 0xA0 rejected
        val badA0 = a0Part1.copyOf().also { it[19] = (it[19].toInt() xor 0xFF).toByte() }
        assertNull(chipsea.parse(BleUuids.SERVICE_CHIPSEA_FFF0, BleUuids.CHAR_CHIPSEA_RX_FFF1, badA0, ctx))

        // Chipsea-BLE v1.0 user sync command built on connect for 0xFFF2
        val initCmds = chipsea.buildInitCommands(ctx.copy(heightCm = 163.0, ageYears = 42, isMale = false, preferredUserSlot = 1))
        assertEquals(1, initCmds.size)
        assertEquals(BleUuids.CHAR_CHIPSEA_TX_FFF2, initCmds[0].characteristicUuid)
        assertTrue(initCmds[0].preferNoResponse)
        val sync = initCmds[0].payload
        assertEquals(20, sync.size)
        assertEquals(0xCA, ByteCodec.u8(sync, 0))
        assertEquals(0x10, ByteCodec.u8(sync, 1))
        assertEquals(163, ByteCodec.u8(sync, 16))
        assertEquals(ByteCodec.xorChecksum(sync, 1, 17), ByteCodec.u8(sync, 17))

        // Chipsea-BLE 0x10 locked body composition frame on 0xFFF1
        // property = 0x01 (locked, 1 decimal, kg), weight = 75.5 kg (755 = 0x02F3)
        // fat = 21.5% (215 = 0x00D7), water = 54.0% (540 = 0x021C), muscle = 40.2% (402 = 0x0192),
        // BMR = 1600 kcal (0x0640), visceral = 7.0 (70 = 0x0046), bone = 2.9 kg (29 = 0x1D)
        val v10Locked = ByteCodec.fromHex(
            "CA 10 0E 01 01 02 F3 00 D7 02 1C 01 92 06 40 00 46 1D 00 00",
        )
        val c10 = chipsea.parse(BleUuids.SERVICE_CHIPSEA_FFF0, BleUuids.CHAR_CHIPSEA_RX_FFF1, v10Locked, ctx)
        assertNotNull(c10)
        assertTrue(c10!!.isFinal)
        assertEquals(75.5, c10.weightKg!!, 0.01)
        assertEquals(21.5, c10.bodyFatPercent!!, 0.01)
        assertEquals(54.0, c10.bodyWaterPercent!!, 0.01)
        assertEquals(40.2, c10.musclePercent!!, 0.01)
        assertEquals(1600.0, c10.bmrKcalPerDay!!, 0.1)
        assertEquals(2.9, c10.boneMassKg!!, 0.01)

        // Chipsea-BLE 0x11 simple unlocked weight in lb with 2 decimals (0b10_10_0 = 0x14, 150.25 lb = 15025 = 0x3AB1)
        val v11Live = ByteCodec.fromHex("CA 11 08 00 00 3A B1 00 00 00 00 14")
        val c11 = chipsea.parse(BleUuids.SERVICE_CHIPSEA_FFF0, BleUuids.CHAR_CHIPSEA_RX_FFF1, v11Live, ctx)
        assertNotNull(c11)
        assertFalse(c11!!.isFinal)
        assertEquals(150.25 * 0.45359237, c11.weightKg!!, 0.02)

        // Chipsea legacy 0xFFF4: 75.0 kg (7500 = 0x1D4C LE -> 4C 1D), impedance 500.0 ohm (5000 = 88 13)
        val cFrame = chipsea.parse(
            BleUuids.SERVICE_CHIPSEA_FFF0,
            BleUuids.CHAR_CHIPSEA_NOTIFY,
            ByteCodec.fromHex("CF 00 00 4C 1D 88 13"),
            ctx,
        )
        assertNotNull(cFrame)
        assertEquals(75.0, cFrame!!.weightKg!!, 0.01)
        assertEquals(500.0, cFrame.impedanceOhm!!, 0.1)

        // Yunmai 0xFFE0: opcode 0x02 final weighing (20 bytes)
        val yunmai = YunmaiFfe0Protocol()
        val yBody = byteArrayOf(
            0x0D, 0x01, 20, 0x02, 0x00,
            0x67, 0x64, 0x00, 0x00, // ts
            0x00, 0x00, 0x00, 0x01, // userId 1
            0x1D, 0x4C,             // 75.00 kg BE
            0x01, 0xF4.toByte(),    // 500 ohm BE
            0x07, 0xD0.toByte(),    // 20.00% fat BE
            0x00,
        )
        yBody[19] = ByteCodec.xorChecksum(yBody, 1, 19).toByte()
        val yFrame = yunmai.parse(BleUuids.SERVICE_YUNMAI_FFE0, BleUuids.CHAR_YUNMAI_NOTIFY, yBody, ctx)
        assertNotNull(yFrame)
        assertTrue(yFrame!!.isFinal)
        assertEquals(75.0, yFrame.weightKg!!, 0.01)
        assertEquals(20.0, yFrame.bodyFatPercent!!, 0.01)

        // Bad checksum rejected
        val badY = yBody.copyOf().also { it[19] = (it[19].toInt() xor 0xFF).toByte() }
        assertNull(yunmai.parse(BleUuids.SERVICE_YUNMAI_FFE0, BleUuids.CHAR_YUNMAI_NOTIFY, badY, ctx))

        // Lefu 0xFFB0: AC 02, 75.0 kg -> 750 = 0x02EE BE -> 02 EE, status 0xCA final
        val lefu = LefuFfb0Protocol()
        val lRaw = byteArrayOf(0xAC.toByte(), 0x02, 0x02, 0xEE.toByte(), 0x00, 0x00, 0xCA.toByte(), 0x00)
        lRaw[7] = ((2..6).sumOf { ByteCodec.u8(lRaw, it) } and 0xFF).toByte()
        val lFrame = lefu.parse(BleUuids.SERVICE_LEFU_FFB0, BleUuids.CHAR_LEFU_NOTIFY, lRaw, ctx)
        assertNotNull(lFrame)
        assertTrue(lFrame!!.isFinal)
        assertEquals(75.0, lFrame.weightKg!!, 0.01)
        assertFalse(
            lefu.parse(
                BleUuids.SERVICE_LEFU_FFB0,
                BleUuids.CHAR_LEFU_NOTIFY,
                byteArrayOf(0xAC.toByte(), 0x02, 0x02, 0xEE.toByte(), 0x00, 0x00, 0xCE.toByte(), ((2 + 0xEE + 0xCE) and 0xFF).toByte()),
                ctx,
            )!!.isFinal,
        )
    }

    @Test
    fun protocolRegistry_matchesUuidsAndNameHeuristics() {
        assertEquals(
            ScaleProtocolType.SIG_WSS_BCS,
            ProtocolRegistry.detectProtocol(listOf(BleUuids.SERVICE_WEIGHT_SCALE)),
        )
        assertEquals(
            ScaleProtocolType.MEDISANA_78B2,
            ProtocolRegistry.detectProtocol(listOf(BleUuids.SERVICE_MEDISANA_78B2)),
        )
        assertTrue(ProtocolRegistry.isLikelyScale("WW910 Body Analysis", emptyList()))
        assertFalse(ProtocolRegistry.isLikelyScale("Headphones", emptyList()))
        assertEquals(
            ScaleProtocolType.QN_SCALE_FFE0,
            ProtocolRegistry.detectProtocol(
                serviceUuids = listOf(BleUuids.SERVICE_YUNMAI_FFE0),
                deviceName = "QN-Scale",
            ),
        )
        assertEquals(
            ScaleProtocolType.QN_SCALE_FFE0,
            ProtocolRegistry.detectProtocol(
                serviceUuids = listOf(BleUuids.SERVICE_YUNMAI_FFE0),
                characteristicUuids = setOf(BleUuids.CHAR_QN_NOTIFY_FFE1, BleUuids.CHAR_QN_WRITE_CONFIG_FFE3),
            ),
        )
        assertEquals(
            ScaleProtocolType.YUNMAI_FFE0,
            ProtocolRegistry.detectProtocol(
                serviceUuids = listOf(BleUuids.SERVICE_YUNMAI_FFE0),
                deviceName = "YUNMAI-SIGNAL",
                characteristicUuids = setOf(BleUuids.CHAR_YUNMAI_NOTIFY, BleUuids.CHAR_YUNMAI_WRITE),
            ),
        )
    }

    @Test
    fun qnScaleFfe0_handshakeConfigAndWeightDecoding() {
        val qn = QnScaleFfe0Protocol()
        qn.reset()
        // Live captured info frame from user's QN-Scale (A4:C1:38:C5:4A:9B)
        val infoFrame = ByteCodec.fromHex("12 0F 15 9B 4A C5 38 C1 A4 38 01 38 00 04 F2")
        assertEquals(0xF2, QnScaleFfe0Protocol.sumChecksum(infoFrame, 0, infoFrame.lastIndex))
        assertNull(qn.parse(BleUuids.SERVICE_YUNMAI_FFE0, BleUuids.CHAR_QN_NOTIFY_FFE1, infoFrame, ctx))

        val replies = qn.buildReplyCommands(
            BleUuids.SERVICE_YUNMAI_FFE0,
            BleUuids.CHAR_QN_NOTIFY_FFE1,
            infoFrame,
            ctx.copy(weightUnit = WeightUnit.KG),
        )
        assertEquals(2, replies.size)
        assertEquals(BleUuids.CHAR_QN_WRITE_CONFIG_FFE3, replies[0].characteristicUuid)
        assertArrayEquals(
            ByteCodec.fromHex("13 09 15 01 10 00 00 00 42"),
            replies[0].payload,
        )
        assertEquals(BleUuids.CHAR_QN_WRITE_TIME_FFE4, replies[1].characteristicUuid)
        assertEquals(5, replies[1].payload.size)
        assertEquals(0x02, ByteCodec.u8(replies[1].payload, 0))

        // Repeated 0x12 info frames must not resend config
        assertTrue(
            qn.buildReplyCommands(BleUuids.SERVICE_YUNMAI_FFE0, BleUuids.CHAR_QN_NOTIFY_FFE1, infoFrame, ctx).isEmpty(),
        )

        // 0x14 ack -> 0x20 time sync on 0xFFE3
        val ack14 = ByteCodec.fromHex("14 04 15 2D")
        val timeAck = qn.buildReplyCommands(BleUuids.SERVICE_YUNMAI_FFE0, BleUuids.CHAR_QN_NOTIFY_FFE1, ack14, ctx)
        assertEquals(1, timeAck.size)
        assertEquals(BleUuids.CHAR_QN_WRITE_CONFIG_FFE3, timeAck[0].characteristicUuid)
        assertEquals(0x20, ByteCodec.u8(timeAck[0].payload, 0))
        assertEquals(8, timeAck[0].payload.size)

        // 0x10 live frame (86.90 kg = 8690 = 0x21F2, stable=0)
        val live10 = ByteCodec.fromHex("10 0B 15 21 F2 00 00 00 00 00 48")
        val liveFrame = qn.parse(BleUuids.SERVICE_YUNMAI_FFE0, BleUuids.CHAR_QN_NOTIFY_FFE1, live10, ctx)
        assertNotNull(liveFrame)
        assertFalse(liveFrame!!.isFinal)
        assertEquals(86.90, liveFrame.weightKg!!, 0.01)
        assertNull(liveFrame.impedanceOhm)

        // 0x10 final frame (86.90 kg, stable=1, r1=520 = 0x0208, r2=0) without height -> weight + impedance only
        val final10 = ByteCodec.fromHex("10 0B 15 21 F2 01 02 08 00 00 53")
        val finalFrame = qn.parse(BleUuids.SERVICE_YUNMAI_FFE0, BleUuids.CHAR_QN_NOTIFY_FFE1, final10, ctx)
        assertNotNull(finalFrame)
        assertTrue(finalFrame!!.isFinal)
        assertEquals(86.90, finalFrame.weightKg!!, 0.01)
        assertEquals(520.0, finalFrame.impedanceOhm!!, 0.1)
        assertNull(finalFrame.bodyFatPercent)

        // Live captured QN-Scale final frame (86.05 kg, r1=516 ohm, r2=504 ohm) with profile -> full body comp
        val liveQnFinal = ByteCodec.fromHex("10 0B 15 21 9D 01 02 04 01 F8 EE")
        assertEquals(0xEE, QnScaleFfe0Protocol.sumChecksum(liveQnFinal, 0, liveQnFinal.lastIndex))
        val withProfile = qn.parse(
            BleUuids.SERVICE_YUNMAI_FFE0,
            BleUuids.CHAR_QN_NOTIFY_FFE1,
            liveQnFinal,
            ctx.copy(heightCm = 162.0, ageYears = 44, isMale = true),
        )!!
        assertTrue(withProfile.isFinal)
        assertEquals(86.05, withProfile.weightKg!!, 0.01)
        assertEquals(516.0, withProfile.impedanceOhm!!, 0.1)
        assertEquals(31.6, withProfile.bodyFatPercent!!, 0.2)
        assertEquals(49.4, withProfile.bodyWaterPercent!!, 0.2)
        assertEquals(44.0, withProfile.musclePercent!!, 0.2)
        assertEquals(2.94, withProfile.boneMassKg!!, 0.1)
        assertEquals(1641.0, withProfile.bmrKcalPerDay!!, 15.0)
        assertEquals(58.89, withProfile.leanBodyMassKg!!, 0.2)
    }

    @Test
    fun assembler_mergesSplitFramesInBothOrders() {
        val assembler = ScaleMeasurementAssembler(zoneIdProvider = { ZoneOffset.UTC })
        val sig = BluetoothSigProtocol()
        val bodyOnly = sig.parse(
            BleUuids.SERVICE_BODY_COMPOSITION,
            BleUuids.CHAR_BODY_COMPOSITION_MEASUREMENT,
            ByteCodec.fromHex("00 00 E6 00"), // 23.0% body fat, no weight
            ctx,
        )!!
        val weightOnly = sig.parse(
            BleUuids.SERVICE_WEIGHT_SCALE,
            BleUuids.CHAR_WEIGHT_MEASUREMENT,
            ByteCodec.fromHex("00 90 3E"), // 16016 * 0.005 = 80.08 kg
            ctx,
        )!!

        // Body arrives first -> buffered
        assertNull(assembler.ingest(bodyOnly, "WW Scale", "AA:BB:CC:DD:EE:FF", receivedAtMillis = 10_000L))
        val merged = assembler.ingest(weightOnly, "WW Scale", "AA:BB:CC:DD:EE:FF", receivedAtMillis = 10_500L)
        assertNotNull(merged)
        assertEquals(80.08, merged!!.weightKg, 0.01)
        assertEquals(23.0, merged.bodyFatPercent!!, 0.01)
    }

    @Test
    fun bodyMetricsCalculator_conversionsFormattingAndEnrichment() {
        val (ft, inch) = BodyMetricsCalculator.cmToFeetInches(182.88)
        assertEquals(6, ft)
        assertEquals(0, inch)

        val (rollFt, rollIn) = BodyMetricsCalculator.cmToFeetInches(182.5) // rounds to 72 in -> 6 ft 0 in
        assertEquals(6, rollFt)
        assertEquals(0, rollIn)

        assertEquals("12 st 0.0 lb", BodyMetricsCalculator.formatWeight(BodyMetricsCalculator.lbToKg(168.0), WeightUnit.ST_LB))
        assertEquals("+2.2 lb", BodyMetricsCalculator.formatDelta(1.0, WeightUnit.LB))
        assertEquals("-1.0 kg", BodyMetricsCalculator.formatDelta(-1.0, WeightUnit.KG))

        val base = io.github.mriganka13.clearweigh.model.ScaleMeasurement(
            clientKey = "k1",
            timestampEpochMillis = fixedNow.toEpochMilli(),
            zoneOffsetSeconds = 0,
            weightKg = 80.0,
            bodyFatPercent = 20.0,
            bodyWaterPercent = 55.0,
        )
        val enriched = BodyMetricsCalculator.enrichMeasurement(base, fallbackHeightCm = 180.0)
        assertEquals(24.69, enriched.bmi!!, 0.05)
        assertEquals(44.0, enriched.bodyWaterMassKg!!, 0.01)
        assertEquals(64.0, enriched.leanBodyMassKg!!, 0.01)
        assertFalse(enriched.heightFromScale)

        val assembler = ScaleMeasurementAssembler(zoneIdProvider = { ZoneOffset.UTC })
        val sigFrame = BluetoothSigProtocol().parse(
            BleUuids.SERVICE_WEIGHT_SCALE,
            BleUuids.CHAR_WEIGHT_MEASUREMENT,
            ByteCodec.fromHex("0E FC 3A EA 07 0C 13 08 0F 00 02 F2 00 E6 06"),
            ctx,
        )!!
        val fromScale = assembler.ingest(sigFrame, "SIG Scale", "11:22:33:44:55:66", receivedAtMillis = 2_000L)!!
        assertTrue(fromScale.heightFromScale)
    }

    @Test
    fun csvExporter_formatsHeadersEscapingAndChronologicalOrder() {
        val newer = io.github.mriganka13.clearweigh.model.ScaleMeasurement(
            clientKey = "k2",
            timestampEpochMillis = fixedNow.toEpochMilli() + 86_400_000L,
            zoneOffsetSeconds = -18_000,
            weightKg = 89.10,
            bodyFatPercent = 33.1,
            bmi = 34.0,
            deviceName = "Chipsea, \"Pro\"",
            protocolType = ScaleProtocolType.CHIPSEA_FFF0,
            syncStatus = io.github.mriganka13.clearweigh.model.SyncStatus.SYNCED,
        )
        val older = io.github.mriganka13.clearweigh.model.ScaleMeasurement(
            clientKey = "k1",
            timestampEpochMillis = fixedNow.toEpochMilli(),
            zoneOffsetSeconds = 0,
            weightKg = 88.95,
            deviceName = "=SUM(A1:A2)",
            source = io.github.mriganka13.clearweigh.model.MeasurementSource.MANUAL,
        )

        val csv = CsvExporter.export(listOf(newer, older))
        val lines = csv.trimEnd('\n').split('\n')
        assertEquals(3, lines.size)
        assertEquals(CsvExporter.HEADER, lines[0])
        // Chronological order: older first
        assertTrue(lines[1].startsWith("2026-12-19T14:00:00Z,88.95,196.10,"))
        assertTrue(lines[1].contains("'=SUM(A1:A2)"))
        assertTrue(lines[2].startsWith("2026-12-20T09:00:00-05:00,89.10,196.43,33.1,"))
        assertTrue(lines[2].contains("\"Chipsea, \"\"Pro\"\"\""))
        assertEquals("clearweigh-export-2026-12-19.csv", CsvExporter.suggestedFileName(fixedNow, ZoneOffset.UTC))
    }
}
