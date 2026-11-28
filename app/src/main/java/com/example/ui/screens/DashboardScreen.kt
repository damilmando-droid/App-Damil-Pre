package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.Payment
import com.example.ui.components.DashboardSummaryPanel
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.TealAccent
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    stats: com.example.ui.viewmodel.FinancialStats,
    recentPayments: List<Payment>,
    onPreloadClick: () -> Unit,
    onNavigateToLoans: () -> Unit = {}
) {
    val formatMoney = remember {
        NumberFormat.getCurrencyInstance(Locale("es", "CO")).apply {
            maximumFractionDigits = 0
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Top Welcome Bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Damil Pre",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    )
                    Text(
                        text = "Rendimiento y control de préstamos",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                        )
                    )
                }
            }
        }

        // Control Panel Summary Component (Active Lent Money, Expected Interest, Overdue Clients)
        item {
            DashboardSummaryPanel(
                stats = stats,
                formatMoney = formatMoney,
                onActivePortfolioClick = onNavigateToLoans,
                onOverdueClientsClick = onNavigateToLoans
            )
        }

        // Secondary Financial Metrics Grid (2x2)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatCard(
                        modifier = Modifier.weight(1f),
                        title = "Total Prestado",
                        value = formatMoney.format(stats.totalLent),
                        icon = Icons.Default.Payments,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        iconTint = MaterialTheme.colorScheme.primary
                    )
                    StatCard(
                        modifier = Modifier.weight(1f),
                        title = "Interés Recaudado",
                        value = formatMoney.format(stats.collectedInterests),
                        icon = Icons.Default.TrendingUp,
                        color = EmeraldGreen.copy(alpha = 0.15f),
                        iconTint = EmeraldGreen
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatCard(
                        modifier = Modifier.weight(1f),
                        title = "Capital Cobrado",
                        value = formatMoney.format(stats.recoveredCapital),
                        icon = Icons.Default.PriceCheck,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.secondary
                    )
                    StatCard(
                        modifier = Modifier.weight(1f),
                        title = "Rentabilidad",
                        value = String.format("%.1f%%", stats.yieldPercentage),
                        icon = Icons.Default.Percent,
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        iconTint = MaterialTheme.colorScheme.tertiary
                    )
                }
            }
        }

        // Section: Visual Graphs (LineChart & DonutChart side by side or vertically)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Historial de Recaudos (Últimos 6 meses)",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                    EarningsLineChart(
                        earnings = stats.monthlyEarnings,
                        lineColor = MaterialTheme.colorScheme.primary,
                        gradientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                    )
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        CapitalDonutChart(
                            recovered = stats.recoveredCapital,
                            pending = (stats.totalLent - stats.recoveredCapital).coerceAtLeast(0.0),
                            recoveredColor = EmeraldGreen,
                            pendingColor = MaterialTheme.colorScheme.primary
                        )
                    }
                    
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Amortización de Capital",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        
                        ChartLegendItem(
                            label = "Capital Cobrado",
                            amount = formatMoney.format(stats.recoveredCapital),
                            color = EmeraldGreen
                        )
                        
                        ChartLegendItem(
                            label = "Capital Pendiente",
                            amount = formatMoney.format((stats.totalLent - stats.recoveredCapital).coerceAtLeast(0.0)),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Section: Recent Payments Log
        item {
            Text(
                text = "Recaudos Recientes",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        if (recentPayments.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = "Empty",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                "No se han registrado cobros todavía.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            items(recentPayments.take(5)) { payment ->
                PaymentRow(payment = payment, formatMoney = formatMoney)
            }
        }
    }
}

@Composable
fun StatCard(
    modifier: Modifier = Modifier,
    title: String,
    value: String,
    icon: ImageVector,
    color: Color,
    iconTint: Color
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(color, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun EarningsLineChart(
    earnings: Map<String, Double>,
    lineColor: Color,
    gradientColor: Color
) {
    val data = earnings.values.toList()
    val labels = earnings.keys.toList()
    
    val maxVal = remember(data) { (data.maxOrNull() ?: 0.0).coerceAtLeast(1.0).toFloat() }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .padding(top = 8.dp, bottom = 4.dp)
    ) {
        val width = size.width
        val height = size.height
        val pointCount = data.size
        
        if (pointCount < 2) return@Canvas

        val stepX = width / (pointCount - 1)
        val points = mutableListOf<Offset>()

        // 1. Calculate and map raw points to Canvas coordinates
        for (i in 0 until pointCount) {
            val rawY = data[i].toFloat()
            val x = i * stepX
            val y = height - (rawY / maxVal) * (height - 30f) - 15f
            points.add(Offset(x, y))
        }

        // 2. Draw Horizontal Background Gridlines
        val gridLines = 4
        val gridStep = height / gridLines
        for (i in 0..gridLines) {
            drawLine(
                color = Color.LightGray.copy(alpha = 0.2f),
                start = Offset(0f, i * gridStep),
                end = Offset(width, i * gridStep),
                strokeWidth = 1.dp.toPx()
            )
        }

        // 3. Draw Gradient Fill Area below the line
        val fillPath = Path().apply {
            moveTo(0f, height)
            for (i in 0 until pointCount) {
                lineTo(points[i].x, points[i].y)
            }
            lineTo(width, height)
            close()
        }
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(gradientColor, Color.Transparent)
            )
        )

        // 4. Draw Line Segments (Curved or clean straight lines)
        val strokePath = Path().apply {
            moveTo(points[0].x, points[0].y)
            for (i in 1 until pointCount) {
                // Draw elegant curved lines
                val prevPoint = points[i - 1]
                val currPoint = points[i]
                val conPoint1 = Offset(prevPoint.x + (currPoint.x - prevPoint.x) / 2, prevPoint.y)
                val conPoint2 = Offset(prevPoint.x + (currPoint.x - prevPoint.x) / 2, currPoint.y)
                cubicTo(
                    conPoint1.x, conPoint1.y,
                    conPoint2.x, conPoint2.y,
                    currPoint.x, currPoint.y
                )
            }
        }
        drawPath(
            path = strokePath,
            color = lineColor,
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
        )

        // 5. Draw Glowing dots at points
        points.forEachIndexed { idx, point ->
            // Outer glow glow
            drawCircle(
                color = lineColor.copy(alpha = 0.3f),
                radius = 8.dp.toPx(),
                center = point
            )
            // Inner dot
            drawCircle(
                color = lineColor,
                radius = 4.dp.toPx(),
                center = point
            )
            drawCircle(
                color = Color.White,
                radius = 2.dp.toPx(),
                center = point
            )
        }
    }
    
    // Month Labels Row
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        labels.forEach { label ->
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
fun CapitalDonutChart(
    recovered: Double,
    pending: Double,
    recoveredColor: Color,
    pendingColor: Color
) {
    val total = (recovered + pending).toFloat()
    
    Canvas(modifier = Modifier.fillMaxSize()) {
        val arcSize = size.width.coerceAtMost(size.height) - 30f
        val offset = 15f
        
        if (total == 0f) {
            // Draw a fully empty ring if no financial data exists
            drawArc(
                color = Color.LightGray.copy(alpha = 0.3f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(offset, offset),
                size = Size(arcSize, arcSize),
                style = Stroke(width = 16.dp.toPx())
            )
            return@Canvas
        }

        val sweepRecovered = (recovered.toFloat() / total) * 360f
        val sweepPending = (pending.toFloat() / total) * 360f

        // Draw Pending Segment
        drawArc(
            color = pendingColor,
            startAngle = -90f,
            sweepAngle = sweepPending,
            useCenter = false,
            topLeft = Offset(offset, offset),
            size = Size(arcSize, arcSize),
            style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round)
        )

        // Draw Recovered Segment
        drawArc(
            color = recoveredColor,
            startAngle = -90f + sweepPending,
            sweepAngle = sweepRecovered,
            useCenter = false,
            topLeft = Offset(offset, offset),
            size = Size(arcSize, arcSize),
            style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round)
        )
    }

    // Display Percent in inside center
    val percentage = if (total > 0f) (recovered / total) * 100 else 0.0
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = String.format("%.0f%%", percentage),
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp
            )
        )
        Text(
            text = "Cobrado",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
    }
}

@Composable
fun ChartLegendItem(
    label: String,
    amount: String,
    color: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(color, RoundedCornerShape(3.dp))
        )
        Column {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
            Text(
                text = amount,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
fun PaymentRow(
    payment: Payment,
    formatMoney: NumberFormat
) {
    val dateFormat = remember { SimpleDateFormat("dd MMM, yyyy", Locale("es", "CO")) }
    val isInterest = payment.type == "INTEREST"

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(
                            color = if (isInterest) TealAccent.copy(alpha = 0.15f) else EmeraldGreen.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(8.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isInterest) Icons.Default.Percent else Icons.Default.PriceCheck,
                        contentDescription = "Tipo pago",
                        tint = if (isInterest) TealAccent else EmeraldGreen,
                        modifier = Modifier.size(20.dp)
                    )
                }
                
                Column {
                    Text(
                        text = if (isInterest) "Cobro de Interés" else "Abono a Capital",
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = if (payment.notes.isNotEmpty()) payment.notes else dateFormat.format(payment.date),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
            }

            Text(
                text = "+ ${formatMoney.format(payment.amount)}",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = if (isInterest) TealAccent else EmeraldGreen
                )
            )
        }
    }
}
