package app.aaps.ui.compose.prefill

import app.aaps.core.data.model.CarbsType
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

internal class DialogPrefillTest {

    @Test
    fun `a wizard request keeps every value`() {
        val json = """{"screen":"wizard","carbs":45,"carbsType":"pizza","percentage":90,"correction":-0.3,"carbTime":15,
            "alarm":true,"useBg":true,"useTt":false,"useTrend":true,"useIob":true,"useCob":false,"profile":"Day","notes":"a/b?c&d=50% שלום"}"""

        assertThat(DialogPrefill.parseFromRoute(DialogPrefill.encodeForRoute(json))).isEqualTo(
            DialogPrefill.Wizard(
                carbs = 45, carbsType = CarbsType.PIZZA, percentage = 90, correction = -0.3, carbTime = 15, alarm = true,
                useBg = true, useTt = false, useTrend = true, useIob = true, useCob = false, profile = "Day",
                notes = "a/b?c&d=50% שלום"
            )
        )
    }

    @Test
    fun `a carbs request keeps every value`() {
        assertThat(DialogPrefill.parse("""{"screen":"carbs","carbs":20,"timeOffset":60,"duration":3,"alarm":false,"target":"eatingSoon","notes":"fat"}""")).isEqualTo(
            DialogPrefill.Carbs(carbs = 20, timeOffset = 60, duration = 3, alarm = false, target = DialogPrefill.Target.EATING_SOON, notes = "fat")
        )
    }

    @Test
    fun `values that are not given stay open`() {
        assertThat(DialogPrefill.parse("""{"screen":"wizard","carbs":10}""")).isEqualTo(DialogPrefill.Wizard(carbs = 10))
        assertThat(DialogPrefill.parse("""{"screen":"insulin","insulin":1.5}""")).isEqualTo(DialogPrefill.Insulin(insulin = 1.5))
    }

    @Test
    fun `a request that is wrong in one place is refused as a whole`() {
        listOf(
            "", "x", "[]", "{}",
            """{"screen":"food","carbs":10}""",
            """{"screen":"carbs"}""",
            """{"screen":"carbs","carbs":0}""",
            """{"screen":"carbs","carbs":-5}""",
            """{"screen":"carbs","carbs":10,"duration":11}""",
            """{"screen":"carbs","carbs":10,"duration":-1}""",
            """{"screen":"carbs","carbs":10,"timeOffset":800}""",
            """{"screen":"carbs","carbs":10,"target":"low"}""",
            """{"screen":"wizard","carbs":10,"unknown":1}""",
            """{"screen":"wizard","carbs":"10"}""",
            """{"screen":"wizard","carbs":10.5}""",
            """{"screen":"wizard","carbs":-1}""",
            """{"screen":"wizard","carbs":null}""",
            """{"screen":"wizard","carbs":10,"carbsType":"soup"}""",
            """{"screen":"wizard","carbs":10,"percentage":500}""",
            """{"screen":"wizard","carbs":10,"carbTime":90}""",
            """{"screen":"wizard","carbs":10,"useCob":true,"useIob":false}""",
            """{"screen":"wizard","carbs":10,"useTt":true,"useBg":false}""",
            """{"screen":"insulin"}""",
            """{"screen":"insulin","insulin":-1}""",
            """{"screen":"insulin","insulin":1,"carbs":10}"""
        ).forEach { assertThat(DialogPrefill.parse(it)).isNull() }
    }

    // On a bolus the pump gives, the dialog does not show the time, so nobody could see that it was moved.
    @Test
    fun `a time or an insulin type needs a record-only entry`() {
        assertThat(DialogPrefill.parse("""{"screen":"insulin","insulin":1,"timeOffset":-30}""")).isNull()
        assertThat(DialogPrefill.parse("""{"screen":"insulin","insulin":1,"insulinType":"Fiasp"}""")).isNull()
        assertThat(DialogPrefill.parse("""{"screen":"insulin","insulin":1,"recordOnly":true,"timeOffset":-30}""")).isNotNull()
    }

    @Test
    fun `a broken route argument is refused`() {
        assertThat(DialogPrefill.parseFromRoute("%%%")).isNull()
    }
}
