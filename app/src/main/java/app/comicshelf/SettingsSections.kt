package app.comicshelf

import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.comicshelf.core.archive.PageCache
import app.comicshelf.core.data.Backup
import app.comicshelf.core.data.BackupFormatException
import app.comicshelf.core.model.ErrorLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
internal fun AppearanceSection(mode: ThemeMode, onMode: (ThemeMode) -> Unit) {
    Text(stringResource(R.string.theme_title), style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            ThemeMode.SYSTEM to R.string.theme_system,
            ThemeMode.LIGHT to R.string.theme_light,
            ThemeMode.DARK to R.string.theme_dark,
        ).forEach { (m, label) ->
            FilterChip(selected = mode == m, onClick = { onMode(m) }, label = { Text(stringResource(label)) })
        }
    }
}

/** Exportar e importar progresso e correções (JSON com versão). Não leva palavras-passe nem comics. */
@Composable
internal fun BackupSection(backup: Backup) {
    val res = LocalResources.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var result by remember { mutableStateOf<String?>(null) }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            result = try {
                val n = withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { backup.export(it) }
                }
                res.getString(R.string.backup_exported, n)
            } catch (e: Exception) {
                ErrorLog.record("Exportar", e)
                res.getString(R.string.backup_export_failed)
            }
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            result = try {
                val r = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)!!.use { backup.import(it) }
                }
                res.getString(R.string.backup_imported, r.progressApplied, r.overridesApplied, r.progressKept + r.overridesKept)
            } catch (e: BackupFormatException) {
                res.getString(R.string.backup_not_backup)
            } catch (e: Exception) {
                ErrorLog.record("Importar", e)
                res.getString(R.string.backup_import_failed)
            }
        }
    }

    Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.backup_help))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { export.launch("comicshelf-${LocalDate.now()}.json") }) { Text(stringResource(R.string.backup_export)) }
        OutlinedButton(onClick = { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
            Text(stringResource(R.string.backup_import))
        }
    }
    result?.let { Text(it) }
}

/** Páginas extraídas de CBR/CB7: limite e limpeza. As capas não contam (são pequenas e precisas). */
@Composable
internal fun PageCacheSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var usage by remember { mutableLongStateOf(-1L) }
    var limit by remember { mutableLongStateOf(PageCache.limitBytes(context)) }
    var refresh by remember { mutableStateOf(0) }
    LaunchedEffect(refresh) { usage = withContext(Dispatchers.IO) { PageCache.trim(context); PageCache.usageBytes(context) } }

    Text(stringResource(R.string.pages_cache_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.pages_cache_help))
    if (usage >= 0) {
        Text(
            stringResource(
                R.string.pages_cache_usage,
                Formatter.formatShortFileSize(context, usage),
                Formatter.formatShortFileSize(context, limit),
            ),
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.downloads_limit))
        listOf(200L, 500L, 1024L, 2048L).forEach { mb ->
            val bytes = mb * 1024 * 1024
            FilterChip(
                selected = limit == bytes,
                onClick = {
                    limit = bytes
                    scope.launch { withContext(Dispatchers.IO) { PageCache.setLimitBytes(context, bytes) }; refresh++ }
                },
                label = { Text(if (mb >= 1024) "${mb / 1024} GB" else "$mb MB") },
            )
        }
    }
    OutlinedButton(onClick = { scope.launch { withContext(Dispatchers.IO) { PageCache.clear(context) }; refresh++ } }) {
        Text(stringResource(R.string.pages_cache_clear))
    }
}
