package dev.usbdroid.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.usbdroid.R
import dev.usbdroid.app
import dev.usbdroid.usb.TRAFFIC_INTERVAL_MS
import dev.usbdroid.usb.TRAFFIC_WINDOW_MS
import dev.usbdroid.usb.UsbTraffic
import dev.usbdroid.usb.usbTraffic

@Composable internal fun LiveUsbTraffic(mtpPid: Int? = null) {
 val file = LocalContext.current.app.folderUsb.trafficFile
 val stream = remember(mtpPid, file) { usbTraffic(mtpPid, file) }
 val traffic by stream.collectAsStateWithLifecycle(initialValue = null)
 UsbTrafficPanel(traffic)
}

@Composable internal fun UsbTrafficPanel(traffic: UsbTraffic?) {
 val colors = MaterialTheme.colorScheme
 if(traffic == null) {
  Text(stringResource(R.string.usb_access_unavailable), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
  return
 }
 val dark = colors.surface.luminance() < .4f
 val read = if(dark) Color(0xFF67DDA3) else Color(0xFF006C44)
 val write = if(dark) Color(0xFFFFB471) else Color(0xFFA44200)
 Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
  Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
   Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Direction(stringResource(R.string.usb_traffic_read), read, traffic.rate?.read, traffic.totals.read)
    Direction(stringResource(R.string.usb_traffic_write), write, traffic.rate?.written, traffic.totals.written)
   }
   TrafficGraph(traffic, read, write)
  }
 }
}

@Composable private fun RowScope.Direction(title: String, color: Color, speed: Long?, total: Long) {
 val active = speed != null && speed > 0
 val light by animateFloatAsState(if(active) 1f else 0f, tween(if(active) 70 else 450, delayMillis = if(active) 0 else 250), label = "usb-activity")
 val muted = MaterialTheme.colorScheme.onSurfaceVariant
 Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
   Canvas(Modifier.size(16.dp)) {
    drawCircle(color.copy(alpha = light * .22f))
    drawCircle(muted.copy(alpha = .33f), radius = 4.dp.toPx())
    drawCircle(color, radius = 4.dp.toPx(), alpha = light)
   }
   Text(title, style = MaterialTheme.typography.labelLarge)
  }
  Text(if(speed == null) "—" else stringResource(R.string.speed_value, remember(speed) { byteText(speed) }),
   style = MaterialTheme.typography.titleMedium, color = if(active) color else muted)
  Text(stringResource(R.string.usb_traffic_total, remember(total) { byteText(total) }), style = MaterialTheme.typography.bodySmall, color = muted)
 }
}

@Composable private fun TrafficGraph(traffic: UsbTraffic, read: Color, write: Color) {
 val colors = MaterialTheme.colorScheme
 val style = MaterialTheme.typography.labelSmall
 Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
  Text(stringResource(R.string.usb_traffic_window, TRAFFIC_WINDOW_MS / 1000), style = style, color = colors.onSurfaceVariant)
  Canvas(Modifier.weight(1f).height(36.dp)) {
   val mid = size.height / 2
   drawLine(colors.outlineVariant, Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
   val now = traffic.rate?.at ?: return@Canvas
   val peak = traffic.history.maxOfOrNull { maxOf(it.read, it.written) } ?: return@Canvas
   val width = (size.width * TRAFFIC_INTERVAL_MS / TRAFFIC_WINDOW_MS * .7f).coerceIn(1f, 4.dp.toPx())
   val scale = (mid - width / 2) / peak
   for(point in traffic.history) {
    val x = width / 2 + (size.width - width) * (1f - (now - point.at).toFloat() / TRAFFIC_WINDOW_MS)
    val base = Offset(x, mid)
    if(point.read > 0) drawLine(read, base, Offset(x, mid - maxOf(1.dp.toPx(), point.read * scale)), width, StrokeCap.Round)
    if(point.written > 0) drawLine(write, base, Offset(x, mid + maxOf(1.dp.toPx(), point.written * scale)), width, StrokeCap.Round)
   }
  }
  Text(stringResource(R.string.usb_traffic_now), style = style, color = colors.onSurfaceVariant)
 }
}
