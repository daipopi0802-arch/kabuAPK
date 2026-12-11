package com.kabu.stocktracker.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kabu.stocktracker.alerts.AlertNotificationHelper
import com.kabu.stocktracker.alerts.PriceAlertWorker
import com.kabu.stocktracker.data.local.PortfolioBackupManager
import com.kabu.stocktracker.data.model.ApiProvider
import com.kabu.stocktracker.data.model.AppSettings
import com.kabu.stocktracker.data.model.ColorConvention
import com.kabu.stocktracker.data.model.PriceAlert

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    alerts: List<PriceAlert>,
    backupMessage: String?,
    onSaveApiSettings: (ApiProvider, String) -> Unit,
    onSelectColorConvention: (ColorConvention) -> Unit,
    onSelectAutoRefreshSeconds: (Int) -> Unit,
    onToggleBackgroundAlerts: (Boolean) -> Unit,
    onToggleAlertItem: (String, Boolean) -> Unit,
    onDeleteAlertItem: (String) -> Unit,
    onExportJson: () -> String?,
    onExportCsv: () -> String?,
    onImportJson: (String) -> Unit,
    onImportCsv: (String, Boolean) -> Unit,
    onClearBackupMessage: () -> Unit,
) {
    val context = LocalContext.current

    var selectedProvider by remember(settings.apiProvider) { mutableStateOf(settings.apiProvider) }
    var apiKeyText by remember(settings.alphaVantageApiKey) { mutableStateOf(settings.alphaVantageApiKey) }
    var savedBanner by remember { mutableStateOf(false) }
    var replaceCsvOnImport by remember { mutableStateOf(false) }
    var alertCheckBanner by remember { mutableStateOf<String?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val content = onExportJson()
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        val content = onExportCsv()
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    // BOM付きUTF-8でExcelでも文字化けしにくい形式で保存
                    out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()?.let { bytes ->
                onImportJson(PortfolioBackupManager.decodeBytesAutoCharset(bytes))
            }
        }
    }

    val importCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            }.getOrNull()?.let { bytes ->
                onImportCsv(PortfolioBackupManager.decodeBytesAutoCharset(bytes), replaceCsvOnImport)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("設定・アラート・連携", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Data Provider Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "株価データ取得元 (外部API)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedProvider == ApiProvider.YAHOO_FINANCE,
                            onClick = {
                                selectedProvider = ApiProvider.YAHOO_FINANCE
                                savedBanner = false
                            },
                        )
                        Column {
                            Text("Yahoo Finance (推奨・APIキー不要)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "東証(.T)・米国株・日経平均・為替・配当履歴に対応",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedProvider == ApiProvider.ALPHA_VANTAGE,
                            onClick = {
                                selectedProvider = ApiProvider.ALPHA_VANTAGE
                                savedBanner = false
                            },
                        )
                        Column {
                            Text("Alpha Vantage (APIキー指定)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "個別株の日足・検索に公式APIキーを使用",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (selectedProvider == ApiProvider.ALPHA_VANTAGE) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = apiKeyText,
                            onValueChange = {
                                apiKeyText = it
                                savedBanner = false
                            },
                            label = { Text("Alpha Vantage API Key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            onSaveApiSettings(selectedProvider, apiKeyText)
                            savedBanner = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("API設定を保存して再取得")
                    }

                    if (savedBanner) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "設定を保存し、株価の更新を開始しました。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            // Auto-refresh & Color Convention Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "自動更新・チャート配色",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "アプリ起動中の自動更新間隔",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0 to "OFF", 30 to "30秒", 60 to "60秒", 300 to "5分").forEach { (sec, label) ->
                            FilterChip(
                                selected = settings.autoRefreshSeconds == sec,
                                onClick = { onSelectAutoRefreshSeconds(sec) },
                                label = { Text(label) },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "騰落・ローソク足の配色",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = settings.colorConvention == ColorConvention.JAPAN_RED_UP,
                            onClick = { onSelectColorConvention(ColorConvention.JAPAN_RED_UP) },
                        )
                        Text("日本式 (上昇=赤 / 下落=緑)", style = MaterialTheme.typography.bodyMedium)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = settings.colorConvention == ColorConvention.US_GREEN_UP,
                            onClick = { onSelectColorConvention(ColorConvention.US_GREEN_UP) },
                        )
                        Text("米国式 (上昇=緑 / 下落=赤)", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            // Background Price Alerts Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "バックグラウンド株価アラート (${alerts.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "WorkManagerで15分ごとに自動監視・通知",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.backgroundAlertsEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !AlertNotificationHelper.hasNotificationPermission(context)
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                                onToggleBackgroundAlerts(enabled)
                                PriceAlertWorker.schedulePeriodic(context, enabled)
                            },
                        )
                    }

                    if (alerts.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        alerts.forEach { alert ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${alert.symbol} · ${alert.conditionType.label}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "しきい値: ${alert.threshold}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = alert.enabled,
                                    onCheckedChange = { onToggleAlertItem(alert.id, it) },
                                )
                                IconButton(onClick = { onDeleteAlertItem(alert.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "削除")
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !AlertNotificationHelper.hasNotificationPermission(context)
                            ) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            PriceAlertWorker.runImmediateCheck(context)
                            alertCheckBanner = "バックグラウンドでアラートチェックを開始しました"
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("今すぐアラート条件をチェック")
                    }
                    alertCheckBanner?.let {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            // Backup & Brokerage CSV Import/Export Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "バックアップ & 証券会社CSV連携",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "SBI証券・楽天証券・汎用CSV（UTF-8 / Shift-JIS自動判定）の保有銘柄取り込みと、JSON/CSV書き出しに対応しています。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                onClearBackupMessage()
                                exportJsonLauncher.launch("stockpulse_backup.json")
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("JSON書出")
                        }
                        OutlinedButton(
                            onClick = {
                                onClearBackupMessage()
                                importJsonLauncher.launch(arrayOf("application/json", "*/*"))
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("JSON復元")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Switch(
                            checked = replaceCsvOnImport,
                            onCheckedChange = { replaceCsvOnImport = it },
                        )
                        Spacer(modifier = Modifier.padding(start = 8.dp))
                        Text(
                            text = if (replaceCsvOnImport) "CSV取込時に既存ポートフォリオを置換" else "CSV取込時に既存へ追加",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                onClearBackupMessage()
                                importCsvLauncher.launch(arrayOf("text/*", "application/csv", "*/*"))
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("証券CSV取込")
                        }
                        OutlinedButton(
                            onClick = {
                                onClearBackupMessage()
                                exportCsvLauncher.launch("stockpulse_holdings.csv")
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("保有CSV書出")
                        }
                    }

                    backupMessage?.let { msg ->
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = msg,
                                modifier = Modifier.padding(10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            // About & Widget Tip Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "ホーム画面ウィジェット & ご注意",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "• スマホのホーム画面長押し →「ウィジェット」から「株ウォッチ & ポートフォリオ」を配置できます。\n" +
                            "• 本アプリは株価・チャート閲覧およびポートフォリオ管理専用です（売買発注機能はありません）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
