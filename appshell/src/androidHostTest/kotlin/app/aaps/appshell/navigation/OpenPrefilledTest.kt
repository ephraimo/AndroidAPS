package app.aaps.appshell.navigation

import android.content.Context
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.test.core.app.ApplicationProvider
import app.aaps.core.interfaces.protection.ProtectionCheck
import app.aaps.core.interfaces.protection.ProtectionResult
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which dialogs a request from another app leaves on the back stack: a dialog left from an old one would show old advice. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OpenPrefilledTest {

    private var outcome = ProtectionResult.GRANTED
    private val protectionCheck: ProtectionCheck = mock<ProtectionCheck>().apply {
        whenever(requestProtection(any(), any())).thenAnswer { invocation ->
            @Suppress("UNCHECKED_CAST")
            (invocation.arguments[1] as (ProtectionResult) -> Unit)(outcome)
        }
    }

    private val navController = NavHostController(ApplicationProvider.getApplicationContext<Context>()).apply {
        navigatorProvider.addNavigator(ComposeNavigator())
        graph = createGraph(startDestination = AppRoute.Main.route) {
            listOf(AppRoute.Main, AppRoute.PrefilledWizardDialog, AppRoute.PrefilledCarbsDialog, AppRoute.PrefilledInsulinDialog)
                .forEach { composable(it.route) {} }
        }
    }

    private val sut = ElementNavigator(
        navController = navController, mainViewModel = mock(), activePlugin = mock(), protectionCheck = protectionCheck,
        configBuilder = mock(), dexcomBoyda = mock(), onOpenCgmApp = {}, onExit = {}, onRequestDirectoryAccess = {}, onOpenUrl = {}
    )

    /** From the front to the back. */
    private fun shown(): List<String?> = buildList {
        do add(navController.currentDestination?.route) while (navController.previousBackStackEntry != null && navController.popBackStack())
    }

    @Test
    fun `the later carbs are in front of the wizard`() {
        assertThat(sut.openPrefilled("[$WIZARD,$CARBS]")).isTrue()

        assertThat(shown()).containsExactly(AppRoute.PrefilledCarbsDialog.route, AppRoute.PrefilledWizardDialog.route, AppRoute.Main.route).inOrder()
    }

    @Test
    fun `a new request replaces both dialogs of the last one`() {
        sut.openPrefilled("[$WIZARD,$CARBS]")
        sut.openPrefilled(CARBS)

        assertThat(shown()).containsExactly(AppRoute.PrefilledCarbsDialog.route, AppRoute.Main.route).inOrder()
    }

    @Test
    fun `a refused request changes nothing`() {
        sut.openPrefilled(WIZARD)

        assertThat(sut.openPrefilled("[$CARBS,$WIZARD]")).isFalse()
        outcome = ProtectionResult.DENIED
        sut.openPrefilled(CARBS)

        assertThat(shown()).containsExactly(AppRoute.PrefilledWizardDialog.route, AppRoute.Main.route).inOrder()
    }

    private companion object {

        const val WIZARD = """{"screen":"wizard","carbs":45}"""
        const val CARBS = """{"screen":"carbs","carbs":20,"timeOffset":60}"""
    }
}
