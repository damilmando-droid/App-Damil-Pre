package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import android.Manifest
import android.os.Build
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.notification.LoanReminderReceiver
import com.example.data.notification.LoanReminderScheduler
import com.example.data.preferences.PreferencesHelper
import com.example.ui.theme.EmeraldGreen
import com.example.ui.viewmodel.LoanViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    viewModel: LoanViewModel,
    prefsHelper: PreferencesHelper,
    onResetDatabase: () -> Unit,
    onExportAccountingCsvClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val dateFormat = remember { SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()) }
    val loans by viewModel.loansState.collectAsState()
    val payments by viewModel.paymentsState.collectAsState()

    var isAuthEnabled by remember { mutableStateOf(prefsHelper.isAuthEnabled) }
    var isNotificationsEnabled by remember { mutableStateOf(prefsHelper.isNotificationsEnabled) }
    var notifyOverdueLoans by remember { mutableStateOf(prefsHelper.notifyOverdueLoans) }
    var reminderHour by remember { mutableStateOf(prefsHelper.reminderHour) }
    var companyName by remember { mutableStateOf(prefsHelper.companyName) }
    var companyNit by remember { mutableStateOf(prefsHelper.companyNit) }
    var companyLogoPath by remember { mutableStateOf(prefsHelper.companyLogoPath) }

    var showChangePinDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var showReminderHourDialog by remember { mutableStateOf(false) }
    var pendingManualCheckAfterPermission by remember { mutableStateOf(false) }

    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val scrollState = rememberScrollState()

    val runManualReminderCheck: () -> Unit = {
        val count = LoanReminderScheduler.checkAndNotifyNow(
            context = context,
            loans = loans,
            payments = payments,
            force = true
        )
        feedbackMessage = if (count > 0) {
            "Se enviaron $count alerta(s) de cobros próximos o vencidos."
        } else {
            "Todo está al día. No tienes cobros próximos ni vencidos por notificar."
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            isNotificationsEnabled = true
            prefsHelper.isNotificationsEnabled = true
            LoanReminderScheduler.syncAllReminders(context, loans, payments)
            if (pendingManualCheckAfterPermission) {
                pendingManualCheckAfterPermission = false
                runManualReminderCheck()
            } else {
                feedbackMessage = "Recordatorios activados correctamente."
            }
        } else {
            pendingManualCheckAfterPermission = false
            isNotificationsEnabled = false
            prefsHelper.isNotificationsEnabled = false
            LoanReminderScheduler.syncAllReminders(context, loans, payments)
            errorMessage = "Se requiere permiso de notificaciones para mostrar alertas de cobros próximos o vencidos."
        }
    }

    // Launcher: Pick Company Logo
    val pickLogoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            try {
                val logoFile = File(context.filesDir, "company_logo.png")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(logoFile).use { output ->
                        input.copyTo(output)
                    }
                }
                companyLogoPath = logoFile.absolutePath
                prefsHelper.companyLogoPath = logoFile.absolutePath
                feedbackMessage = "Logo de empresa actualizado correctamente."
            } catch (e: Exception) {
                errorMessage = "Error al guardar el logo: ${e.localizedMessage}"
            }
        }
    }

    // 1. Launcher: Save JSON Backup
    val createJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { os ->
                        val json = viewModel.exportJsonBackup()
                        os.write(json.toByteArray(Charsets.UTF_8))
                    }
                    feedbackMessage = "Respaldo de base de datos guardado correctamente."
                } catch (e: Exception) {
                    errorMessage = "Error al guardar respaldo JSON: ${e.localizedMessage}"
                }
            }
        }
    }

    // 2. Launcher: Restore JSON Backup
    val openJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                try {
                    val content = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                        inputStream.bufferedReader().use { it.readText() }
                    }
                    if (content != null) {
                        val count = viewModel.importJsonBackup(content)
                        feedbackMessage = "Respaldo restaurado con éxito ($count registros procesados)."
                    }
                } catch (e: Exception) {
                    errorMessage = "Error al restaurar respaldo JSON. Verifique el archivo seleccionado."
                }
            }
        }
    }

    // 3. Launcher: Export Excel CSV
    val createExcelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { os ->
                        val csv = viewModel.exportExcelCsv()
                        os.write(csv.toByteArray(Charsets.UTF_8))
                    }
                    feedbackMessage = "Archivo Excel/CSV exportado exitosamente."
                } catch (e: Exception) {
                    errorMessage = "Error al exportar archivo Excel: ${e.localizedMessage}"
                }
            }
        }
    }

    // 4. Launcher: Import Excel CSV
    val openExcelLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                try {
                    val content = context.contentResolver.openInputStream(uri)?.use { inputStream ->
                        inputStream.bufferedReader().use { it.readText() }
                    }
                    if (content != null) {
                        val count = viewModel.importExcelCsv(content)
                        feedbackMessage = "Datos de Excel cargados exitosamente ($count registros procesados)."
                    }
                } catch (e: Exception) {
                    errorMessage = "Error al importar el archivo Excel/CSV."
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Title
        Column {
            Text(
                text = "Ajustes",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            )
            Text(
                text = "Configuración general, empresa, seguridad y respaldos",
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                )
            )
        }

        // Section: Company Info
        SettingsSection(title = "Información de la Empresa / Negocio (Facturas PDF)") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Personaliza los datos opcionales que aparecerán en las facturas y recibos en PDF. Si se dejan en blanco, se usará el nombre por defecto de la app.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )

                OutlinedTextField(
                    value = companyName,
                    onValueChange = {
                        companyName = it
                        prefsHelper.companyName = it
                    },
                    label = { Text("Nombre de la Empresa o Prestamista (Opcional)") },
                    placeholder = { Text("Ej: Inversiones El Trébol") },
                    leadingIcon = { Icon(Icons.Default.Business, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                OutlinedTextField(
                    value = companyNit,
                    onValueChange = {
                        companyNit = it
                        prefsHelper.companyNit = it
                    },
                    label = { Text("NIT / Identificación Fiscal (Opcional)") },
                    placeholder = { Text("Ej: 900.123.456-1") },
                    leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp)
                )

                // Logo selector row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val logoFile = if (companyLogoPath.isNotBlank()) File(companyLogoPath) else null
                        if (logoFile != null && logoFile.exists()) {
                            val bitmap = remember(companyLogoPath) {
                                try {
                                    android.graphics.BitmapFactory.decodeFile(companyLogoPath)?.asImageBitmap()
                                } catch (e: Exception) {
                                    null
                                }
                            }
                            if (bitmap != null) {
                                Image(
                                    bitmap = bitmap,
                                    contentDescription = "Logo Empresa",
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.AddPhotoAlternate,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Column {
                            Text(
                                text = "Logo (Opcional)",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = if (companyLogoPath.isNotBlank()) "Logo cargado" else "Sin logo",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { pickLogoLauncher.launch("image/*") },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (companyLogoPath.isNotBlank()) "Cambiar" else "Subir Logo", style = MaterialTheme.typography.labelMedium)
                        }

                        if (companyLogoPath.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    try {
                                        val f = File(companyLogoPath)
                                        if (f.exists()) f.delete()
                                    } catch (_: Exception) {}
                                    companyLogoPath = ""
                                    prefsHelper.companyLogoPath = ""
                                    feedbackMessage = "Logo eliminado."
                                }
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Quitar Logo", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        // Section: Notifications & Reminders
        SettingsSection(title = "Notificaciones y Recordatorios") {
            SettingsRow(
                icon = Icons.Default.NotificationsActive,
                title = "Recordatorios de Cobros",
                subtitle = "Alertar sobre pagos próximos, cobros del día y vencimientos",
                action = {
                    Switch(
                        checked = isNotificationsEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !LoanReminderReceiver.canPostNotifications(context)
                                ) {
                                    pendingManualCheckAfterPermission = false
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    isNotificationsEnabled = true
                                    prefsHelper.isNotificationsEnabled = true
                                    LoanReminderScheduler.syncAllReminders(context, loans, payments)
                                }
                            } else {
                                isNotificationsEnabled = false
                                prefsHelper.isNotificationsEnabled = false
                                LoanReminderScheduler.syncAllReminders(context, loans, payments)
                            }
                        },
                        modifier = Modifier.testTag("notifications_enabled_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.primary,
                            checkedTrackColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    )
                }
            )

            if (isNotificationsEnabled) {
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                SettingsRow(
                    icon = Icons.Default.NotificationImportant,
                    title = "Alertar Pagos Vencidos",
                    subtitle = "Incluir notificaciones prioritarias para préstamos en mora",
                    iconColor = MaterialTheme.colorScheme.error,
                    action = {
                        Switch(
                            checked = notifyOverdueLoans,
                            onCheckedChange = { enabled ->
                                notifyOverdueLoans = enabled
                                prefsHelper.notifyOverdueLoans = enabled
                                LoanReminderScheduler.syncAllReminders(context, loans, payments)
                            },
                            modifier = Modifier.testTag("notify_overdue_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.primary,
                                checkedTrackColor = MaterialTheme.colorScheme.primaryContainer
                            )
                        )
                    }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                SettingsRow(
                    icon = Icons.Default.Schedule,
                    title = "Hora de Recordatorios",
                    subtitle = "Revisión diaria programada: ${formatReminderHour(reminderHour)}",
                    modifier = Modifier.testTag("reminder_hour_row"),
                    onClick = { showReminderHourDialog = true }
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                SettingsRow(
                    icon = Icons.Default.Notifications,
                    title = "Revisar Cobros y Notificar Ahora",
                    subtitle = "Verifica cobros próximos o vencidos y envía alertas inmediatas",
                    iconColor = EmeraldGreen,
                    modifier = Modifier.testTag("check_reminders_now_button"),
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                            !LoanReminderReceiver.canPostNotifications(context)
                        ) {
                            pendingManualCheckAfterPermission = true
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            runManualReminderCheck()
                        }
                    }
                )
            }
        }

        // Section: Security
        SettingsSection(title = "Seguridad") {
            SettingsRow(
                icon = Icons.Default.Security,
                title = "Bloqueo por PIN",
                subtitle = "Solicitar PIN al iniciar la aplicación",
                action = {
                    Switch(
                        checked = isAuthEnabled,
                        onCheckedChange = {
                            isAuthEnabled = it
                            prefsHelper.isAuthEnabled = it
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.primary,
                            checkedTrackColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    )
                }
            )

            if (isAuthEnabled) {
                Divider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                SettingsRow(
                    icon = Icons.Default.Pin,
                    title = "Cambiar Código PIN",
                    subtitle = "PIN actual: ${prefsHelper.pinCode}",
                    onClick = { showChangePinDialog = true }
                )
            }
        }

        // Section: Data Control
        SettingsSection(title = "Gestión de Datos y Respaldos") {
            // 1. Crear Respaldo JSON
            SettingsRow(
                icon = Icons.Default.Backup,
                title = "Crear Respaldo de Base de Datos",
                subtitle = "Guardar copia de seguridad en archivo JSON",
                onClick = {
                    val fileName = "DamilPre_Respaldo_${dateFormat.format(Date())}.json"
                    createJsonLauncher.launch(fileName)
                }
            )

            Divider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

            // 2. Restaurar Respaldo JSON
            SettingsRow(
                icon = Icons.Default.Restore,
                title = "Cargar Respaldo de Base de Datos",
                subtitle = "Restaurar clientes, préstamos y pagos desde un respaldo JSON",
                onClick = {
                    openJsonLauncher.launch("*/*")
                }
            )

            Divider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

            // 3. Exportar Historial Contable (CSV)
            SettingsRow(
                icon = Icons.Default.FileDownload,
                title = "Exportar Historial Contable (CSV)",
                subtitle = "Exporta préstamos, clientes, saldos y cobros para contabilidad externa",
                iconColor = EmeraldGreen,
                modifier = Modifier.testTag("settings_export_accounting_csv_row"),
                onClick = onExportAccountingCsvClick
            )

            Divider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

            // 4. Exportar Excel (Respaldo)
            SettingsRow(
                icon = Icons.Default.TableChart,
                title = "Crear Archivo Excel (Respaldo)",
                subtitle = "Exportar respaldo compatible con importación en Excel/CSV",
                iconColor = EmeraldGreen,
                onClick = {
                    val fileName = "DamilPre_Reporte_${dateFormat.format(Date())}.csv"
                    createExcelLauncher.launch(fileName)
                }
            )

            Divider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

            // 4. Importar Excel
            SettingsRow(
                icon = Icons.Default.FileUpload,
                title = "Cargar Datos desde Excel",
                subtitle = "Importar cartera de clientes y préstamos desde un archivo CSV/Excel",
                iconColor = EmeraldGreen,
                onClick = {
                    openExcelLauncher.launch("*/*")
                }
            )

            Divider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

            // 5. Restablecer Base de datos
            SettingsRow(
                icon = Icons.Default.DeleteForever,
                title = "Restablecer Base de Datos",
                subtitle = "Eliminar de forma irreversible toda la información",
                iconColor = MaterialTheme.colorScheme.error,
                onClick = { showResetDialog = true }
            )
        }

        // Section: Info
        SettingsSection(title = "Acerca de") {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = "Local", tint = MaterialTheme.colorScheme.primary)
                        }
                        Column {
                            Text(
                                text = "Damil Pre",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "Versión 1.0.0 • 100% Offline",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    }
                    Text(
                        text = "Esta aplicación almacena de forma local y cifrada toda la información de clientes, cobros e intereses utilizando una base de datos SQLite integrada (Room). Tus datos financieros nunca salen de este dispositivo móvil garantizando absoluta privacidad.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        lineHeight = 20.sp
                    )
                }
            }
        }
    }

    // --- DIALOGS ---

    // 1. Feedback Dialog (Success)
    feedbackMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { feedbackMessage = null },
            icon = { Icon(Icons.Default.CheckCircle, contentDescription = "Éxito", tint = EmeraldGreen) },
            title = { Text("Operación Completada") },
            text = { Text(msg) },
            confirmButton = {
                Button(onClick = { feedbackMessage = null }) {
                    Text("Aceptar")
                }
            }
        )
    }

    // 2. Error Message Dialog
    errorMessage?.let { err ->
        AlertDialog(
            onDismissRequest = { errorMessage = null },
            icon = { Icon(Icons.Default.Error, contentDescription = "Error", tint = MaterialTheme.colorScheme.error) },
            title = { Text("Atención") },
            text = { Text(err) },
            confirmButton = {
                Button(onClick = { errorMessage = null }) {
                    Text("Entendido")
                }
            }
        )
    }

    // 3. Change PIN Dialog
    if (showChangePinDialog) {
        var oldPin by remember { mutableStateOf("") }
        var newPin by remember { mutableStateOf("") }
        var confirmPin by remember { mutableStateOf("") }
        var pinError by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { showChangePinDialog = false },
            title = { Text("Cambiar Código PIN", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedTextField(
                        value = oldPin,
                        onValueChange = { oldPin = it },
                        label = { Text("PIN Anterior *") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )

                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { newPin = it },
                        label = { Text("Nuevo PIN (4 dígitos) *") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )

                    OutlinedTextField(
                        value = confirmPin,
                        onValueChange = { confirmPin = it },
                        label = { Text("Confirmar Nuevo PIN *") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )

                    pinError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (oldPin != prefsHelper.pinCode) {
                            pinError = "El PIN anterior no coincide."
                        } else if (newPin.length != 4 || !newPin.all { it.isDigit() }) {
                            pinError = "El nuevo PIN debe ser exactamente de 4 dígitos."
                        } else if (newPin != confirmPin) {
                            pinError = "La confirmación no coincide con el nuevo PIN."
                        } else {
                            prefsHelper.pinCode = newPin
                            showChangePinDialog = false
                        }
                    }
                ) {
                    Text("Cambiar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showChangePinDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // 4. Wipe Database Confirmation Dialog
    if (showResetDialog) {
        var verifyText by remember { mutableStateOf("") }
        val confirmationTarget = "ELIMINAR"

        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = "Alerta", tint = MaterialTheme.colorScheme.error) },
            title = { Text("¿Eliminar Base de Datos?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Esta acción borrará de forma definitiva toda la información (Clientes, Préstamos, Abonos de Interés y Capital) y volverá el aplicativo a su estado inicial.")
                    Text("Escribe la palabra '$confirmationTarget' para confirmar:")
                    OutlinedTextField(
                        value = verifyText,
                        onValueChange = { verifyText = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(confirmationTarget) },
                        shape = RoundedCornerShape(8.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (verifyText.uppercase() == confirmationTarget) {
                            onResetDatabase()
                            showResetDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    enabled = verifyText.uppercase() == confirmationTarget
                ) {
                    Text("BORRAR TODO")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // 5. Reminder Hour Picker Dialog
    if (showReminderHourDialog) {
        val availableHours = listOf(8, 9, 12, 15, 18)
        AlertDialog(
            onDismissRequest = { showReminderHourDialog = false },
            icon = { Icon(Icons.Default.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Hora de Recordatorios", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Selecciona a qué hora del día deseas recibir las alertas automáticas:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    availableHours.forEach { hour ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    reminderHour = hour
                                    prefsHelper.reminderHour = hour
                                    LoanReminderScheduler.syncAllReminders(context, loans, payments)
                                    showReminderHourDialog = false
                                    feedbackMessage = "Hora de recordatorios actualizada a ${formatReminderHour(hour)}."
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RadioButton(
                                selected = reminderHour == hour,
                                onClick = null
                            )
                            Text(
                                text = formatReminderHour(hour),
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showReminderHourDialog = false }) {
                    Text("Cerrar")
                }
            }
        )
    }
}

private fun formatReminderHour(hour24: Int): String {
    return when {
        hour24 == 0 -> "12:00 AM"
        hour24 < 12 -> "$hour24:00 AM"
        hour24 == 12 -> "12:00 PM"
        else -> "${hour24 - 12}:00 PM"
    }
}

@Composable
fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(16.dp),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
        ) {
            Column(
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    iconColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null
) {
    val clickableModifier = if (onClick != null) Modifier.clickable { onClick() } else Modifier

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(clickableModifier)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(iconColor.copy(alpha = 0.1f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = iconColor,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold)
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
        }

        if (action != null) {
            action()
        } else if (onClick != null) {
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = "Ir",
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
            )
        }
    }
}
