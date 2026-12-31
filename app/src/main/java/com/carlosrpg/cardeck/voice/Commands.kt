package com.carlosrpg.cardeck.voice

import com.carlosrpg.cardeck.shell.Page
import java.text.Normalizer

/** What can be asked of the deck by voice. Nothing here is a control of the car. */
sealed interface Command {
    data class Open(val app: String) : Command

    /** The layout in this place of the three. */
    data class Show(val slot: Int) : Command
    data class Turn(val by: Int) : Command
    data class Go(val page: Page) : Command
    data object Home : Command
    data object Back : Command
}

/**
 * What the driver [said], in Portuguese or English whatever the car's language: the names of apps come in either. [apps]: name and
 * package; [layouts]: the names of the active ones, in order. Null when it is none, or fits more than one app.
 */
fun command(said: String, apps: List<Pair<String, String>>, layouts: List<String>): Command? {
    val words = words(said)
    // Before the verbs, which "voltar" is too: "voltar ao Waze".
    if (words.any { it in BACK }) {
        if (words.all { it in BACK || it in GO }) return Command.Back
        if (words.all { it in BACK || it in GO || it in LAYOUT }) return Command.Home
    }
    val verbs = words.takeWhile { it in VERBS }.size
    // "Show open apps": what looks like a second verb may belong to the name.
    return if (verbs == 0) find(words, apps, layouts, asked = false)
    else (1..verbs).firstNotNullOfOrNull { find(words.drop(it), apps, layouts, asked = it == verbs) }
}

/** [asked]: there was a verb, so a part of an app's name will do. */
private fun find(words: List<String>, apps: List<Pair<String, String>>, layouts: List<String>, asked: Boolean): Command? {
    if (words.isEmpty()) return null
    val name = words.joinToString("")
    if (name in HOME) return Command.Home
    PAGES[words.joinToString(" ")]?.let { return Command.Go(it) }
    if (words.any { it in LAYOUT }) return layout(words.filter { it !in LAYOUT }, layouts)
    val exact = apps.filter { squeezed(it.first) == name }
    if (exact.isNotEmpty()) return exact.singleOrNull()?.let { Command.Open(it.second) }
    layouts.indexOfFirst { squeezed(it) == name }.takeIf { it >= 0 }?.let { return Command.Show(it) }
    if (!asked || name.length < MIN_PART) return null
    return apps.filter { (app, _) -> squeezed(app).let { name in it || it.length >= MIN_PART && it in name } }.singleOrNull()
        ?.let { Command.Open(it.second) }
}

private fun layout(words: List<String>, layouts: List<String>): Command? {
    if (words.isEmpty() || words.any { it in NEXT }) return Command.Turn(1)
    if (words.any { it in PREVIOUS }) return Command.Turn(-1)
    val name = words.joinToString("")
    val slot = layouts.indexOfFirst { squeezed(it) == name }.takeIf { it >= 0 } ?: NUMBERS.indexOfFirst { name in it }
    return Command.Show(slot).takeIf { slot in layouts.indices }
}

/** Without accents, case and the words that say nothing. */
private fun words(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()
    .split(NOT_WORD).filter { it.isNotEmpty() && it !in FILLERS }

/** One word or two, "whats app" is the same. */
private fun squeezed(name: String) = words(name).joinToString("")

private fun wordSet(words: String) = words.split(' ').toSet()

private const val MIN_PART = 3
private val ACCENTS = Regex("\\p{Mn}+")
private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
private val FILLERS = wordSet(
    "a o as os uma the an my me meu minha meus minhas de do da dos das of para pra pro no na to on in por favor please app aplicativo " +
        "pagina page tela screen eu quero i want voce pode can could you agora now",
)
private val VERBS = wordSet(
    "abrir abre abra open launch start run iniciar inicia inicie mostrar mostra mostre show ir va vai go ver veja see trocar troca " +
        "troque mudar muda mude switch change usar usa use voltar volta volte",
)
private val BACK = wordSet("voltar volta volte back")
private val GO = wordSet("ir va go ao")
private val HOME = wordSet("inicio inicial home")
private val LAYOUT = wordSet("layout layouts leiaute")
private val NEXT = wordSet("proximo seguinte outro next other another")
private val PREVIOUS = wordSet("anterior previous last")
private val NUMBERS = listOf("1 um one primeiro first", "2 dois two segundo second", "3 tres three terceiro third").map(::wordSet)
private val PAGES = mapOf(
    Page.APPS to listOf("apps", "aplicativos"),
    Page.OPEN_APPS to listOf("open apps", "apps abertos", "aplicativos abertos", "abertos"),
    Page.SETTINGS to listOf("ajustes", "configuracoes", "settings"),
    Page.NOTIFICATIONS to listOf("avisos", "notificacoes", "notifications"),
    Page.MESSAGES to listOf("mensagens", "messages", "conversas", "conversations"),
    Page.TRIPS to listOf("viagens", "trips"),
    Page.CLUSTER to listOf("cluster", "instrumentos", "painel instrumentos", "instrument cluster"),
).flatMap { (page, names) -> names.map { it to page } }.toMap()
