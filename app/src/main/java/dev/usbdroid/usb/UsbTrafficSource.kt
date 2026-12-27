package dev.usbdroid.usb

import android.os.SystemClock
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// One read-only root shell per visible session. pidof misses kernel threads on Android.
// A single file-storage worker services all LUNs of one function; never guess between workers.
private val storageScript = """
 worker=
 while read -r -t 10 request; do
  if [ -z "${'$'}worker" ] || [ ! -r "${'$'}worker/io" ]; then
   set -- ${'$'}(grep -lx file-storage /proc/[0-9]*/comm 2>/dev/null)
   [ "${'$'}#" = 1 ] || exit 1
   worker=${'$'}{1%/comm}
  fi
  read -r pid name state parent rest < "${'$'}worker/stat" || exit 1
  [ "${'$'}name" = '(file-storage)' ] && [ "${'$'}parent" = 2 ] || exit 1
  r= w=
  while read -r field value; do
   case "${'$'}field" in
    rchar:) r=${'$'}value ;;
    wchar:) w=${'$'}value ;;
   esac
  done < "${'$'}worker/io" || exit 1
  printf '%s %s %s\n' "${'$'}pid" "${'$'}r" "${'$'}w"
 done
""".trimIndent()

internal fun parseUsbCounters(line: String): UsbCounters? {
 val parts = line.split(' ')
 if(parts.size != 3) return null
 val pid = parts[0].toLongOrNull() ?: return null
 val read = parts[1].toLongOrNull() ?: return null
 val written = parts[2].toLongOrNull() ?: return null
 if(pid <= 1 || read < 0 || written < 0) return null
 return UsbCounters(pid, read, written)
}

private fun storageCounters(): Flow<UsbCounters> = channelFlow {
 val shell = ProcessBuilder("su", "-c", storageScript).redirectErrorStream(true).start()
 val replies = Channel<UsbCounters>()
 // Keep the blocking pipe read separate so cancellation or a stalled su can close the process.
 val reader = launch {
  try {
   shell.inputStream.bufferedReader().use { lines ->
    while(isActive) replies.send(parseUsbCounters(lines.readLine() ?: break) ?: break)
   }
  } catch(e: IOException) { replies.close(e) }
  finally { replies.close() }
 }
 try {
  val requests = shell.outputStream
  while(isActive) {
   requests.write('\n'.code)
   requests.flush()
   val sample = withTimeoutOrNull(3000) { replies.receiveCatching().getOrNull() } ?: break
   send(sample)
   delay(TRAFFIC_INTERVAL_MS)
  }
 } finally {
  reader.cancel()
  shell.destroy()
 }
}

// The chrooted responder publishes {pid, payload read, payload written} as native uint64_t.
internal fun mtpCounters(file: File, pid: Int): Flow<UsbCounters> = flow {
 val data = ByteBuffer.allocate(24).order(ByteOrder.nativeOrder())
 file.inputStream().channel.use { channel ->
  while(true) {
   data.clear()
   if(channel.read(data, 0) != data.capacity() || data.getLong(0) != pid.toLong()) break
   val read = data.getLong(8)
   val written = data.getLong(16)
   if(read < 0 || written < 0) break
   emit(UsbCounters(pid.toLong(), read, written))
   delay(TRAFFIC_INTERVAL_MS)
  }
 }
}

internal fun usbTraffic(mtpPid: Int?, mtpFile: File): Flow<UsbTraffic?> = flow {
 val meter = UsbTrafficMeter()
 val counters = if(mtpPid == null) storageCounters() else mtpCounters(mtpFile, mtpPid)
 var idle = false
 counters.collect {
  val sample = meter.sample(SystemClock.elapsedRealtime(), it)
  val flat = sample.history.isEmpty() && sample.rate != null
  if(!idle || !flat) emit(sample)
  idle = flat
 }
 emit(null)
}.catch { error -> if(error is IOException) emit(null) else throw error }.flowOn(Dispatchers.IO)
