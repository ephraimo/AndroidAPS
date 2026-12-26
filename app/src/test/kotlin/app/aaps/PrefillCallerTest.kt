package app.aaps

import android.content.pm.PackageManager
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock

class PrefillCallerTest {

    private fun packageManager(signed: Boolean) = mock<PackageManager> {
        on { hasSigningCertificate(eq(LINK_APP), any(), eq(PackageManager.CERT_INPUT_SHA256)) } doReturn signed
    }

    @Test
    fun `only the link app with its own signature is trusted`() {
        assertThat(PrefillCaller.isTrusted(LINK_APP, packageManager(signed = true))).isTrue()
        assertThat(PrefillCaller.isTrusted(LINK_APP, packageManager(signed = false))).isFalse()
        assertThat(PrefillCaller.isTrusted("com.example.other", packageManager(signed = true))).isFalse()
        assertThat(PrefillCaller.isTrusted(null, packageManager(signed = true))).isFalse()
    }

    private companion object {

        const val LINK_APP = "io.github.aapswizard.link"
    }
}
