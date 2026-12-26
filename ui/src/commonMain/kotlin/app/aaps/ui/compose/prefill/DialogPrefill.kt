package app.aaps.ui.compose.prefill

import app.aaps.core.data.configuration.Constants
import app.aaps.core.data.model.CarbsType
import app.aaps.core.interfaces.utils.HardLimits
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.io.encoding.Base64
import kotlin.math.abs

/**
 * Values another app asks AAPS to fill into the bolus wizard, the carbs dialog or the insulin dialog.
 *
 * They only fill the fields. The user still reviews them and goes through the dialog's own OK and
 * confirmation, and the usual limits apply there.
 *
 * Parsing is strict: a request with an unknown key, a wrong type or a value out of range is refused as
 * a whole. A dialog filled with half of a suggestion looks complete and gives a different dose.
 */
sealed interface DialogPrefill {

    /** Null fields keep what the wizard starts with. The BG is left out on purpose: it follows the sensor. */
    data class Wizard(
        val carbs: Int,
        val carbsType: CarbsType? = null,
        val percentage: Int? = null,
        val correction: Double? = null,
        val carbTime: Int? = null,
        val alarm: Boolean? = null,
        val useBg: Boolean? = null,
        val useTt: Boolean? = null,
        val useTrend: Boolean? = null,
        val useIob: Boolean? = null,
        val useCob: Boolean? = null,
        val profile: String? = null,
        val notes: String? = null
    ) : DialogPrefill

    /**
     * Carbs without a bolus, now or later, all at once or spread over [duration] hours.
     * Without a [target] the dialog keeps its own choice: it ticks the hypo target when the glucose is low.
     */
    data class Carbs(
        val carbs: Int,
        val timeOffset: Int? = null,
        val duration: Int? = null,
        val alarm: Boolean? = null,
        val target: Target? = null,
        val notes: String? = null
    ) : DialogPrefill

    enum class Target(val key: String) { HYPO("hypo"), EATING_SOON("eatingSoon"), ACTIVITY("activity") }

    /** [timeOffset] and [insulinType] only exist on the dialog for a record-only entry, so only that may carry them. */
    data class Insulin(
        val insulin: Double,
        val eatingSoon: Boolean = false,
        val recordOnly: Boolean = false,
        val timeOffset: Int? = null,
        val insulinType: String? = null,
        val notes: String? = null
    ) : DialogPrefill

    companion object {

        const val SCREEN_WIZARD = "wizard"
        const val SCREEN_CARBS = "carbs"
        const val SCREEN_INSULIN = "insulin"

        private const val MAX_LENGTH = 2000
        private const val MAX_MINUTES = 12 * 60
        private const val MAX_CARB_TIME = 60

        /**
         * The dialogs of a request, the one at the back first, each with the JSON for its own route.
         *
         * A request is one dialog, or a list of the wizard and the carbs that come later than its bolus. The carbs
         * are in front: they are stored at once, while the bolus keeps AAPS busy. They must start later, and may not
         * set a target, because the wizard behind them would count both and give another dose than was suggested.
         */
        fun parseRequest(json: String): List<Pair<DialogPrefill, String>>? {
            val document = element(json) ?: return null
            val screens = (document as? JsonArray ?: listOf(document)).map { (parse(it) ?: return null) to it.toString() }
            if (document !is JsonArray) return screens
            val carbs = screens.getOrNull(1)?.first as? Carbs
            return screens.takeIf {
                it.size == 2 && it[0].first is Wizard && carbs != null && (carbs.timeOffset ?: 0) > 0 && carbs.target == null
            }
        }

        fun parse(json: String): DialogPrefill? = element(json)?.let { parse(it) }

        private fun element(json: String): JsonElement? =
            if (json.length > MAX_LENGTH) null
            else try {
                Json.parseToJsonElement(json)
            } catch (_: SerializationException) {
                null
            }

        private fun parse(element: JsonElement): DialogPrefill? {
            val document = element as? JsonObject ?: return null
            return try {
                val fields = Fields(document)
                val prefill = when (fields.string("screen")) {
                    SCREEN_WIZARD  -> wizard(fields)
                    SCREEN_CARBS   -> carbs(fields)
                    SCREEN_INSULIN -> insulin(fields)
                    else           -> null
                }
                prefill?.takeIf { fields.allRead() }
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        private fun wizard(fields: Fields): Wizard {
            val prefill = Wizard(
                carbs = fields.int("carbs") ?: 0,
                carbsType = fields.string("carbsType")?.let { name -> requireNotNull(CarbsType.entries.find { it.name.equals(name, ignoreCase = true) }) },
                percentage = fields.int("percentage"),
                correction = fields.double("correction"),
                carbTime = fields.int("carbTime"),
                alarm = fields.boolean("alarm"),
                useBg = fields.boolean("useBg"),
                useTt = fields.boolean("useTt"),
                useTrend = fields.boolean("useTrend"),
                useIob = fields.boolean("useIob"),
                useCob = fields.boolean("useCob"),
                profile = fields.string("profile"),
                notes = fields.string("notes")
            )
            require(prefill.carbs >= 0)
            require(prefill.percentage == null || prefill.percentage.toDouble() in Constants.WIZARD_PERCENTAGE_RANGE)
            require(prefill.carbTime == null || abs(prefill.carbTime) <= MAX_CARB_TIME)
            // The wizard ties these together: COB needs IOB, and the temp target needs the BG
            require(!(prefill.useCob == true && prefill.useIob == false))
            require(!(prefill.useTt == true && prefill.useBg == false))
            return prefill
        }

        private fun carbs(fields: Fields): Carbs {
            val prefill = Carbs(
                carbs = requireNotNull(fields.int("carbs")),
                timeOffset = fields.int("timeOffset"),
                duration = fields.int("duration"),
                alarm = fields.boolean("alarm"),
                target = fields.string("target")?.let { key -> requireNotNull(Target.entries.find { it.key == key }) },
                notes = fields.string("notes")
            )
            // A negative amount removes carbs on board, which is not something to suggest from outside
            require(prefill.carbs > 0)
            require(prefill.timeOffset == null || abs(prefill.timeOffset) <= MAX_MINUTES)
            require(prefill.duration == null || prefill.duration in 0..HardLimits.MAX_CARBS_DURATION_HOURS.toInt())
            return prefill
        }

        private fun insulin(fields: Fields): Insulin {
            val prefill = Insulin(
                insulin = requireNotNull(fields.double("insulin")),
                eatingSoon = fields.boolean("eatingSoon") ?: false,
                recordOnly = fields.boolean("recordOnly") ?: false,
                timeOffset = fields.int("timeOffset"),
                insulinType = fields.string("insulinType"),
                notes = fields.string("notes")
            )
            require(prefill.insulin >= 0.0)
            require(prefill.recordOnly || (prefill.timeOffset == null && prefill.insulinType == null))
            require(prefill.timeOffset == null || abs(prefill.timeOffset) <= MAX_MINUTES)
            return prefill
        }

        // The navigation library reads '/', '?', '&' and '%' in a route, and a note can hold any of them.
        fun encodeForRoute(json: String): String = Base64.UrlSafe.encode(json.encodeToByteArray())

        fun parseFromRoute(argument: String): DialogPrefill? = try {
            parse(Base64.UrlSafe.decode(argument).decodeToString())
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** Reads typed values and remembers which keys were read, so that an unknown one can be refused. */
    private class Fields(private val document: JsonObject) {

        private val read = mutableSetOf<String>()

        fun int(key: String): Int? = primitive(key)?.let { requireNotNull(it.takeIf { !it.isString }?.intOrNull) }
        fun double(key: String): Double? =
            primitive(key)?.let { requireNotNull(it.takeIf { !it.isString }?.doubleOrNull?.takeIf { value -> value.isFinite() }) }
        fun boolean(key: String): Boolean? = primitive(key)?.let { requireNotNull(it.takeIf { !it.isString }?.booleanOrNull) }
        fun string(key: String): String? = primitive(key)?.let { requireNotNull(it.takeIf { it.isString }).content }

        fun allRead(): Boolean = document.keys == read

        private fun primitive(key: String): JsonPrimitive? {
            val element = document[key] ?: return null
            read += key
            require(element is JsonPrimitive && element !is JsonNull)
            return element
        }
    }
}
