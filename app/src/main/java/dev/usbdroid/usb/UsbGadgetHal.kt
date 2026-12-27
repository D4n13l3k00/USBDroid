package dev.usbdroid.usb

import org.json.JSONObject

/** Stable AIDL IUsbGadget: transaction 1 is setCurrentUsbFunctions(long, callback, long, long). */
internal class UsbGadgetHal(private val io: UsbIo) {
 fun available(): Boolean = io.shell.run("service check $SERVICE").trim() == "Service $SERVICE: found"

 fun captureFunctions(config: String, controllers: JSONObject): Long {
  if(config.isNotBlank()) return functions(config)
  // HAL-only Android builds can leave sys.usb.config empty. Only linked functions
  // on the bound gadget are active; functions/ also contains unused vendor modes.
  val udc = controllers.keys().asSequence().singleOrNull() ?: error("Cannot identify the active USB gadget")
  io.validate(udc)
  val gadget = udc.removeSuffix("/UDC")
  val targets = io.shell.run("""
   set -e
   set -- ${RootShell.quote("$gadget/configs")}/*
   if [ "${'$'}#" -ne 1 ] || [ ! -d "${'$'}1" ]; then echo 'Cannot identify the active USB configuration'; exit 1; fi
   for link in "${'$'}1"/*; do
    if [ -L "${'$'}link" ]; then readlink -f "${'$'}link"; fi
   done
  """.trimIndent())
  check(targets.isNotBlank()) { "No linked USB functions to restore" }
  val directory = "$gadget/functions"
  var mask = 0L
  for(target in targets.lineSequence()) {
   check(target.substringBeforeLast('/') == directory) { "Unexpected USB function target: $target" }
   val instance = target.substringAfterLast('/')
   val name = when(instance) {
    "ffs.mtp", "ffs.ptp", "ffs.adb", "gsi.rndis", "gsi.ncm" -> instance.substringAfter('.')
    else -> instance.substringBefore('.')
   }
   val bit = functionBit(name)
   check(mask and bit == 0L) { "Cannot restore multiple USB instances of $name" }
   mask = mask or bit
  }
  check(io.read(udc) == controllers.getString(udc)) { "USB controller changed while reading its functions" }
  return mask
 }

 fun setFunctions(functions: Long, controllers: JSONObject, released: Boolean) {
  require(functions >= 0)
  val result = io.shell.run("service call $SERVICE 1 i64 $functions null i64 3000 i64 0")
  check(result.trim() == "Result: Parcel(NULL)") { "USB gadget HAL rejected function change: $result" }
  // The HAL tears down FunctionFS synchronously but rebinds it asynchronously.
  val paths = controllers.keys().asSequence().toList()
  paths.forEach(io::validate)
  repeat(50) {
   if(paths.all { path -> io.read(path) == if(released) "" else controllers.getString(path) }) return
   Thread.sleep(100)
  }
  error(if(released) "USB gadget HAL did not release the controller" else "USB gadget HAL did not restore the controller")
 }

 companion object {
  private const val SERVICE = "android.hardware.usb.gadget.IUsbGadget/default"
  fun functions(config: String): Long {
   require(config.isNotBlank()) { "Cannot capture USB HAL functions: empty USB configuration" }
   if(config == "none") return 0
   return config.split(',').fold(0L) { bits, function -> bits or functionBit(function) }
  }
  private fun functionBit(function: String): Long = when(function) {
   "adb" -> 1L
   "accessory" -> 2L
   "mtp" -> 4L
   "midi" -> 8L
   "ptp" -> 16L
   "rndis" -> 32L
   "audio_source" -> 64L
   "uvc" -> 128L
   "ncm" -> 1024L
   else -> error("Cannot safely restore USB HAL function: $function")
  }
 }
}
