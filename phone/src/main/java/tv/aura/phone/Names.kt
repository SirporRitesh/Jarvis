package tv.aura.phone

// Whom a spoken name means. Speech often spells a name as another word, so names are compared by sound too.

data class Number(val number: String, val label: String, val main: Boolean = false)
/** [saved] by the owner, rather than added by an app such as WhatsApp. */
data class Person(val name: String, val numbers: List<Number>, val saved: Boolean = true)

sealed interface Found {
    /** Not [sure] means it only sounds alike, so it is asked first. */
    data class One(val person: Person, val sure: Boolean) : Found
    data class Many(val people: List<Person>) : Found
    data object None : Found
}

private val family = mapOf(
    "mummy" to setOf("mom", "mum", "mommy", "mumma", "mama", "mamma", "mother", "maa"),
    "papa" to setOf("dad", "daddy", "father", "pappa", "poppa", "pop"),
)

internal fun letters(name: String) =
    name.lowercase().replace(Regex("['’]s?\\b"), "").replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), " ").trim()

/** Roughly how [name] sounds: its consonants, with those that are heard alike made the same. */
internal fun sound(name: String): String {
    var text = letters(name).replace(" ", "")
    // Initials are said letter by letter: CC is heard as "see see".
    if (text.length in 2..3 && text.none { it in "aeiouy" }) text = text.map { "${it}i" }.joinToString("")
    text = text.replace("ph", "f").replace("sh", "s").replace("ch", "j").replace("x", "ks")
        .replace(Regex("c(?=[eiy])"), "s").replace('c', 'k').replace('q', 'k').replace('w', 'v').replace('z', 's')
        .replace(Regex("(.)\\1+"), "$1")
    return text.take(1).replace(Regex("[aeiouy]"), "a") + text.drop(1).replace(Regex("[aeiouyh]"), "")
}

/** Everyone in [people] called [name]: those with exactly that name, or else those with it among their names. */
private fun named(name: String, people: List<Person>): List<Person> {
    val words = letters(name).split(' ')
    return people.filter { letters(it.name) == letters(name) }
        .ifEmpty { people.filter { letters(it.name).split(' ').containsAll(words) } }
}

/** [often] are the people called most, who win over a stranger whose name only sounds alike. */
fun find(heard: String, people: List<Person>, often: List<String>): Found {
    val said = letters(heard)
    if (said.isEmpty()) return Found.None
    val saved = people.filter { it.saved }
    val close = often.firstOrNull { letters(it) == said } ?: often.firstOrNull { said in family[letters(it)].orEmpty() }
    // WhatsApp and the like add people the owner never saved, so those count only if nobody saved fits.
    for (group in listOf(saved, people)) {
        val fits = group.filter { letters(it.name) == said }.ifEmpty { close?.let { named(it, group) }.orEmpty() }.ifEmpty { named(said, group) }
        if (fits.isNotEmpty()) return pick(fits, sure = true)
    }
    often.firstOrNull { sound(it) == sound(said) }?.let { name -> named(name, saved).ifEmpty { named(name, people) } }
        ?.takeIf { it.isNotEmpty() }?.let { return pick(it, sure = true) }
    val alike = people.filter { person -> sound(person.name) == sound(said) || letters(person.name).split(' ').any { sound(it) == sound(said) } }
    return if (alike.isEmpty()) Found.None else pick(alike.sortedByDescending { it.saved }.take(4), sure = false)
}

private fun pick(found: List<Person>, sure: Boolean) = found.singleOrNull()?.let { Found.One(it, sure) } ?: Found.Many(found)

/** Contacts can hold one person several times, from several accounts. */
fun merge(people: List<Person>): List<Person> = people.groupBy { letters(it.name) }.filterKeys { it.isNotEmpty() }.values.map { same ->
    val numbers = same.flatMap { it.numbers }.groupBy { it.number.filter(Char::isDigit).takeLast(10) }.values
        .map { copies -> copies.firstOrNull { it.main } ?: copies.first() }
    Person(same.first().name, numbers, same.any { it.saved })
}.filter { it.numbers.isNotEmpty() }

private val places = listOf("first", "second", "third", "fourth")

/** Which of [options] an [answer] to "which one?" means, or null. */
fun choice(answer: String, options: List<String>): Int? {
    val said = letters(answer)
    val words = said.split(' ')
    places.indexOfFirst { it in words }.takeIf { it in options.indices }?.let { return it }
    options.indexOfFirst { letters(it) == said }.takeIf { it >= 0 }?.let { return it }
    // Whatever sets one apart is enough: "Sharma" of Rahul Sharma and Rahul Verma.
    val fits = options.indices.filter { i -> letters(options[i]).split(' ').any { part ->
        words.any { it == part || (it.length > 2 && sound(it) == sound(part)) } && options.count { part in letters(it).split(' ') } == 1 } }
    return fits.singleOrNull()
}
