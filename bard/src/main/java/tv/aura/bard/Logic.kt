package tv.aura.bard


enum class Kind { HEADING, TEXT, BULLET, NUMBERED }
data class Block(val kind: Kind, val text: String, val marker: String = "")
data class Answer(val blocks: List<Block>, val wantsImages: Boolean)

const val IMAGES_MARKER = "[[images]]"

private val numbered = Regex("""^(\d+\.)\s+(.*)""")

fun parseAnswer(raw: String): Answer {
    val blocks = raw.replace(IMAGES_MARKER, "").lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
        val number = numbered.find(line)
        when {
            line.startsWith("#") -> Block(Kind.HEADING, line.trimStart('#').trim())
            line.startsWith("* ") || line.startsWith("- ") -> Block(Kind.BULLET, line.drop(2).trim(), "•")
            number != null -> Block(Kind.NUMBERED, number.groupValues[2], number.groupValues[1])
            else -> Block(Kind.TEXT, line)
        }
    }
    return Answer(blocks, IMAGES_MARKER in raw)
}

/** A failure with a message fit to show on screen. */
class Trouble(message: String) : Exception(message)

data class Found(val text: String, val images: List<String>)

/** What the model wants to tell the user, and what it wants looked up. */
data class SearchStep(val say: String, val query: String)

fun searchStep(reply: String): SearchStep? {
    val lines = reply.replace("**", "").lines().map { it.trim() }.filter { it.isNotEmpty() }
    val say = lines.firstOrNull()?.takeIf { it.startsWith("SAY:") }
    val search = lines.getOrNull(if (say == null) 0 else 1)?.takeIf { it.startsWith("SEARCH:") } ?: return null
    val query = search.removePrefix("SEARCH:").trim()
    return if (query.isEmpty()) null else SearchStep(say?.removePrefix("SAY:")?.trim().orEmpty(), query)
}

data class Reply(val reply: String, val images: List<String>, val action: Command? = null)

/** The model's "DO: ..." line, for commands said in ways [parseCommand] does not know. */
fun tvAction(reply: String): Command? {
    val line = reply.trim()
    if (!line.startsWith("DO:") || '\n' in line) return null
    // Removing and installing apps only happens on the person's own plain words.
    val command = parseCommand(line.removePrefix("DO:"))
    // Likewise the robot is never set off on the model's word alone: every choice is asked, then confirmed.
    if (command is Command.Clean) return Command.Clean(Clean(), room = command.room)
    return command?.takeIf { it !is Command.Uninstall && it !is Command.Install }
}

private const val MAX_SEARCHES = 3

/**
 * Lets the model search as often as it needs, up to three times. [ask] gets the notes gathered so far
 * and whether another search is allowed.
 */
fun converse(
    ask: (notes: String, maySearch: Boolean) -> String,
    search: (String) -> Found,
    say: (String) -> Unit,
): Reply {
    var notes = ""
    var images = emptyList<String>()
    var searches = 0
    while (true) {
        val maySearch = searches < MAX_SEARCHES
        val reply = ask(notes, maySearch)
        // Only before any search, so nothing read on the web can work the TV.
        val step = searchStep(reply) ?: return Reply(reply, images, if (searches == 0) tvAction(reply) else null)
        if (!maySearch) throw Trouble("I couldn’t find that. Try asking another way.")
        searches++
        say(step.say)
        notes += "\n\nSearch $searches: ${step.query}\n" + try {
            val found = search(step.query)
            images = found.images + images // the latest search is the most on-target
            found.text
        } catch (e: Trouble) {
            "This search failed: ${e.message}"
        }
    }
}

/** Splits on **bold** pairs; the Boolean says whether the piece is bold. An unpaired ** stays as text. */
fun spans(text: String): List<Pair<String, Boolean>> {
    val parts = text.split("**")
    if (parts.size % 2 == 0) return listOf(text to false)
    return parts.mapIndexed { i, s -> s to (i % 2 == 1) }.filter { it.first.isNotEmpty() }
}

const val maxDurationMs = 10_000L
const val silenceAfterSpeechMs = 2_000L
private const val giveUpMs = 3_000L // nobody spoke at all
private const val chunkMs = 100L

/** Decides when to stop recording. Fed the loudest sample of each 100 ms of audio. */
class SpeechEnd {
    var heard = false
        private set
    var loudest = 0
        private set
    private var chunks = 0
    private var quiet = 0

    fun feed(peak: Int): Boolean {
        chunks++
        loudest = maxOf(loudest, peak)
        // TV or room noise can be well above silence, so it is also judged against the voice heard so far.
        if (peak > maxOf(1200, loudest / 4)) { heard = true; quiet = 0 } else quiet++
        return chunks * chunkMs >= maxDurationMs ||
            (heard && quiet * chunkMs >= silenceAfterSpeechMs) ||
            (!heard && chunks * chunkMs >= giveUpMs)
    }
}

/** The answer as it should be read out: no markdown symbols. */
fun spokenText(raw: String): String =
    parseAnswer(raw).blocks.joinToString("\n") { it.text.replace("**", "") }

/**
 * Cuts speech into short pieces, so each arrives from the voice service quickly. The first sentence goes
 * alone, to be heard soonest.
 */
fun speechChunks(text: String, max: Int = 200): List<String> {
    val sentences = text.split(Regex("(?<=[.!?।])\\s+|\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
    val chunks = mutableListOf<String>()
    for (sentence in sentences) {
        if (chunks.size > 1 && chunks.last().length + 1 + sentence.length <= max) {
            chunks[chunks.lastIndex] = chunks.last() + " " + sentence
        } else chunks += sentence
    }
    return chunks
}

/** Which voice can read this, judged by the script it is written in. */
fun spokenLanguage(text: String): String = when {
    text.any { it in '\u0C00'..'\u0C7F' } -> "te-IN"
    text.any { it in '\u0900'..'\u097F' } -> "hi-IN"
    else -> "en-GB"
}
