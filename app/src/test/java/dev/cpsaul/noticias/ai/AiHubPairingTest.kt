package dev.cpsaul.noticias.ai

import dev.cpsaul.conectoria.ConsentReason
import dev.cpsaul.conectoria.FakeNucleoIaClient
import dev.cpsaul.conectoria.NucleoAvailability
import dev.cpsaul.conectoria.NucleoIaClient
import dev.cpsaul.conectoria.NucleoInfo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** AiHub solo cuenta como conectada si `info()` lo confirma; si no responde, se dice y se ofrece conectar. */
class AiHubPairingTest {

    private fun clientWhoseInfoFails(fake: FakeNucleoIaClient): NucleoIaClient = object : NucleoIaClient by fake {
        override suspend fun info(): NucleoInfo = throw java.io.IOException("servicio no enlazado")
    }

    @Test
    fun beforeAskingInfo_aiHubIsNotConsideredPaired() {
        val connector = DefaultAiHubConnector(FakeNucleoIaClient(NucleoAvailability.Ready))
        assertFalse(connector.isPaired())
        assertTrue(connector.unavailableReason()!!.contains("no está conectada"))
    }

    @Test
    fun infoConfirms_thenPaired() = runBlocking {
        val connector = DefaultAiHubConnector(FakeNucleoIaClient(NucleoAvailability.Ready))
        assertTrue(connector.refreshInfo())
        assertTrue(connector.isPaired())
        assertTrue(connector.checkHealth())
        assertNull(connector.unavailableReason())
    }

    @Test
    fun infoFails_notPaired_andTheReasonSaysSo() = runBlocking {
        val connector = DefaultAiHubConnector(clientWhoseInfoFails(FakeNucleoIaClient(NucleoAvailability.Ready)))
        assertFalse(connector.refreshInfo())
        assertFalse(connector.isPaired())
        assertFalse(connector.checkHealth())
        assertEquals("servicio no enlazado", connector.lastInfoError)
        assertTrue(connector.unavailableReason()!!.contains("AiHub no responde"))
    }

    @Test
    fun needsConsent_asksToConnect() = runBlocking {
        val fake = FakeNucleoIaClient(NucleoAvailability.NeedsConsent(ConsentReason.NOT_PAIRED))
        val connector = DefaultAiHubConnector(fake)
        connector.refreshInfo()
        assertFalse(connector.isPaired())
        assertTrue(connector.unavailableReason()!!.contains("Conéctala"))
    }
}
