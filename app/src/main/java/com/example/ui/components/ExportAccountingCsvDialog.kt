package com.example.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.Client
import com.example.data.model.LoanWithClient
import com.example.data.model.Payment
import com.example.data.preferences.PreferencesHelper
import com.example.data.util.CsvAccountingExporter
import com.example.ui.theme.EmeraldGreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ExportAccountingCsvDialog(
    clients: List<Client>,
    loans: List<LoanWithClient>,
    payments: List<Payment>,
    prefsHelper: PreferencesHelper,
    onDismiss: () -> Unit,
    onExportFeedback: (isError: Boolean, message: String) -> Unit
) {
    val context = LocalContext.current
    val stampFormat = remember { SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()) }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                val csv = CsvAccountingExporter.buildAccountingCsv(
                    clients = clients,
                    loans = loans,
                    payments = payments,
                    companyName = prefsHelper.companyName,
                    companyNit = prefsHelper.companyNit
                )
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    os.write(csv.toByteArray(Charsets.UTF_8))
                }
                onDismiss()
                onExportFeedback(false, "Historial contable CSV guardado exitosamente.")
            } catch (e: Exception) {
                onExportFeedback(true, "Error al guardar el archivo CSV: ${e.localizedMessage}")
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.TableChart,
                contentDescription = "Exportar CSV",
                tint = EmeraldGreen,
                modifier = Modifier.size(34.dp)
            )
        },
        title = {
            Text(
                text = "Exportar Historial Contable (CSV)",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Genera un archivo CSV compatible con Excel y Google Sheets con el historial completo de préstamos, directorio de clientes, saldos e historial de cobros.",
                    style = MaterialTheme.typography.bodyMedium
                )

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${clients.size}",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text("Clientes", style = MaterialTheme.typography.bodySmall)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${loans.size}",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text("Préstamos", style = MaterialTheme.typography.bodySmall)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${payments.size}",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text("Pagos", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val fileName = "DamilPre_Contabilidad_${stampFormat.format(Date())}.csv"
                        saveCsvLauncher.launch(fileName)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("save_accounting_csv_button"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Guardar Archivo (.csv)")
                }

                OutlinedButton(
                    onClick = {
                        try {
                            CsvAccountingExporter.shareAccountingCsv(
                                context = context,
                                clients = clients,
                                loans = loans,
                                payments = payments
                            )
                            onDismiss()
                        } catch (e: Exception) {
                            onExportFeedback(true, "Error al compartir el CSV: ${e.localizedMessage}")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("share_accounting_csv_button"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Compartir CSV")
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Cancelar")
                }
            }
        }
    )
}
