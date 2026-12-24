package dev.cpsaul.noticias.network

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkStateTest {
    @Test
    fun withoutNetworkOrInternetItIsOffline() {
        assertEquals(NetworkState.NONE, NetworkState.of(hasNetwork = false, hasInternet = null, validated = null))
        assertEquals(NetworkState.NONE, NetworkState.of(hasNetwork = true, hasInternet = false, validated = false))
    }

    @Test
    fun wifiNotYetConfirmedIsConnectedButNotValidated() {
        assertEquals(NetworkState.CONNECTED, NetworkState.of(hasNetwork = true, hasInternet = true, validated = false))
        assertEquals(NetworkState.VALIDATED, NetworkState.of(hasNetwork = true, hasInternet = true, validated = true))
    }

    @Test
    fun whenAndroidSaysNothingItCountsAsOnline() {
        assertEquals(NetworkState.VALIDATED, NetworkState.of(hasNetwork = true, hasInternet = null, validated = null))
    }
}
