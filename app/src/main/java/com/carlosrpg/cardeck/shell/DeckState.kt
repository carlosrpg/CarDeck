package com.carlosrpg.cardeck.shell

import com.carlosrpg.cardeck.editor.Editor
import com.carlosrpg.cardeck.editor.Hint
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.BuiltinAction
import com.carlosrpg.cardeck.model.CardId
import com.carlosrpg.cardeck.model.CellRect
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.Layout
import com.carlosrpg.cardeck.settings.SettingsTab
import com.carlosrpg.cardeck.settings.WelcomeStep

/** [FAVOURITES]: the page of the apps, where a tap puts one among the favourites or takes it out. */
enum class Page { APPS, FAVOURITES, OPEN_APPS, SETTINGS, NOTIFICATIONS, MESSAGES, TRIPS, CLUSTER, WELCOME }

/** Over the cards or a page, closed by a tap outside it. */
sealed interface Sheet {
    /** The apps of [card] to choose from; null: the options of the app opened in the centre. */
    data class Switcher(val card: AppCardId?) : Sheet

    /** The values of a mode of the car, side by side. */
    data class Choice(val action: BuiltinAction) : Sheet

    /** The rail, while it is hidden. */
    data object Rail : Sheet
    data object Voice : Sheet

    /** The offer of a new version that is ready to install. */
    data class Update(val version: String) : Sheet
}

/** A question over the settings, the form of an app card, the trips or the notifications, until it is answered. */
sealed interface Ask {
    /** [name]: as typed so far. */
    data class Rename(val layout: Layout, val name: String = layout.name.orEmpty()) : Ask {
        val isChanged get() = name != layout.name.orEmpty()
    }

    data class Delete(val layout: Layout) : Ask
    data class DeleteCard(val card: AppCardId) : Ask
    data object Restore : Ask

    /** [id]: of the trip. */
    data class DeleteTrip(val id: String) : Ask
    data object ClearTrips : Ask

    /** [keys]: those that were there when it was asked. One that comes meanwhile stays. */
    data class ClearAlerts(val keys: Set<String>) : Ask
}

/** The app card [id] as it is being changed, or a new one (null), over the settings or the editor. [first]: as it was opened. */
data class AppForm(
    val id: String?, val name: String, val apps: List<String>, private val first: Pair<String, List<String>> = name to apps,
) {
    val isChanged get() = name to apps != first
}

/** What the driver said to the warning about video. */
enum class VideoAnswer { AUDIO, KEEP }

/**
 * A card in its place. [card] null: the app opened in the centre. [app]: what an app card shows; null: another card, or none of its apps
 * is there.
 */
data class Spot(val card: CardId?, val cell: CellRect, val app: String?)

/**
 * What the deck shows, all of it: the windows and the panes are drawn from here. Changed only by [on]. [installed]: the packages that can
 * be opened. [closed]: apps that the user closed, which a layout does not open again by itself.
 */
data class DeckState(
    val config: DeckConfig = DeckConfig(),
    val installed: Set<String> = emptySet(),
    val grid: Grid = Grid.PORTRAIT,
    val page: Page? = null,
    /** The conversation or the trip that is open on its [page], the tab of the settings, the step of the first run. */
    val detail: String? = null,
    val sheet: Sheet? = null,
    val centre: String? = null,
    val zoom: AppCardId? = null,
    val closed: Set<String> = emptySet(),
    /** Apps opened over the whole centre that may still be open, in the order they came: the newest [MOST_LOOSE]. */
    val loose: List<String> = emptyList(),
    val moving: Boolean = false,
    /** Until the car stops. Null: not asked yet. */
    val video: VideoAnswer? = null,
    /** A video app that waits for the answer to open over the whole screen. */
    val fullScreen: String? = null,
    /** The layout that is being changed, over the [page] it was asked for on. */
    val editor: Editor? = null,
    val form: AppForm? = null,
    /** What the user asked for while a new name of a layout ([renamed]), the [form], or else the [editor], has changes, until they decide. */
    val leaving: DeckEvent? = null,
    val ask: Ask? = null,
) {
    /** The active layout, in reading order. One window for each app: the first card that comes to it keeps it. */
    private val layout: List<Spot> by lazy { spotsOf(config.currentLayout) }

    private fun spotsOf(layout: Layout): List<Spot> {
        val taken = mutableSetOf<String>()
        return config.cards(layout, grid).entries.sortedWith(compareBy({ it.value.row }, { it.value.col })).map { (id, cell) ->
            val app = (id as? AppCardId)?.let(config::appCard)?.appToShow { it !in taken && it in installed }
            app?.let(taken::add)
            Spot(id, cell, app)
        }
    }

    /** The open apps that no active layout shows. The dock's arrows come to them after the layouts. */
    val outside: List<String> by lazy {
        val inLayouts = if (loose.isEmpty()) emptySet() else config.active.mapNotNull(config::layout).flatMap(::spotsOf).map { it.app }.toSet()
        loose.filter { it == centre || it in installed && it !in inLayouts }
    }

    /** How many places the dock's arrows go through, and which of them is on the screen. */
    val stops get() = config.active.size + outside.size
    val stop get() = centre?.let { config.active.size + outside.indexOf(it) } ?: config.selected

    /** What is on the screen, under a page or a sheet too. */
    val spots: List<Spot> by lazy {
        when {
            centre != null -> listOf(Spot(null, grid.whole, centre))
            else -> layout.find { it.card == zoom }?.let { listOf(it.copy(cell = grid.whole)) } ?: layout
        }
    }

    /** The app windows, by package. */
    val windows: Map<String, CellRect> by lazy { spots.filter { it.app != null && it.app !in closed }.associate { it.app!! to it.cell } }

    /** Whether the card [id] can show [app]: not when a card before it does. */
    fun canShow(id: AppCardId, app: String) = app in installed && layout.takeWhile { it.card != id }.none { it.app == app }

    /** Where another app is chosen instead of [app]: among those of its [card], called [name], or, when it has no other, in its form. */
    fun otherApp(app: String, card: AppCardId?, name: String): List<DeckEvent> = when {
        card == null -> listOf(DeckEvent.Open(Page.APPS, null))
        config.appCard(card)?.apps.orEmpty().any { it != app && canShow(card, it) } -> listOf(DeckEvent.ToggleSheet(Sheet.Switcher(card)))
        else -> listOf(DeckEvent.Open(Page.SETTINGS, SettingsTab.LAYOUTS.name), DeckEvent.OpenForm(card.id, name))
    }

    /** The question about video in motion is on the screen. */
    val warning
        get() = fullScreen != null ||
            moving && page == null && editor == null && video == null && config.videoWarning && windows.keys.any(config::isVideoApp)

    /** Something lies over the cards. */
    val covered get() = editor != null || page != null || sheet != null || warning

    /** Before [app] opens over the whole screen, where its picture cannot be covered: "only audio" does not answer that. */
    fun mustAsk(app: String) = moving && video != VideoAnswer.KEEP && config.videoWarning && config.isVideoApp(app)

    private val renames get() = ask is Ask.Rename

    /** A new name of a layout is typed and not saved. */
    val renamed get() = (ask as? Ask.Rename)?.isChanged == true

    /** Only what is being edited is different from [drawn]: what shows it follows by itself, and no window has to be drawn again. */
    fun differsInDraft(drawn: DeckState) = (editor == null) == (drawn.editor == null) &&
        (editor != null || form != null && drawn.form != null || renames && drawn.renames) &&
        copy(editor = drawn.editor, form = drawn.form, leaving = drawn.leaving, ask = if (renames && drawn.renames) drawn.ask else ask) == drawn

    /** The picture of [app] is covered, and its sound goes on. */
    fun isQuiet(app: String) = moving && video == VideoAnswer.AUDIO && config.isVideoApp(app)
}

sealed interface DeckEvent {
    /** What shows something else, and so ends the editor. */
    sealed interface Leaves : DeckEvent

    data object Home : Leaves
    data object Back : DeckEvent

    /** By the dock's arrows, through the layouts and then the apps [DeckState.outside] them; it stops at both ends. */
    data class Turn(val by: Int) : Leaves
    data class ShowLayout(val slot: Int) : Leaves

    /** Opens it, or closes it when it is open. */
    data class Toggle(val page: Page) : Leaves

    /** The page, with one thing of its list open; null: the list. */
    data class Open(val page: Page, val detail: String?) : Leaves
    data class ToggleSheet(val sheet: Sheet) : DeckEvent

    /** By itself, so only over the bare cards of a car that stands. */
    data class OfferUpdate(val version: String) : DeckEvent

    /** A tap outside the sheet, or its work is done. */
    data object CloseSheet : DeckEvent

    /** Every pane was taken away, and will be made again: the voice sheet would then listen without a tap. */
    data object PanesGone : DeckEvent

    /** Any app, over the whole centre. */
    data class OpenApp(val app: String) : Leaves

    /** Asks about video in motion before [app] opens over the whole screen. */
    data class AskFullScreen(val app: String) : DeckEvent

    /** The app picked in a card's switcher. */
    data class Choose(val card: AppCardId, val app: String) : DeckEvent

    /** The card over the whole centre, or back in its place. */
    data class Zoom(val card: AppCardId) : DeckEvent

    /** Back to the layout from an app in the centre or a zoomed card: asked for, or the app has gone. */
    data object LeaveCentre : DeckEvent
    data class Closed(val apps: Set<String>) : DeckEvent
    data class Reopen(val app: String) : DeckEvent

    /** Apps that are not open any more, seen by the deck itself: the dock stops offering them. */
    data class Ended(val apps: Set<String>) : DeckEvent
    data class Moving(val on: Boolean) : DeckEvent

    /** [silent]: do not ask again, at the user's own risk. */
    data class Video(val answer: VideoAnswer, val silent: Boolean) : DeckEvent

    /** The question again, after "only audio". */
    data object AskVideo : DeckEvent

    /** Any setting. */
    data class Configure(val change: (DeckConfig) -> DeckConfig) : DeckEvent
    data class Installed(val apps: Set<String>) : DeckEvent
    data class Turned(val grid: Grid) : DeckEvent

    /** Opens the editor on the layout in place [slot], or on a [blank] one for it. [newName]: of the layout that this makes. */
    data class EditLayout(val slot: Int, val newName: String, val blank: Boolean = false) : DeckEvent

    /** Opens the editor on the user's own layout [id], which keeps its place in the dock, or none. */
    data class EditOwn(val id: String) : DeckEvent
    data class Edit(val change: (Editor) -> Editor) : DeckEvent

    /** Saves, or lets the changes go, and then does what waits in [DeckState.leaving]. */
    data class EndEdit(val save: Boolean) : DeckEvent

    /** Goes on editing. */
    data object Stay : DeckEvent

    /** Opens the form on the app card [id], or on a new one (null). [name]: as the card is called now. */
    data class OpenForm(val id: String?, val name: String) : DeckEvent
    data class Fill(val name: String, val apps: List<String>) : DeckEvent

    /** Lets what was filled in, or the new name of a layout, go, and then does what waits in [DeckState.leaving]. */
    data object DropForm : DeckEvent
    data class DeleteAppCard(val card: AppCardId) : DeckEvent

    /** Null: answered. */
    data class Question(val ask: Ask?) : DeckEvent

    /** Changes the app card [id], or creates one (null) and puts it in the layout being edited. */
    data class SaveAppCard(val id: String?, val name: String, val apps: List<String>) : DeckEvent
}

/** More dots would not fit in the dock. */
private const val MOST_LOOSE = 5

/** [back]: nothing of the deck was open, so Back is for the app in use. */
data class Step(val state: DeckState, val back: Boolean = false)

/** The whole behaviour of the shell. Pure. */
fun DeckState.on(event: DeckEvent): Step {
    if (event is DeckEvent.Leaves) {
        if (renamed) return Step(copy(leaving = event, sheet = null))
        if (form?.isChanged == true || editor?.isChanged == true) return Step(copy(leaving = event, sheet = null, ask = null))
        if (editor != null) return copy(editor = null, form = null, page = null, detail = null).on(event)
    }
    val layout = copy(
        page = null, detail = null, sheet = null, centre = null, zoom = null, fullScreen = null, editor = null, form = null,
        leaving = null, ask = null,
    )
    return when (event) {
        DeckEvent.Home -> layout
        DeckEvent.Back -> when {
            // The careful answer.
            warning -> return on(DeckEvent.Video(VideoAnswer.AUDIO, silent = false))
            sheet != null -> copy(sheet = null)
            leaving != null -> copy(leaving = null)
            ask != null -> if (renamed) copy(leaving = event) else copy(ask = null)
            form != null -> if (form.isChanged) copy(leaving = event) else copy(form = null)
            editor?.adding == true -> copy(editor = editor.copy(adding = false))
            editor != null -> if (editor.isChanged) copy(leaving = event) else copy(editor = null)
            // To the step before; before the first there is only the deck.
            page == Page.WELCOME -> WelcomeStep.of(detail).ordinal.let { step ->
                if (step > 0) copy(detail = WelcomeStep.entries[step - 1].name) else copy(page = null, detail = null)
            }
            // Opened from a tab of the settings.
            page == Page.FAVOURITES && detail != null -> copy(page = Page.SETTINGS)
            // The tabs of the settings are beside each other, not one in another.
            detail != null && page != Page.SETTINGS -> copy(detail = null)
            page != null -> copy(page = null, detail = null)
            else -> return Step(this, back = true)
        }
        is DeckEvent.Turn -> (stop + event.by).coerceIn(0, stops - 1).let { to ->
            outside.getOrNull(to - config.active.size)?.let { layout.copy(centre = it) } ?: layout.copy(config = config.copy(selected = to))
        }
        is DeckEvent.ShowLayout -> layout.copy(config = config.copy(selected = event.slot.coerceIn(config.active.indices)))
        is DeckEvent.Toggle -> copy(page = event.page.takeIf { it != page }, detail = null, sheet = null, form = null, ask = null)
        is DeckEvent.Open -> copy(page = event.page, detail = event.detail, sheet = null, form = null, ask = null)
        is DeckEvent.ToggleSheet -> copy(sheet = event.sheet.takeIf { it != sheet })
        is DeckEvent.OfferUpdate -> if (moving || covered) this else copy(sheet = Sheet.Update(event.version))
        DeckEvent.CloseSheet -> copy(sheet = null)
        DeckEvent.PanesGone -> copy(sheet = sheet.takeUnless { it == Sheet.Voice })
        is DeckEvent.OpenApp -> layout.copy(
            centre = event.app, closed = closed - event.app,
            loose = if (event.app in loose) loose else (loose + event.app).takeLast(MOST_LOOSE),
        )
        is DeckEvent.AskFullScreen -> copy(fullScreen = event.app)
        is DeckEvent.Choose -> if (!canShow(event.card, event.app)) this else {
            copy(config = config.chooseApp(event.card.id, event.app), sheet = null, closed = closed - event.app)
        }
        is DeckEvent.Zoom -> copy(zoom = event.card.takeIf { it != zoom }, sheet = null)
        DeckEvent.LeaveCentre -> copy(centre = null, zoom = null, sheet = null)
        is DeckEvent.Closed -> copy(closed = closed + event.apps, centre = centre.takeIf { it !in event.apps }, loose = loose - event.apps)
        is DeckEvent.Ended -> copy(loose = loose.filter { it == centre || it !in event.apps })
        is DeckEvent.Reopen -> copy(closed = closed - event.app)
        // The answer is for one drive: the next time the car moves it asks again.
        is DeckEvent.Moving -> copy(
            moving = event.on, video = video.takeIf { event.on }, fullScreen = fullScreen.takeIf { event.on },
            sheet = sheet.takeUnless { event.on && it is Sheet.Update },
        )
        is DeckEvent.Video -> copy(
            // For the whole screen "audio" means that the app does not open: nothing changes for the cards.
            video = if (fullScreen != null && event.answer == VideoAnswer.AUDIO) video else event.answer, fullScreen = null,
            config = if (event.silent) config.copy(videoWarning = false) else config,
        )
        DeckEvent.AskVideo -> copy(video = null, sheet = null)
        is DeckEvent.Configure -> event.change(config).let { new ->
            copy(config = new, sheet = sheet.takeUnless { it == Sheet.Rail && new.showRail })
        }
        is DeckEvent.Installed -> copy(installed = event.apps)
        is DeckEvent.Turned -> copy(grid = event.grid, sheet = null, editor = editor?.turn(config, event.grid))
        // The settings say why.
        is DeckEvent.EditLayout -> if (moving) this else {
            val slot = event.slot.coerceIn(config.active.indices)
            copy(
                editor = Editor.of(config, slot, grid, event.newName, event.blank), form = null, leaving = null, sheet = null, ask = null,
            )
        }
        is DeckEvent.EditOwn -> if (moving) this else {
            Editor.ofOwn(config, event.id, grid)?.let { copy(editor = it, form = null, leaving = null, sheet = null, ask = null) } ?: this
        }
        is DeckEvent.Edit -> copy(editor = editor?.let(event.change))
        DeckEvent.Stay -> copy(leaving = null)
        is DeckEvent.EndEdit -> {
            val open = editor ?: return Step(this)
            val saved = if (event.save) open.save(config) else null
            if (saved?.refusal != null) {
                return Step(copy(leaving = null, form = null, editor = open.copy(adding = false, hint = Hint.Refused(saved.refusal))))
            }
            // Back only closes the editor: the page it was opened on is under it.
            val next = leaving.takeIf { it != DeckEvent.Back }
            // One without a place in the dock may not be the layout on the screen: the list it was opened from shows it.
            val after = if (saved != null && open.slot != null) layout.copy(config = saved.value)
                else copy(config = saved?.value ?: config, editor = null, form = null, leaving = null)
            return if (next == null) Step(after) else after.copy(page = null, detail = null).on(next)
        }
        is DeckEvent.SaveAppCard -> {
            val saved = config.saveAppCard(event.id, event.name, event.apps)
            if (saved.refusal != null) return Step(this)
            val made = AppCardId(saved.value.appCards.last().id).takeIf { event.id == null }
            copy(
                config = saved.value, editor = editor?.let { e -> (made?.let(e::add) ?: e).copy(adding = false) }, form = null, leaving = null,
            )
        }
        is DeckEvent.OpenForm ->
            copy(form = AppForm(event.id, event.name, event.id?.let { config.appCard(AppCardId(it)) }?.apps.orEmpty()), leaving = null)
        // Typed while the question about leaving is there: the keyboard can still be up. That is going on.
        is DeckEvent.Fill -> copy(form = form?.copy(name = event.name, apps = event.apps), leaving = null)
        DeckEvent.DropForm -> {
            val next = leaving.takeIf { it != DeckEvent.Back }
            val after = copy(form = null, ask = null, leaving = null)
            return if (next == null) Step(after) else after.on(next)
        }
        is DeckEvent.DeleteAppCard ->
            if (editor?.uses(event.card) == true) this else copy(config = config.deleteAppCard(event.card), form = null, ask = null)
        is DeckEvent.Question -> copy(ask = event.ask, leaving = null)
    }.let(::Step)
}
