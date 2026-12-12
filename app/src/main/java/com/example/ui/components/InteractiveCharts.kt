package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.ChartSpec
import com.example.data.ai.ChartType
import com.example.ui.theme.shiftHue
import kotlin.math.atan2
import kotlin.math.min
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InteractiveChartCard(
  spec: ChartSpec,
  modifier: Modifier = Modifier,
  allowTypeSwitch: Boolean = true,
) {
  var currentType by remember(spec) { mutableStateOf(spec.chartType) }
  var selectedIndex by remember(spec) { mutableIntStateOf(-1) }

  val primary = MaterialTheme.colorScheme.primary
  val palette =
    remember(primary) {
      listOf(
        primary,
        primary.shiftHue(45f),
        primary.shiftHue(110f),
        primary.shiftHue(-65f),
        primary.shiftHue(170f),
        primary.shiftHue(-120f),
      )
    }
  val outlineColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), MaterialTheme.shapes.medium),
    shape = MaterialTheme.shapes.medium,
    color = MaterialTheme.colorScheme.surfaceContainer,
    tonalElevation = 2.dp,
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = spec.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (spec.xLabel.isNotBlank() || spec.yLabel.isNotBlank()) {
            Text(
              text = listOfNotNull(spec.xLabel.ifBlank { null }, spec.yLabel.ifBlank { null }).joinToString(" • "),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Text(
          text = "${spec.points.size} Punkte",
          style = MaterialTheme.typography.labelMedium,
          color = primary,
        )
      }

      if (allowTypeSwitch) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          ChartType.entries.forEach { t ->
            FilterChip(
              selected = currentType == t,
              onClick = { currentType = t },
              label = { Text(t.labelDe, style = MaterialTheme.typography.labelSmall) },
            )
          }
        }
      }

      if (selectedIndex in spec.points.indices) {
        val pt = spec.points[selectedIndex]
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = primary.copy(alpha = 0.15f),
        ) {
          Text(
            text = "${pt.label}: ${formatNumber(pt.value)}",
            style = MaterialTheme.typography.labelMedium,
            color = primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      }

      if (spec.points.isEmpty()) {
        Text(
          text = "Keine Datenpunkte für dieses Diagramm vorhanden.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        val maxVal = (spec.points.maxOfOrNull { it.value } ?: 1.0).coerceAtLeast(0.0001)
        val minVal = (spec.points.minOfOrNull { it.value } ?: 0.0).coerceAtMost(0.0)
        val range = (maxVal - minVal).coerceAtLeast(0.0001)

        when (currentType) {
          ChartType.BAR -> {
            Canvas(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .height(190.dp)
                  .pointerInput(spec.points) {
                    detectTapGestures { offset ->
                      val slot = size.width.toFloat() / spec.points.size
                      val idx = (offset.x / slot).toInt().coerceIn(0, spec.points.lastIndex)
                      selectedIndex = idx
                    }
                  }
            ) {
              val h = size.height
              val w = size.width
              // Grid lines
              for (g in 0..3) {
                val y = h * (g / 3f)
                drawLine(outlineColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
              }
              val slotW = w / spec.points.size
              val barW = (slotW * 0.62f).coerceAtLeast(6f)
              spec.points.forEachIndexed { idx, pt ->
                val norm = ((pt.value - minVal) / range).toFloat().coerceIn(0.04f, 1f)
                val barH = norm * (h - 14f)
                val left = idx * slotW + (slotW - barW) / 2f
                val top = h - barH
                val color = if (idx == selectedIndex) primary else palette[idx % palette.size]
                drawRoundRect(
                  brush = Brush.verticalGradient(listOf(color, color.copy(alpha = 0.6f))),
                  topLeft = Offset(left, top),
                  size = Size(barW, barH),
                  cornerRadius = CornerRadius(6f, 6f),
                )
              }
            }
          }

          ChartType.LINE, ChartType.AREA -> {
            val isArea = currentType == ChartType.AREA
            Canvas(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .height(190.dp)
                  .pointerInput(spec.points) {
                    detectTapGestures { offset ->
                      if (spec.points.size == 1) {
                        selectedIndex = 0
                      } else {
                        val step = size.width.toFloat() / (spec.points.size - 1)
                        val idx = (offset.x / step).roundToInt().coerceIn(0, spec.points.lastIndex)
                        selectedIndex = idx
                      }
                    }
                  }
            ) {
              val h = size.height
              val w = size.width
              for (g in 0..3) {
                val y = h * (g / 3f)
                drawLine(outlineColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
              }
              val pad = 14f
              val coords =
                spec.points.mapIndexed { idx, pt ->
                  val x =
                    if (spec.points.size == 1) w / 2f
                    else pad + idx * ((w - pad * 2) / (spec.points.size - 1))
                  val norm = ((pt.value - minVal) / range).toFloat().coerceIn(0f, 1f)
                  val y = (h - pad) - norm * (h - pad * 2)
                  Offset(x, y)
                }

              if (coords.size >= 2) {
                val linePath = Path().apply {
                  moveTo(coords.first().x, coords.first().y)
                  for (i in 1 until coords.size) {
                    lineTo(coords[i].x, coords[i].y)
                  }
                }
                if (isArea) {
                  val areaPath = Path().apply {
                    addPath(linePath)
                    lineTo(coords.last().x, h)
                    lineTo(coords.first().x, h)
                    close()
                  }
                  drawPath(
                    path = areaPath,
                    brush = Brush.verticalGradient(listOf(primary.copy(alpha = 0.42f), Color.Transparent)),
                  )
                }
                drawPath(
                  path = linePath,
                  color = primary,
                  style = Stroke(width = 5f, cap = StrokeCap.Round),
                )
              }
              coords.forEachIndexed { idx, c ->
                val isSel = idx == selectedIndex
                drawCircle(
                  color = if (isSel) Color.White else primary,
                  radius = if (isSel) 9f else 6f,
                  center = c,
                )
                drawCircle(
                  color = primary,
                  radius = if (isSel) 9f else 6f,
                  center = c,
                  style = Stroke(width = 2.5f),
                )
              }
            }
          }

          ChartType.PIE -> {
            val total = spec.points.sumOf { it.value.coerceAtLeast(0.0) }.coerceAtLeast(0.0001)
            Canvas(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .height(190.dp)
                  .pointerInput(spec.points) {
                    detectTapGestures { offset ->
                      val cx = size.width / 2f
                      val cy = size.height / 2f
                      var angle =
                        Math.toDegrees(atan2((offset.y - cy).toDouble(), (offset.x - cx).toDouble()))
                          .toFloat() + 90f
                      if (angle < 0f) angle += 360f
                      var acc = 0f
                      spec.points.forEachIndexed { idx, pt ->
                        val sweep = ((pt.value.coerceAtLeast(0.0) / total) * 360.0).toFloat()
                        if (angle in acc..(acc + sweep)) {
                          selectedIndex = idx
                          return@detectTapGestures
                        }
                        acc += sweep
                      }
                    }
                  }
            ) {
              val diameter = min(size.width, size.height) * 0.85f
              val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
              var startAngle = -90f
              spec.points.forEachIndexed { idx, pt ->
                val sweep = ((pt.value.coerceAtLeast(0.0) / total) * 360.0).toFloat()
                val color = palette[idx % palette.size]
                drawArc(
                  color = color,
                  startAngle = startAngle,
                  sweepAngle = sweep,
                  useCenter = false,
                  topLeft = topLeft,
                  size = Size(diameter, diameter),
                  style = Stroke(width = if (idx == selectedIndex) 44f else 36f),
                )
                startAngle += sweep
              }
            }
          }
        }

        // Compact scrollable/flow legend
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          spec.points.take(10).forEachIndexed { idx, pt ->
            Row(verticalAlignment = Alignment.CenterVertically) {
              Box(
                modifier =
                  Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(palette[idx % palette.size])
              )
              Spacer(modifier = Modifier.width(5.dp))
              Text(
                text = "${pt.label}: ${formatNumber(pt.value)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    }
  }
}

private fun formatNumber(value: Double): String {
  return if (value % 1.0 == 0.0) value.toLong().toString()
  else String.format(java.util.Locale.GERMANY, "%.2f", value)
}
