package app.comicshelf.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Uma coleção completa em grelha (ao tocar no título da linha). */
@Composable
fun ShelfScreen(vm: LibraryViewModel, shelfKey: String, onOpen: (ComicItem) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val model by vm.model.collectAsStateWithLifecycle()
    val pins by vm.pins.collectAsStateWithLifecycle()
    val shelf = model?.shelf(shelfKey)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(
            Modifier.fillMaxWidth().background(BarBlack).safeDrawingPadding().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.lib_back), tint = Color.White) }
            Text(
                (shelf?.let { if (it.ranges.isEmpty()) it.name else "${it.name} ${it.ranges}" } ?: "").uppercase(),
                color = Color.White,
                fontFamily = Condensed,
                fontSize = 24.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (shelf != null) {
                val pinned = model?.pinned(pins).orEmpty().any { it.key == shelf.key }
                IconButton(onClick = { vm.togglePin(shelf) }) {
                    Icon(
                        painterResource(R.drawable.ic_pin),
                        stringResource(if (pinned) R.string.shelf_unpin else R.string.shelf_pin),
                        tint = if (pinned) Accent else Color.White,
                    )
                }
            }
            // Para levar a coleção em viagem: transfere o que só está na NAS e fixa as cópias.
            if (shelf != null && shelf.items.any { it.remoteOnly }) {
                TextButton(onClick = { vm.download(shelf.items) }) {
                    Text(stringResource(R.string.shelf_download), color = Color.White)
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val perRow = if (maxWidth > maxHeight) 6.2f else 4.2f
            val coverWidth = (maxWidth - 32.dp - 12.dp * perRow.toInt()) / perRow
            if (shelf == null) Centered(stringResource(R.string.lib_loading))
            else ComicGrid(shelf.items, coverWidth, vm, onOpen, withSeries = false)
        }
    }
}
