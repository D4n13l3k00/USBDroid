package dev.usbdroid

import dev.usbdroid.usb.Shell
import dev.usbdroid.usb.UsbController
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UsbInspectionTest {
 @get:Rule val temp = TemporaryFolder()
 private val system = "/config/usb_gadget/g1/functions/mass_storage.0/lun.0"
 private val privateLun = "/config/usb_gadget/usbdroid/functions/mass_storage.0/lun.0"
 private val creationFailure = "mkdir: '/config/usb_gadget/usbdroid': Out of memory"
 private inner class Device : Shell {
  var uid = "0"
  var denied = false
  var canCreate = false
  var created = false
  var systemLun = true
  var image = ""
  var unreadable = false
  override fun run(script: String): String = when {
   script == "id -u" -> if(denied) error("su: permission denied") else uid
   script.startsWith("set -e") -> {
    check(canCreate) { creationFailure }
    created = true; ""
   }
   script.startsWith("for base in") -> buildList {
    if(systemLun) add("$system/file")
    if(created) add("$privateLun/file")
   }.joinToString("\n")
   script.startsWith("if [ -f") -> "yes"
   script == "cat '$system/file'" -> if(unreadable) error("cannot read USB backing file") else image
   script == "cat '$privateLun/file'" -> ""
   script.endsWith("/ro'") || script.endsWith("/cdrom'") -> "0"
   script.endsWith("/UDC'") -> "controller0"
   script == "cat '/sys/class/udc/controller0/state'" -> "configured"
   script.startsWith("cat /sys/class/android_usb/") -> "disconnected"
   script == "getprop sys.usb.state" -> "mtp"
   script.startsWith("readlink -f ") -> script.substringAfter("'").substringBefore("'")
   script.startsWith("for p in /sys/block/loop") -> ""
   else -> error("Unexpected command: $script")
  }
 }
 private fun controller(shell: Shell) = UsbController(File(temp.root, "usb-state.json"), shell)

 @Test fun kernelRejectsNewGadgetButExistingLunIsStillUsable() = runBlocking {
  val device = Device()
  val usb = controller(device)
  val status = usb.inspect()
  assertTrue(status.root)
  assertNull(status.error)
  assertEquals(creationFailure, status.configfsError)
  assertEquals(system, status.luns.single().path)
  val image = temp.newFile("disk.img")
  usb.withDetachedImage(image.path) { image.writeText("before") }
  device.image = image.path
  val active = usb.inspect()
  assertEquals(image.path, active.luns.single().file)
  assertEquals("configured", active.cable)
  val result = runCatching { usb.withDetachedImage(image.path) { image.writeText("after") } }
  assertTrue(result.exceptionOrNull() is IllegalArgumentException)
  assertEquals("before", image.readText())
 }

 @Test fun missingLunDoesNotRevokeRootAndExplicitPreparationCanRecover() = runBlocking {
  val device = Device().apply { systemLun = false }
  val usb = controller(device)
  val first = usb.inspect()
  assertTrue(first.root)
  assertTrue(first.luns.isEmpty())
  assertEquals(creationFailure, first.configfsError)
  device.canCreate = true
  assertTrue(usb.inspect().luns.isEmpty())
  val ready = usb.prepareConfigfs()
  assertEquals(privateLun, ready.luns.single().path)
  assertNull(ready.configfsError)
  assertEquals(ready, usb.changes.replayCache.last())
 }

 @Test fun unreadableLunDoesNotLookLikeRootDenialOrAnIdleImage() = runBlocking {
  val device = Device().apply { unreadable = true; canCreate = true }
  val usb = controller(device)
  val status = usb.inspect()
  assertTrue(status.root)
  assertTrue(status.error.orEmpty().contains("cannot read USB backing file"))
  val result = runCatching { usb.withDetachedImage("/disk.img") { fail("Unreadable LUN must block edits") } }
  assertTrue(result.exceptionOrNull() is IllegalStateException)
  assertEquals(status.error, result.exceptionOrNull()?.message)
 }

 @Test fun actualRootDenialDoesNotAttemptUsbSetup() = runBlocking {
  val device = Device().apply { canCreate = true; denied = true }
  val usb = controller(device)
  val denied = usb.inspect()
  assertFalse(denied.root)
  assertEquals("su: permission denied", denied.error)
  device.denied = false; device.uid = "10565"
  assertFalse(usb.prepareConfigfs().root)
  assertFalse(device.created)
  device.uid = "0"
  assertEquals(privateLun, usb.inspect().luns.single().path)
 }
}
