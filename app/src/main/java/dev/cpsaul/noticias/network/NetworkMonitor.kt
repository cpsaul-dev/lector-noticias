package dev.cpsaul.noticias.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/** Qué red tiene el móvil ahora (1.34.0). */
enum class NetworkState {
    /** Sin red: modo avión, sin cobertura o red bloqueada para la app. No se pide nada a internet. */
    NONE,

    /** Conectado, pero Android aún no confirma que haya internet (wifi recién unida o sin salida). */
    CONNECTED,

    /** Conectado y con internet confirmado por Android. */
    VALIDATED;

    companion object {
        /**
         * [hasInternet] y [validated] son null si Android no dice nada de esa red: en la duda se da por
         * conectada, para no dejar la app sin conexión por error.
         */
        fun of(hasNetwork: Boolean, hasInternet: Boolean?, validated: Boolean?): NetworkState = when {
            !hasNetwork || hasInternet == false -> NONE
            validated == false -> CONNECTED
            else -> VALIDATED
        }
    }
}

/** Mira la red del móvil. [states] solo escucha mientras alguien lo recoge (la app en pantalla). */
class NetworkMonitor(context: Context) {
    private val manager: ConnectivityManager? =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    /**
     * Lo último que avisó Android mientras se escucha. Manda sobre la consulta directa: justo al cambiar
     * de red, `activeNetwork` puede ir por detrás del aviso y la app se quedaba en «sin conexión».
     */
    @Volatile
    private var observed: NetworkState? = null

    fun current(): NetworkState = observed ?: query()

    private fun query(): NetworkState {
        val cm = manager ?: return NetworkState.VALIDATED
        return runCatching {
            val network = cm.activeNetwork
            stateOf(network != null, network?.let { cm.getNetworkCapabilities(it) })
        }.getOrDefault(NetworkState.VALIDATED)
    }

    fun isOnline(): Boolean = current() != NetworkState.NONE

    /** Con datos móviles (o una red de pago): las descargas grandes piden permiso antes. */
    fun isMetered(): Boolean = runCatching { manager?.isActiveNetworkMetered }.getOrNull() ?: true

    val states: Flow<NetworkState> = callbackFlow {
        val cm = manager
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var blocked = false
            private var last = query()

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                last = stateOf(true, networkCapabilities)
                publish()
            }

            override fun onLost(network: Network) {
                last = NetworkState.NONE
                publish()
            }

            // Ahorro de datos o de batería: hay red, pero la app no puede usarla.
            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                this.blocked = blocked
                publish()
            }

            private fun publish() {
                val state = if (blocked) NetworkState.NONE else last
                observed = state
                trySend(state)
            }
        }
        trySend(query())
        val registered = cm != null && runCatching { cm.registerDefaultNetworkCallback(callback) }.isSuccess
        awaitClose {
            if (registered) runCatching { cm.unregisterNetworkCallback(callback) }
            observed = null
        }
    }.conflate().distinctUntilChanged()

    private fun stateOf(hasNetwork: Boolean, caps: NetworkCapabilities?): NetworkState = NetworkState.of(
        hasNetwork = hasNetwork,
        hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET),
        validated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    )
}
