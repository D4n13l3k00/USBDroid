package dev.usbdroid.usb

internal const val TRAFFIC_WINDOW_MS = 30_000L
internal const val TRAFFIC_INTERVAL_MS = 500L

// Both sources count from the host's perspective, for the lifetime of the USB worker.
internal data class UsbCounters(val pid: Long, val read: Long, val written: Long)
internal data class UsbRate(val at: Long, val read: Long, val written: Long)
internal data class UsbTraffic(val totals: UsbCounters, val rate: UsbRate?, val history: List<UsbRate>)

internal class UsbTrafficMeter {
 private var previous: UsbCounters? = null
 private var lastTime = 0L
 private var history = emptyList<UsbRate>()

 fun sample(now: Long, counters: UsbCounters): UsbTraffic {
  val old = previous
  val elapsed = now - lastTime
  previous = counters
  lastTime = now
  if(old == null || old.pid != counters.pid || counters.read < old.read || counters.written < old.written) {
   history = emptyList()
   return UsbTraffic(counters, null, history)
  }
  val cutoff = now - TRAFFIC_WINDOW_MS
  if(history.isNotEmpty() && history.first().at <= cutoff) history = history.dropWhile { it.at <= cutoff }
  // Bytes accumulated while the screen was asleep belong in totals, not in a live speed spike.
  if(elapsed !in 1..4 * TRAFFIC_INTERVAL_MS) return UsbTraffic(counters, null, history)
  fun perSecond(bytes: Long) = (bytes * 1000.0 / elapsed).toLong()
  val rate = UsbRate(now, perSecond(counters.read - old.read), perSecond(counters.written - old.written))
  if(rate.read > 0 || rate.written > 0) history = history + rate
  return UsbTraffic(counters, rate, history)
 }
}
