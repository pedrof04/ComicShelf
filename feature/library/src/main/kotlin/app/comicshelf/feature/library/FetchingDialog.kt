package app.comicshelf.feature.library

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Progresso visível ao abrir um comic que só está na NAS (transfere e depois abre). */
@Composable
fun FetchingDialog(vm: LibraryViewModel) {
    val fetching by vm.fetching.collectAsStateWithLifecycle()
    val f = fetching ?: return
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = {},
        shape = MenuShape,
        title = { Text(stringResource(R.string.fetch_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(f.title)
                if (f.total > 0) {
                    LinearProgressIndicator(progress = { (f.done.toFloat() / f.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Text(
                        stringResource(
                            R.string.fetch_progress,
                            Formatter.formatShortFileSize(context, f.done),
                            Formatter.formatShortFileSize(context, f.total),
                        ),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = vm::cancelFetch) { Text(stringResource(R.string.cancel)) } },
    )
}
