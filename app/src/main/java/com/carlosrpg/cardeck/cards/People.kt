package com.carlosrpg.cardeck.cards

import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.messages.Chat
import com.carlosrpg.cardeck.messages.initials
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.TextSize
import com.carlosrpg.cardeck.theme.Words
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

// What the notifications and the messages show alike, on their cards and their pages.

/** The app's icon, or the first letter of its [name] when it is not in the list of apps. */
@Composable
internal fun AppPicture(actions: CardActions, app: String, name: String, size: Dp) {
    val apps by actions.apps.collectAsStateWithLifecycle()
    val icon = apps.find { it.packageName == app }?.icon
    if (icon != null) Image(icon, null, Modifier.size(size))
    else Letters(initials(name).take(1), DeckIcon.NOTIFICATIONS, size, DeckTheme.style.tile)
}

@Composable
internal fun Avatar(chat: Chat, size: Dp) {
    if (chat.picture != null) Image(chat.picture, null, Modifier.size(size).clip(CircleShape))
    else Letters(initials(chat.name), DeckIcon.MESSAGE, size, CircleShape)
}

/** [icon] when there are no [letters], as for a number. */
@Composable
private fun Letters(letters: String, icon: DeckIcon, size: Dp, shape: Shape) =
    Box(Modifier.size(size).background(DeckTheme.colors.track, shape), Alignment.Center) {
        if (letters.isEmpty()) Glyph(icon, size = (size.value * .5f).toInt())
        else Words(letters, size = (size.value * .38f).toInt().coerceAtLeast(TextSize.SMALL), bold = true, maxLines = 1)
    }

/** How many are new. Nothing when none is. */
@Composable
internal fun Unread(count: Int, modifier: Modifier = Modifier) {
    if (count == 0) return
    Box(
        modifier.height(26.dp).widthIn(min = 26.dp).background(DeckTheme.colors.accent, CircleShape).padding(horizontal = 7.dp),
        Alignment.Center,
    ) { Words(if (count > 99) "99+" else "$count", size = TextSize.SMALL, bold = true, color = DeckTheme.colors.onAccent, maxLines = 1) }
}

@Composable
internal fun whenText(at: Long): String = whenText(
    LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault()), now(), DateFormat.is24HourFormat(LocalContext.current),
    stringResource(R.string.yesterday), Locale.getDefault(),
)
