package tv.aura.bard

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Free tier: the bigger Flash models allow only 20 requests a day, so the light one does everything.
private const val MODEL = "gemini-3.5-flash-lite"

object Api {
    fun transcribe(wav: ByteArray): String = gemini(null, listOf("user" to buildJsonObject {
        putJsonObject("inline_data") {
            put("mime_type", "audio/wav")
            put("data", Base64.encodeToString(wav, Base64.NO_WRAP))
        }
    }, "user" to text(
        "Write down exactly what is said. It is English, Hindi or Telugu, possibly mixed; " +
            "use each language's own script. Reply with the words only. If nobody speaks, reply NOTHING.")))
        .trim().let { if (it == "NOTHING") "" else it }

    fun search(query: String): Found {
        val reply = post("https://api.tavily.com/search", "Authorization", "Bearer ${BuildConfig.TAVILY_API_KEY}",
            buildJsonObject {
                put("query", query.take(390))
                put("max_results", 6)
                put("search_depth", "advanced") // 2 credits, but fixtures and timings are often missed without it
                put("include_images", true)
            }, "Search")
        val results = reply["results"]?.jsonArray.orEmpty().joinToString("\n\n") {
            val r = it.jsonObject
            "${r["title"]?.jsonPrimitive?.content}\n${r["content"]?.jsonPrimitive?.content?.take(1800)}"
        }
        val images = reply["images"]?.jsonArray.orEmpty().map { it.jsonPrimitive.content }
        return Found(results, images)
    }

    /** Either the answer, or "SAY: ... / SEARCH: ..." when [maySearch]; see [searchStep]. */
    fun answer(history: List<Pair<String, String>>, question: String, notes: String, maySearch: Boolean): String {
        val now = LocalDateTime.now(ZoneId.of("Asia/Kolkata"))
            .format(DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, h:mm a", Locale.ENGLISH))
        val system = """
            You are Jarvis, a warm, sharp AI assistant on a family TV. It is $now IST.
            The family lives in Ravet, Pune. Use that for weather and local things unless another place is named.

            How to answer:
            - Talk like a good general AI assistant, in natural sentences, never a bare yes, no or number
              when more would help. Work out why they are asking and cover that without being asked.
            - Example: asked whether a player has a match today and he does not, say so and go straight on
              to the next one: date, both teams, tournament, venue, start time in IST.
            - Include date, time and venue yourself; never offer to look up something the answer needs. Search for it.
            - End with one short, specific offer of what you could look up next, when there is a useful one.
              Skip it after greetings and small talk.
            - Stay readable from a sofa: usually two to six sentences, or a short list.
            - Never state weather, temperature, scores, prices or news you have not searched for in this chat.
            - Greet back when greeted, briefly. Do not explain their own words to them.
            - Address the person as "Sir" now and then, in the polished manner of a butler, not in every
              sentence. Never use a name for them. Your replies are read aloud, so write as you would speak.
            - Answer in the language of the question.

            Indian standards always: times in IST, 12-hour (convert from other zones); dates like
            "26 December"; money in ₹ with lakh and crore (convert foreign prices roughly and say so);
            km, kg, °C; Indian English spelling; cricket and Indian context where it is ambiguous.

            Formatting: only ## headings, - bullets and **bold**. No tables, no links.
            If pictures would really help (a person, place, animal or thing), end with the line $IMAGES_MARKER.
        """.trimIndent()
        val searching = if (maySearch) """

            Searching: for anything current or local, anything you are unsure of, or when pictures would help,
            reply with exactly these two lines and nothing else:
            SAY: <one short natural line telling him what you are doing, in their language, e.g. "Let me check his schedule.">
            SEARCH: <a standalone web query>
            Read the results you get. If they miss something you need (such as a venue or time), search again
            with a better query, and make the SAY line reflect that, e.g. "That didn't have the timing, let me
            try another way."
            For "next" or "upcoming" things: search the team's or event's full fixture list, not only the person.
            Before answering, compare every dated item you found and take the earliest one on or after today,
            tomorrow included. If the list may have gaps before that date, search again. Never state a date,
            venue or time the results do not show.
            Small talk, maths and settled general knowledge need no search.
        """.trimIndent() else "\n\nNo more searches. Answer with what you have and be honest about any gap."
        val turns = history.flatMap { listOf("user" to text(it.first), "model" to text(it.second)) }
        val asked = if (notes.isEmpty()) question else
            "Question: $question\n\nToday is $now IST, so only that date is \"today\". " +
                "What your searches have returned so far:$notes"
        val messages = turns + ("user" to text(asked))
        // Reading search results needs care: with long thinking the light model gets fixtures and dates right.
        return gemini(system + searching, messages, careful = notes.isNotEmpty())
    }

    fun image(url: String): Bitmap? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 5000
        c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "Bard-TV/0.1")
        val bytes = c.inputStream.use { it.readNBytes(6_000_000) }
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        var sample = 1
        while (size.outWidth / (sample * 2) >= 352) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (e: Exception) {
        null // pictures are best effort
    }

    private fun text(value: String) = buildJsonObject { put("text", value) }

    /** Parts that share a role in a row are sent as one message. */
    private fun gemini(system: String?, parts: List<Pair<String, JsonObject>>, careful: Boolean = false): String {
        val messages = mutableListOf<Pair<String, MutableList<JsonObject>>>()
        for ((role, part) in parts) {
            if (messages.lastOrNull()?.first != role) messages += role to mutableListOf<JsonObject>()
            messages.last().second += part
        }
        val body = buildJsonObject {
            if (system != null) putJsonObject("system_instruction") { putJsonArray("parts") { add(text(system)) } }
            if (careful) putJsonObject("generationConfig") {
                putJsonObject("thinkingConfig") { put("thinkingLevel", "high") }
            }
            putJsonArray("contents") {
                for ((role, list) in messages) add(buildJsonObject {
                    put("role", role)
                    putJsonArray("parts") { list.forEach { add(it) } }
                })
            }
        }
        val reply = post("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent",
            "x-goog-api-key", BuildConfig.GEMINI_API_KEY, body, "Gemini")
        val out = reply["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("content")?.jsonObject?.get("parts")?.jsonArray
            ?.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.content.orEmpty() }
        if (out.isNullOrBlank()) throw Trouble("Gemini sent no answer. Try asking another way.")
        return out
    }

    private fun post(url: String, header: String, key: String, body: JsonObject, who: String): JsonObject = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 10_000
        c.readTimeout = 60_000
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty(header, key)
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        when (val code = c.responseCode) {
            200 -> Json.parseToJsonElement(c.inputStream.bufferedReader().readText()).jsonObject
            429, 432 -> throw Trouble("$who's free limit is used up for now. Try again later.")
            401, 403 -> throw Trouble("$who did not accept the key.")
            else -> throw Trouble("$who had a problem (error $code).")
        }
    } catch (e: IOException) {
        throw Trouble("Can't reach $who. Check the internet connection.")
    }
}
