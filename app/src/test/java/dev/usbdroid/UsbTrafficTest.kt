package dev.usbdroid

import dev.usbdroid.usb.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UsbTrafficTest {
 @get:Rule val temp = TemporaryFolder()

 @Test fun cachedReadsAndDelayedWritesUseActualElapsedTime() {
  val meter = UsbTrafficMeter()
  val initial = meter.sample(100, UsbCounters(24, 71680, 21504))
  assertNull(initial.rate)
  assertTrue(initial.history.isEmpty())
  val read = meter.sample(600, UsbCounters(24, 12654592, 21504))
  assertEquals(UsbRate(600, 25165824, 0), read.rate)
  val write = meter.sample(1400, UsbCounters(24, 12654592, 8406016))
  assertEquals(UsbRate(1400, 0, 10480640), write.rate)
  val idle = meter.sample(1900, write.totals)
  assertEquals(UsbRate(1900, 0, 0), idle.rate)
  assertEquals(12654592L, idle.totals.read)
  assertEquals(8406016L, idle.totals.written)
  assertEquals(listOf(read.rate, write.rate), idle.history)
 }

 @Test fun chartExpiresByWallTimeAndDoesNotInventSpeedDuringSuspension() {
  val meter = UsbTrafficMeter()
  meter.sample(0, UsbCounters(27, 0, 0))
  meter.sample(500, UsbCounters(27, 64, 0))
  val second = meter.sample(1000, UsbCounters(27, 64, 512))
  val resumed = meter.sample(30500, UsbCounters(27, 1048576, 8388608))
  assertNull(resumed.rate)
  assertEquals(listOf(second.rate), resumed.history)
  val current = meter.sample(31000, resumed.totals)
  assertTrue(current.history.isEmpty())
  assertEquals(0L, current.rate!!.read)
  assertEquals(8388608L, current.totals.written)
 }

 @Test fun replacementOrCounterRollbackCannotShowPhantomBursts() {
  val meter = UsbTrafficMeter()
  meter.sample(0, UsbCounters(42, 0, 0))
  meter.sample(500, UsbCounters(42, 10, 20))
  val newWorker = meter.sample(1000, UsbCounters(50, 5000000000, 512))
  assertNull(newWorker.rate)
  assertTrue(newWorker.history.isEmpty())
  assertEquals(UsbRate(1500, 10, 6), meter.sample(1500, UsbCounters(50, 5000000005, 515)).rate)
  val rollback = meter.sample(2000, UsbCounters(50, 0, 0))
  assertNull(rollback.rate)
  assertTrue(rollback.history.isEmpty())
  assertNull(meter.sample(2000, UsbCounters(50, 42, 43)).rate)
 }

 @Test fun missingOrCorruptKernelCountersAreNotAnIdleDisk() {
  assertEquals(UsbCounters(42, 0, 0), parseUsbCounters("42 0 0"))
  assertEquals(UsbCounters(42, 4294967296, 1024), parseUsbCounters("42 4294967296 1024"))
  for(line in listOf("", "Permission denied", "42 1 ", "42  0", "42 -1 512", "42 0 1 2", "1 20 30")) {
   assertNull(line, parseUsbCounters(line))
  }
 }

 @Test fun mtpUsesOnlyCompleteCountersFromTheCurrentResponder() = runTest {
  val file = temp.newFile()
  val record = ByteBuffer.allocate(24).order(ByteOrder.nativeOrder()).putLong(41).putLong(4294967297).putLong(50).array()
  file.writeBytes(record)
  assertEquals(UsbCounters(41, 4294967297, 50), mtpCounters(file, 41).firstOrNull())
  assertNull(mtpCounters(file, 42).firstOrNull())
  file.writeBytes(record.copyOf(16))
  assertNull(mtpCounters(file, 41).firstOrNull())
 }
}
