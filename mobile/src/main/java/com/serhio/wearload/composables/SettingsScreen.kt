package com.serhio.wearload.composables

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.SendToMobile
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.IntegrationInstructions
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Monitor
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SendToMobile
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Color.Companion.Magenta
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.serhio.wearload.AppRepository
import com.serhio.wearload.BuildConfig
import com.serhio.wearload.CompanionCheckStatus
import com.serhio.wearload.R
import com.serhio.wearload.SaveApkButton
import com.serhio.wearload.WearableConnector
import com.serhio.wearload.rememberWearUpdateState
import com.serhio.wearload.util.FontSizeManager
import com.serhio.wearload.util.SettingsManager


fun openUrlPrefer4PDA(context: Context, url: String) {
    val pm = context.packageManager
    val preferredPkgs = listOf(
        "ru.fourpda.client",
        "org.softeg.slartus.forpdaplus",
        "ru.forpdateam.forpda"
    )

    val uri = url.toUri()
    val genericViewIntent = Intent(Intent.ACTION_VIEW, uri)

    // Собираем list Intent-ов, привязанных к предпочитаемым пакетам, которые реально установлены
    val installedPreferredIntents = preferredPkgs.mapNotNull { pkg ->
        Intent(Intent.ACTION_VIEW, uri).setPackage(pkg).takeIf { intent ->
            intent.resolveActivity(pm) != null
        }
    }

    try {
        when {
            // 1) Один установленный предпочитаемый клиент — просто откроем им
            installedPreferredIntents.size == 1 -> {
                val intent = installedPreferredIntents[0].apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }

            // 2) Несколько предпочитаемых клиентов — покажем chooser с ними (EXTRA_INITIAL_INTENTS)
            installedPreferredIntents.size > 1 -> {
                val first = installedPreferredIntents.first()
                val rest = installedPreferredIntents.drop(1).toTypedArray()
                val chooser = Intent.createChooser(first, context.getString(R.string.open_in_4pda_client))
                chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, rest)
                chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(chooser)
            }

            // 3) Ни одного предпочитаемого клиента нет — показываем браузер/chooser
            else -> {
                val candidates = pm.queryIntentActivities(genericViewIntent, PackageManager.MATCH_DEFAULT_ONLY)
                if (candidates.isEmpty()) {
                    // совсем ни одного handler'а — пытаемся открыть прямо (поймаем исключение)
                    genericViewIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(genericViewIntent)
                } else if (candidates.size == 1) {
                    // Только один браузер — откроем прямо
                    genericViewIntent.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    context.startActivity(genericViewIntent)
                } else {
                    // Несколько браузеров — составим явный список intent'ов и покажем chooser
                    val browserIntents = candidates.map { ri ->
                        Intent(Intent.ACTION_VIEW, uri)
                            .setPackage(ri.activityInfo.packageName)
                    }
                    val first = browserIntents.first()
                    val rest = browserIntents.drop(1).toTypedArray()
                    val chooser = Intent.createChooser(first, context.getString(R.string.open_in_browser))
                    chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, rest)
                    chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(chooser)
                }
            }
        }
    } catch (ex: ActivityNotFoundException) {
        // На случай, если что-то пошло не так (в реали rare)
        // Здесь можно показать Toast / SnackBar
        ex.printStackTrace()
    }
}
fun openUrlInBrowser(context: Context, url: String) {
    val uri = url.toUri()
    val genericViewIntent = Intent(Intent.ACTION_VIEW, uri)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    val pm = context.packageManager
    val candidates = pm.queryIntentActivities(genericViewIntent, PackageManager.MATCH_DEFAULT_ONLY)

    try {
        when {
            candidates.isEmpty() -> {
                // Попробуем открыть напрямую
                context.startActivity(genericViewIntent)
            }
            candidates.size == 1 -> {
                context.startActivity(genericViewIntent)
            }
            else -> {
                val browserIntents = candidates.map { ri ->
                    Intent(Intent.ACTION_VIEW, uri).setPackage(ri.activityInfo.packageName)
                }
                val first = browserIntents.first()
                val rest = browserIntents.drop(1).toTypedArray()
                val chooser = Intent.createChooser(first, context.getString(R.string.open_in_browser))
                    .putExtra(Intent.EXTRA_INITIAL_INTENTS, rest)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(chooser)
            }
        }
    } catch (ex: ActivityNotFoundException) {
        ex.printStackTrace()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onNavigateToAdb: () -> Unit,
    wearableConnector: WearableConnector,
    appRepository: AppRepository
) {
    val context = LocalContext.current
    val pdaUrl = "https://4pda.to/forum/index.php?showtopic=1113197"
    val xdaUrl = "https://xdaforums.com/t/app-wear-os-wear-installer-install-apk-apks-zip-without-debug-mode-and-adb.4766128/"
    val pdaUrlDev = "https://4pda.to/forum/index.php?showuser=3305240"
    val xdaUrlDev = "https://xdaforums.com/m/camope3.11377719/"
    val paypal = "https://paypal.me/SerhiiHryshchenko85"
    val github = "https://wearload.github.io/"
    val youtube = "https://www.youtube.com/@Wear_Load"

    val wearUpdateState = rememberWearUpdateState(wearableConnector, appRepository)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back_button_content_description)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.primary
                )
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            item {
                ExpandableSettingItem(
                    title = stringResource(R.string.settings_watch_client_title),
                    leadingIcon = Icons.Default.Watch // <-- Передаем иконку
                )  {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        // --- Вариант 1: Отправка на часы ---
                        Column {
                            when (wearUpdateState.status) {
                                CompanionCheckStatus.CHECKING -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        CircularProgressIndicator()
                                        Spacer(modifier = Modifier.width(16.dp))
                                        Text(stringResource(R.string.settings_companion_checking))
                                    }
                                }
                                CompanionCheckStatus.INSTALLED -> {
                                    Text(
                                        stringResource(R.string.settings_companion_found),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Button(
                                        onClick = { wearUpdateState.sendApkToWatch() },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.SendToMobile,
                                            contentDescription = null,
                                            modifier = Modifier.size(ButtonDefaults.IconSize)
                                        )
                                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                        Text(stringResource(R.string.settings_companion_update_button))
                                    }
                                }
                                CompanionCheckStatus.NOT_INSTALLED -> {
                                    Text(
                                        stringResource(R.string.settings_companion_not_found),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Button(
                                        onClick = { /* No-op */ },
                                        enabled = false,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.SendToMobile,
                                            contentDescription = null,
                                            modifier = Modifier.size(ButtonDefaults.IconSize)
                                        )
                                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                        Text(stringResource(R.string.settings_companion_update_button))
                                    }
                                }
                            }
                        }

                        // --- Вариант 2: ADB ---
                        Column {
                            Text(
                                stringResource(R.string.adb_install_description),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(onClick = onNavigateToAdb, modifier = Modifier.fillMaxWidth()) {
                                Icon(
                                    Icons.Filled.Build, // Placeholder for Adb
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize)
                                )
                                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                                Text(stringResource(R.string.adb_alternative_button))
                            }
                        }

                        // --- Вариант 3: Сохранить ---
                        Column {
                            Text(
                                stringResource(R.string.save_apk_description),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            SaveApkButton()
                        }
                    }
                }
            }
            item {
                ExpandableSettingItem(
                    title = stringResource(R.string.settings_interface_title),
                    leadingIcon = Icons.Default.Monitor
                ) {
                    val fontSize by FontSizeManager.fontSize.collectAsState()
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = stringResource(R.string.font_size_text),
                            fontSize = fontSize.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = { FontSizeManager.decreaseFontSize() }) {
                                Text(stringResource(R.string.settings_decrease_font_size_button))
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(
                                text = "${fontSize.toInt()}",
                                fontSize = 20.sp
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Button(onClick = { FontSizeManager.increaseFontSize() }) {
                                Text(stringResource(R.string.settings_increase_font_size_button))
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(16.dp))

                        val imagePreviewSize by SettingsManager.imagePreviewSize.collectAsState()
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = stringResource(R.string.settings_image_preview_size_title),
                                fontSize = 16.sp // Default text size for the setting label
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Button(onClick = { SettingsManager.decreaseImagePreviewSize() }) {
                                    Text(stringResource(R.string.settings_decrease_image_preview_size_button))
                                }
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = "${imagePreviewSize.toInt()}",
                                    fontSize = 20.sp
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Button(onClick = { SettingsManager.increaseImagePreviewSize() }) {
                                    Text(stringResource(R.string.settings_increase_image_preview_size_button))
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(16.dp))

                        val logsVisible by SettingsManager.logVisible.collectAsState()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.settings_logs_on_off_title))
                            }
                            Checkbox(
                                checked = logsVisible,
                                onCheckedChange = { SettingsManager.setLogVisible(it) }
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(16.dp))

                        val displayFileSize by SettingsManager.displayFileSize.collectAsState()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.settings_display_file_size_title))
                            }
                            Checkbox(
                                checked = displayFileSize,
                                onCheckedChange = { SettingsManager.setDisplayFileSize(it) }
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(16.dp))

                        val displayLabel by SettingsManager.displayLabel.collectAsState()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.settings_display_label_title))
                            }
                            Checkbox(
                                checked = displayLabel,
                                onCheckedChange = { SettingsManager.setDisplayLabel(it) }
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(16.dp))

                        val displayVersion by SettingsManager.displayVersion.collectAsState()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.settings_display_version_title))
                            }
                            Checkbox(
                                checked = displayVersion,
                                onCheckedChange = { SettingsManager.setDisplayVersion(it) }
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(16.dp))

                        val displayPackageName by SettingsManager.displayPackageName.collectAsState()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.settings_display_package_name_title))
                            }
                            Checkbox(
                                checked = displayPackageName,
                                onCheckedChange = { SettingsManager.setDisplayPackageName(it) }
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(16.dp))

                        val displayDateTime by SettingsManager.displayDateTime.collectAsState()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.settings_display_date_time_title))
                            }
                            Checkbox(
                                checked = displayDateTime,
                                onCheckedChange = { SettingsManager.setDisplayDateTime(it) }
                            )
                        }

                    }
                }
            }
            item {
                ExpandableSettingItem(title = stringResource(R.string.instructions_title),
                    leadingIcon = Icons.Default.IntegrationInstructions) {
                    val commandText = stringResource(R.string.instruction_step_2_1_command)
                    Text(stringResource(R.string.instruction_step_1), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.instruction_step_2), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.instruction_step_2_1), style = MaterialTheme.typography.bodyLarge)
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.primary,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                val clipboard =
                                    context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                val clip = ClipData.newPlainText("label", commandText)
                                clipboard.setPrimaryClip(clip)
                            }
                    ) {
                        Text(
                            text = commandText,
                            style = MaterialTheme.typography.bodyLarge,
                            color = Magenta,
                            modifier = Modifier
                                .padding(16.dp)
                                .align(Alignment.Center)
                        )
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = stringResource(R.string.copy_button_content_description),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(stringResource(R.string.instruction_step_3), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.instruction_step_4), style = MaterialTheme.typography.bodyLarge)

                }
            }
            item {
                ExpandableSettingItem(title = stringResource(R.string.useful_links_title),
                    leadingIcon = Icons.Default.Public) {
                    TextButton(onClick = { openUrlInBrowser(context, github) }) {
                        Text("↪ GitHub Pages")
                    }
                    TextButton(onClick = { openUrlPrefer4PDA(context, youtube) }) {
                        Text(stringResource(R.string.youtube_link_text))
                    }
                    TextButton(onClick = { openUrlPrefer4PDA(context, pdaUrl) }) {
                        Text(stringResource(R.string.fourpda_thread_link_text))
                    }
                    TextButton(onClick = { openUrlInBrowser(context, xdaUrl) }) {
                        Text(stringResource(R.string.xda_thread_link_text))
                    }
                }
            }
            item {
                ExpandableSettingItem(title = stringResource(R.string.settings_licenses_title),
                    leadingIcon = Icons.AutoMirrored.Filled.Assignment) {
                    Text(stringResource(R.string.settings_licenses_content), modifier = Modifier.padding(16.dp))
                }
            }
            item {
                ExpandableSettingItem(title = stringResource(R.string.settings_buy_coffee_title),
                    leadingIcon = Icons.Default.Coffee) {
                    TextButton(onClick = { openUrlInBrowser(context, paypal) }) {
                        Text(stringResource(R.string.settings_paypal_button))
                    }
                }
            }
            item {
                ExpandableSettingItem(title = stringResource(R.string.about_title),
                    leadingIcon = Icons.Default.Info) {
                    // Создаем кисть с градиентом
                    val gradientBrush = Brush.horizontalGradient(
                        colors = listOf(Color(0xFFEC4899), Color(0xFFF97316))
                    )
                    Text(stringResource(R.string.wear_installer_title),
                        style = TextStyle(
                            brush = gradientBrush,
                            fontSize = 25.sp
                        ))
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(stringResource(R.string.about_content), style = MaterialTheme.typography.bodyLarge)
                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = { openUrlPrefer4PDA(context, pdaUrlDev) }) {
                        Text(stringResource(R.string.developer_profile_link_4pda_text))
                    }
                    TextButton(onClick = { openUrlInBrowser(context, xdaUrlDev) }) {
                        Text(stringResource(R.string.developer_profile_link_xda_text))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.settings_version_info, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
fun ExpandableSettingItem(
    title: String,
    leadingIcon: ImageVector? = null,
    content: @Composable () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val iconRotation by remember(expanded) { derivedStateOf { if (expanded) 180f else 0f } }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Отображаем иконку, если она была передана
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null, // Иконка декоративная
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(16.dp))
            }
            // Текст теперь занимает всё доступное место
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            // Иконка-стрелка для раскрытия
            Icon(
                imageVector = Icons.Default.ArrowDropDown,
                contentDescription = stringResource(R.string.expand_button_content_description),
                modifier = Modifier.rotate(iconRotation)
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
        HorizontalDivider()
    }
}
