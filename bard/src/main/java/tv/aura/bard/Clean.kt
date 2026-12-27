package tv.aura.bard

/**
 * What to clean with. Null means not said yet. The numbers are the S10's own: mode 0 vacuum, 1 both, 2 mop;
 * suction 0 silent, 1 standard, 2 strong, 3 turbo; water 0 low, 1 medium, 2 high.
 */
data class Clean(val mode: Int? = null, val suction: Int? = null, val water: Int? = null, val misses: Int = 0) {
    val sucks get() = mode != 2
    val mops get() = mode != 0
}

val USUAL_CLEAN = Clean(mode = 1, suction = 2, water = 2)

/** What Jarvis does next while he is being told how to clean. */
sealed interface CleanStep {
    data class Ask(val clean: Clean, val say: String) : CleanStep
    data class Start(val clean: Clean) : CleanStep
    data class Drop(val say: String) : CleanStep
    /** The person has moved on to something else. */
    data object Leave : CleanStep
}

private val modes = listOf("vacuum only", "vacuum and mop", "mop only")
private val suctions = listOf("silent", "standard", "strong", "turbo")
private val waters = listOf("low", "medium", "high")

fun describe(clean: Clean) = listOfNotNull(
    "the whole house", clean.mode?.let(modes::get),
    clean.suction?.takeIf { clean.sucks }?.let { "${suctions[it]} suction" },
    clean.water?.takeIf { clean.mops }?.let { "${waters[it]} water" },
).joinToString(", ")

private fun missing(clean: Clean): String? = when {
    clean.mode == null -> "Shall I vacuum, mop, or both, Sir? Or say the usual."
    clean.sucks && clean.suction == null -> "Which suction: silent, standard, strong or turbo?"
    clean.mops && clean.water == null -> "How much water: low, medium or high?"
    else -> null
}

fun question(clean: Clean) = CleanStep.Ask(clean, missing(clean) ?: "That is ${describe(clean)}. Shall I start?")

private const val SUCTION = "(silent|quiet|standard|normal|strong|medium|turbo|max|maximum)"
private val waterWords = Regex("(?:(?:and|with|on|at) )?\\b(low|medium|mid|high) water(?: level)?\\b|(?:(?:and|with) )?\\bwater(?: level)?(?: (?:on|at|to))? (low|medium|mid|high)\\b")
private val suctionWords = Regex("(?:(?:and|with|on|in|at) )?\\b$SUCTION (?:suction|power|mode)\\b|(?:(?:and|with) )?\\bsuction(?: (?:on|at|to))? $SUCTION\\b|(?:on|in|at) (turbo|silent|strong|standard)\\b")
private val both = Regex("\\bboth\\b|\\b(?:vacuum|sweep)(?:ing)? (?:and|then|plus) mop(?:ping)?\\b|\\bmop(?:ping)? and (?:vacuum|sweep)(?:ing)?\\b")

private fun suction(word: String) = when (word) {
    "silent", "quiet" -> 0
    "standard", "normal" -> 1
    "strong", "medium" -> 2
    "turbo", "max", "maximum" -> 3
    else -> null
}
private fun water(word: String) = when (word) { "low" -> 0; "medium", "mid" -> 1; "high" -> 2; else -> null }
private fun MatchResult.word() = groupValues.drop(1).first { it.isNotEmpty() }

/** The whole of [text] as an order to clean, or null. [text] is plain lower-case words. */
internal fun parseClean(text: String): Command.Clean? {
    if (rooms.matches(text)) return Command.Clean(Clean(), room = true)
    val dry = text.replace(waterWords, " ")
    val water = waterWords.find(text)?.let { water(it.word()) }
    val suction = suctionWords.find(dry)?.let { suction(it.word()) }
    val left = dry.replace(suctionWords, " ").replace(Regex(" +"), " ").trim().removeSuffix(" and")
    if (usual.matches(left)) return Command.Clean(USUAL_CLEAN.copy(suction = suction ?: USUAL_CLEAN.suction, water = water ?: USUAL_CLEAN.water), whole = true)
    if (machine.matches(left)) return Command.Clean(Clean(null, suction, water))
    val work = (job.matchEntire(left) ?: chore.matchEntire(left))?.groupValues?.get(1) ?: return null
    // "Vacuum the house" is how people say any cleaning, so the mode is still asked.
    val mode = if (both.containsMatchIn(work)) 1 else if (work.startsWith("mop")) 2 else null
    return Command.Clean(Clean(mode, suction, water))
}

private const val WORK = "(clean(?:ing|up)?|(?:vacuum|sweep|mop)(?:ing)?(?: (?:and|then) (?:vacuum|sweep|mop)(?:ing)?)?)"
private const val PLACE = "(?:the |my |our )?(?:whole |entire )?(?:house|home|flat|floors?|place)"
private val usual = Regex("(?:(?:start|run|do|begin) )?(?:the |my |our )?(?:usual|normal) (?:clean(?:ing|up)?|vacuum(?:ing)?)|(?:start|run) $ROBOT (?:on|with|for|in) (?:the |my )?usual(?: settings| mode)?")
private val machine = Regex("(?:start|run|begin|turn on|switch on) $ROBOT(?: cleaning)?|tell $ROBOT to (?:start|clean)(?: cleaning)?(?: $PLACE)?")
private val job = Regex("(?:start|begin|do) (?:the |a |some )?$WORK(?: $PLACE)?")
private val chore = Regex("$WORK $PLACE")
private const val ROOM = "(?:(?:master |guest |kids |living |dining |bed|bath|wash|\\w+ s )?room|kitchen|hall|bedroom|bathroom|balcony|study|office)s?"
private val rooms = Regex("(?:clean|vacuum|sweep|mop|vacuum and mop) (?:the |my |our )?$ROOM(?: and (?:the )?$ROOM)*")

private val yes = Regex("(?:yes|yeah|yep|sure|ok|okay|go ahead|start(?: it)?|do it|please do|correct|right|haan?|ji|theek hai)(?: (?:sir|jarvis|please|start(?: it)?|go ahead|do it))*")
private val no = Regex("(?:no|nope|cancel|stop|never ?mind|don t|do not|leave it|forget it|nahi|nahin|not now)(?: .*)?")
private val yesIn = setOf("हाँ", "हां", "हा", "जी", "जी हाँ", "ठीक है", "అవును", "సరే")
private val noIn = setOf("नहीं", "नही", "रहने दो", "వద్దు", "లేదు")

/** What [said] means while [clean] is being settled. */
fun hear(clean: Clean, said: String): CleanStep {
    val own = said.trim().trimEnd('.', '!', '।', ',')
    val text = plain(said)
    if (own in noIn || no.matches(text)) return CleanStep.Drop("Very well, Sir. I have not started it.")
    val settled = missing(clean) == null
    if (settled && (own in yesIn || yes.matches(text))) return CleanStep.Start(clean)
    if (Regex("(?:do |start )?(?:the |my )?usual(?: one| settings| clean(?:ing|up)?)?").matches(text)) return question(USUAL_CLEAN)
    // "Pause the video" and the like: the person has moved on. An order to clean is still about this.
    val other = parseCommand(said)
    if (other != null && other !is Command.Clean) return CleanStep.Leave
    val words = text.split(' ')
    if (words.size > 6) return CleanStep.Leave
    // A bare "medium" answers whatever was just asked.
    val askedSuction = clean.mode != null && clean.sucks && clean.suction == null
    val askedWater = clean.mode != null && clean.mops && clean.water == null && !askedSuction
    val now = clean.copy(
        mode = when {
            both.containsMatchIn(text) -> 1
            "mop" in words || "mopping" in words -> 2
            "vacuum" in words || "vacuuming" in words || "sweep" in words -> 0
            else -> clean.mode
        },
        suction = suctionWords.find(text.replace(waterWords, " "))?.let { suction(it.word()) }
            ?: words.firstNotNullOfOrNull { word -> suction(word).takeIf { askedSuction || (settled && word in suctions) } } ?: clean.suction,
        water = waterWords.find(text)?.let { water(it.word()) }
            ?: words.firstNotNullOfOrNull { word -> water(word).takeIf { askedWater } } ?: clean.water,
        misses = 0,
    )
    if (now != clean.copy(misses = 0)) return question(now)
    if (clean.misses > 0) return CleanStep.Drop("I did not catch that, Sir, so I have not started the vacuum.")
    return CleanStep.Ask(clean.copy(misses = 1), "Sorry, Sir. " + question(clean).say)
}
