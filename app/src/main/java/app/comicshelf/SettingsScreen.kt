package app.comicshelf

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import app.comicshelf.core.archive.ComicArchiveException
import app.comicshelf.core.archive.ComicArchives
import android.text.format.Formatter
import androidx.compose.material3.FilterChip
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.comicshelf.core.data.Backup
import app.comicshelf.core.data.Downloads
import app.comicshelf.core.data.ProgressRepository
import app.comicshelf.core.model.ErrorLog
import kotlinx.coroutines.launch
import java.io.File


@Composable
fun SettingsScreen(
    progress: ProgressRepository,
    downloads: Downloads,
    backup: Backup,
    onOpened: (OpenComic) -> Unit,
    onReindex: () -> Unit,
    onBack: () -> Unit,
    themeMode: ThemeMode,
    onThemeMode: (ThemeMode) -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val res = LocalResources.current
    val scope = rememberCoroutineScope()
    var opening by remember { mutableStateOf(false) }
    var lastResult by rememberSaveable { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        opening = true
        scope.launch {
            val start = System.nanoTime()
            val name = displayName(context, uri)
            try {
                val archive = ComicArchives.open(context, uri)
                val ms = (System.nanoTime() - start) / 1_000_000
                // O progresso liga-se ao conteúdo (fingerprint), não ao caminho do ficheiro.
                val fingerprint = ComicArchives.fingerprint(context, uri)
                val saved = runCatching { progress.get(fingerprint) }.getOrNull()
                val page = saved?.takeIf { !it.finished }?.page ?: 0
                lastResult = res.getString(R.string.home_last_result, name, archive.format.name, archive.pages.size, ms)
                onOpened(OpenComic(archive, name, start, fingerprint, page, next = null))
            } catch (e: ComicArchiveException) {
                ErrorLog.record("Abrir $name", e)
                lastResult = name + ": " + res.getString(e.kind.messageRes())
            } catch (e: Exception) {
                ErrorLog.record("Abrir $name", e)
                lastResult = name + ": " + res.getString(R.string.error_io)
            } finally {
                opening = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onBack) { Text(stringResource(R.string.settings_back)) }
            Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium)
        }
        Text(stringResource(R.string.home_version, versionName(context), versionCode(context)))

        HorizontalDivider()
        AppearanceSection(themeMode, onThemeMode)

        HorizontalDivider()
        Text(stringResource(R.string.settings_library), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.settings_reindex_help))
        OutlinedButton(onClick = onReindex) { Text(stringResource(R.string.settings_reindex)) }

        HorizontalDivider()
        Text(stringResource(R.string.home_open_help))
        Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !opening) {
            Text(stringResource(if (opening) R.string.home_opening else R.string.home_open))
        }
        lastResult?.let { Text(it) }

        HorizontalDivider()
        BackupSection(backup)

        HorizontalDivider()
        DownloadsSection(downloads)

        HorizontalDivider()
        PageCacheSection()

        HorizontalDivider()
        Text(stringResource(R.string.log_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.log_help))
        OutlinedButton(onClick = { shareErrorLog(context) }) { Text(stringResource(R.string.log_share)) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DownloadsSection(downloads: Downloads) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val usage by remember(downloads) { downloads.usage() }.collectAsStateWithLifecycle(initialValue = null)
    var limit by remember { mutableStateOf(downloads.limitBytes) }
    Text(stringResource(R.string.downloads_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.downloads_help))
    usage?.let { u ->
        Text(
            stringResource(
                R.string.downloads_usage,
                Formatter.formatShortFileSize(context, u.bytes),
                u.count,
                Formatter.formatShortFileSize(context, limit),
            ),
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.downloads_limit))
        listOf(1L, 2L, 5L, 10L, 20L, 50L).forEach { gb ->
            val bytes = gb * 1024 * 1024 * 1024
            FilterChip(
                selected = limit == bytes,
                onClick = {
                    limit = bytes
                    downloads.limitBytes = bytes
                    scope.launch { runCatching { downloads.enforceLimit() } }
                },
                label = { Text("$gb GB") },
            )
        }
    }
    OutlinedButton(onClick = { scope.launch { runCatching { downloads.clearUnpinned() }.onFailure { ErrorLog.record("Apagar cópias", it) } } }) {
        Text(stringResource(R.string.downloads_clear))
    }
}

private fun ComicArchiveException.Kind.messageRes() = when (this) {
    ComicArchiveException.Kind.UNSUPPORTED -> R.string.error_unsupported
    ComicArchiveException.Kind.CORRUPT -> R.string.error_corrupt
    ComicArchiveException.Kind.ENCRYPTED -> R.string.error_encrypted
    ComicArchiveException.Kind.NO_PAGES -> R.string.error_no_pages
    ComicArchiveException.Kind.IO -> R.string.error_io
}

private fun displayName(context: Context, uri: Uri): String =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment ?: "?"

private fun versionName(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"

private fun versionCode(context: Context): Int =
    PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0)).toInt()

/** Junta aparelho, versão e registo num ficheiro e abre o menu de partilha. Nada é enviado sozinho. */
private fun shareErrorLog(context: Context) {
    val log = ErrorLog.file()
    val body = log?.takeIf { it.exists() && it.length() > 0 }?.readText()
    if (body == null) {
        Toast.makeText(context, R.string.log_empty, Toast.LENGTH_SHORT).show()
        return
    }
    val dir = File(context.cacheDir, "share").apply { mkdirs() }
    val report = File(dir, "comicshelf-erros.txt")
    report.writeText(
        "ComicShelf ${versionName(context)} (${versionCode(context)})\n" +
            "Aparelho: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n\n" +
            body,
    )
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", report)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, context.getString(R.string.log_share)))
}

