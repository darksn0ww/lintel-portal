package io.github.darksn0ww.lintel

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Every app on one screen, for the look that has no Apps page; Back returns. While favourites are
 * being changed ([favourites] not null) a tap adds the app to them or takes it off, instead of opening it,
 * and Done ([onDone]) finishes the changes as well as closing.
 */
@Composable
fun AllAppsScreen(
    apps: List<AppEntry>, onOpen: (AppEntry) -> Unit, onClose: () -> Unit,
    favourites: Set<String>? = null, onToggle: (AppEntry) -> Unit = {}, onDone: () -> Unit = onClose,
    onEdit: (() -> Unit)? = null, // holding an app starts changing favourites, as on the home screen
) {
    BackHandler(onBack = onClose)
    val first = remember { FocusRequester() }
    val touch = LocalTouchDevice.current
    LaunchedEffect(Unit) {
        delay(80)
        if (!touch) runCatching { first.requestFocus() } // a finger needs no highlighted tile
    }
    Column(Modifier.fillMaxSize().background(Color(0xCC000000)).padding(top = if (touch) 8.dp else 28.dp)) {
        // Lined up with the tiles' edge, as the headings are with their rows.
        if (touch) BackBar(onClose, Modifier.padding(start = RowInset))
        Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt("All apps", 24.sp, FontWeight.SemiBold, Modifier.padding(start = 52.dp))
            if (favourites != null) Txt(
                if (touch) "Tap one to add it to your favourites, or take it off" else "OK adds to favourites, or takes off",
                15.sp, FontWeight.Medium, Modifier.padding(start = 16.dp), alpha = 0.7f,
            )
            if (favourites != null && touch) { Spacer(Modifier.width(16.dp)); DoneChip(onDone) }
        }
        LazyColumn(
            contentPadding = PaddingValues(start = RowInset, end = RowInset, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(apps.chunked(5)) { line, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                    row.forEachIndexed { i, app ->
                        AppTile(
                            app, if (line == 0 && i == 0) Modifier.focusRequester(first) else Modifier, labelAlways = true,
                            badge = favourites?.let { if (app.pkg in it) "\u2713" else "+" },
                            onLongClick = if (favourites == null) onEdit else null,
                        ) { if (favourites != null) onToggle(app) else onOpen(app) }
                    }
                }
            }
        }
    }
}
