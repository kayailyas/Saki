package com.yazboz.sakiplayer.ui.screens

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yazboz.sakiplayer.R
import com.yazboz.sakiplayer.data.EqualizerSettings
import com.yazboz.sakiplayer.data.SettingsPrefs
import kotlin.math.roundToInt
import com.yazboz.sakiplayer.data.topLevelChildDirs
import com.yazboz.sakiplayer.ui.SakiViewModel

/**
 * Ayarlar ekranı: uygulama dili, ekolayzer ve taranacak klasörler.
 * Seçimler SharedPreferences'a yazılır; klasör değişiminde kütüphane
 * arayan taraf (SakiViewModel.refresh) yeniden tarar.
 */
@Composable
fun SettingsScreen(
    viewModel: SakiViewModel,
    onBack: () -> Unit,
    onFoldersChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val currentLanguage = SettingsPrefs.getLanguage(context)
    var folders by remember { mutableStateOf(SettingsPrefs.getScanFolders(context)) }

    // MediaStore'dan türetilen, müzik içeren klasörler (SAF gerekmez:
    // Saki dosyalara doğrudan erişmediği için sistem izni/uyarısı yok).
    var availableFolders by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) {
        availableFolders = viewModel.audioFolders()
    }

    // Liste birinci seviyede gösterilir (alt klasör kalabalığı olmasın):
    // tüm müzik klasörlerinin ortak atasının direkt çocukları.
    val topLevelFolders = remember(availableFolders) {
        topLevelChildDirs(availableFolders).sortedBy { it.substringAfterLast('/').lowercase() }
    }
    // Eski tercihte kalan ama birinci seviyeye sığmayan (kapsanmayan) girişler
    // de listede kalsın; kullanıcı işareti kaldırarak temizleyebilsin.
    // Not: pref tam olarak üst klasörle aynıysa KAPSANIR — mükerrer satır olmasın.
    val leftoverFolders = remember(topLevelFolders, folders) {
        folders.filter { path ->
            topLevelFolders.none { top -> path == top || path.startsWith("$top/") }
        }.sorted()
    }
    val shownFolders = remember(topLevelFolders, leftoverFolders) {
        (topLevelFolders + leftoverFolders)
            .map { it.trimEnd('/') }
            .distinct()
            .sortedBy { it.substringAfterLast('/').lowercase() }
    }

    fun updateFolders(updated: Set<String>) {
        folders = updated
        SettingsPrefs.setScanFolders(context, updated)
        onFoldersChanged()
    }

    /**
     * İşaret değişimi: bir klasör işaretlenirse onun altındaki ince taneli
     * girişler (artık gereksiz) temizlenir; işareti kaldırılırsa altındaki
     * girişler de kaldırılır ki sessiz filtre kalmasın.
     */
    fun toggleFolder(rawPath: String) {
        val path = rawPath.trimEnd('/')
        val subEntries = folders.filter { it.startsWith("$path/") && it != path }.toSet()
        updateFolders(
            if (path in folders) folders - path - subEntries
            else folders - subEntries + path,
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.close),
                )
            }
            Text(
                text = stringResource(R.string.settings),
                style = MaterialTheme.typography.titleLarge,
            )
        }

        // --- Dil ---
        Text(
            text = stringResource(R.string.language),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        LanguageRow(
            label = stringResource(R.string.english),
            selected = currentLanguage == "en",
        ) {
            if (currentLanguage != "en") {
                saveLanguage(context, "en")
                (context as Activity).recreate()
            }
        }
        LanguageRow(
            label = stringResource(R.string.turkish),
            selected = currentLanguage == "tr",
        ) {
            if (currentLanguage != "tr") {
                saveLanguage(context, "tr")
                (context as Activity).recreate()
            }
        }

        // --- Ekolayzer ---
        EqualizerSection(viewModel)

        // --- Taranacak klasörler ---
        Text(
            text = stringResource(R.string.scan_folders),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
        )
        if (folders.isEmpty()) {
            Text(
                text = stringResource(R.string.scan_all_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        } else {
            Text(
                text = stringResource(R.string.scan_selected_hint, folders.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (shownFolders.isEmpty()) {
            Text(
                text = stringResource(R.string.no_music),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        } else {
            shownFolders.forEach { path ->
                FolderCheckRow(
                    path = path,
                    checked = path in folders,
                    onToggle = { toggleFolder(path) },
                )
            }
        }
    }
}

/**
 * Ekolayzer bölümü: aç/kapa anahtarı, hazır ayar çipleri ve 5 bant kaydırıcısı.
 * Değerler 1 dB adımlarla değişir; her değişiklik [SakiViewModel] üzerinden
 * tercihe yazılır ve `PlaybackService` tarafından anında uygulanır.
 */
@Composable
private fun EqualizerSection(viewModel: SakiViewModel) {
    val eq by viewModel.equalizer.collectAsState()

    Text(
        text = stringResource(R.string.equalizer),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { viewModel.setEqualizerEnabled(!eq.enabled) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.equalizer_enable),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(R.string.equalizer_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = eq.enabled, onCheckedChange = { viewModel.setEqualizerEnabled(it) })
    }

    val presets = listOf(
        R.string.eq_preset_flat to EqualizerSettings.flat,
        R.string.eq_preset_bass to EqualizerSettings.bass,
        R.string.eq_preset_vocal to EqualizerSettings.vocal,
        R.string.eq_preset_treble to EqualizerSettings.treble,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        presets.forEach { (label, values) ->
            FilterChip(
                selected = eq.bands == values.toList(),
                onClick = { viewModel.applyEqualizerPreset(values) },
                label = { Text(stringResource(label)) },
                enabled = eq.enabled,
            )
        }
    }

    eq.bands.forEachIndexed { index, millibels ->
        val db = millibels / 100
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = EqualizerSettings.bandLabel(index),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.width(64.dp),
            )
            Slider(
                value = db.toFloat(),
                onValueChange = { value ->
                    val rounded = value.roundToInt()
                    if (rounded != db) viewModel.setEqualizerBand(index, rounded * 100)
                },
                valueRange = EqualizerSettings.MIN_DB.toFloat()..EqualizerSettings.MAX_DB.toFloat(),
                steps = EqualizerSettings.MAX_DB - EqualizerSettings.MIN_DB - 1,
                enabled = eq.enabled,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.eq_db, db),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.width(52.dp),
            )
        }
    }
}

@Composable
private fun LanguageRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** Klasör satırı: onay kutusu + klasör adı + tam yol (ikincil renkte). */
@Composable
private fun FolderCheckRow(
    path: String,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Icon(
            imageVector = Icons.Filled.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = path.substringAfterLast('/'),
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = path,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun saveLanguage(context: Context, language: String) {
    context.getSharedPreferences(SettingsPrefs.PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(SettingsPrefs.KEY_LANGUAGE, language)
        .apply()
}
