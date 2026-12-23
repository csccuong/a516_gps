package com.geotrack.phonelocation.gpstracker.util

import android.content.Context
import com.geotrack.phonelocation.gpstracker.billing.SubscriptionManager
import com.geotrack.phonelocation.gpstracker.data.repository.CircleRepository
import com.geotrack.phonelocation.gpstracker.data.repository.ZoneAlertRepository

/**
 * Ensures SubscriptionManager, Firebase Anonymous Auth / UID, user node, circles, and remote
 * app settings are initialized cleanly when library-gma's CSCSplashActivity launches the app.
 */
object FirebaseUserBootstrap {

    @Volatile
    private var bootstrapped = false

    @JvmStatic
    fun initialize(context: Context) {
        if (bootstrapped) return
        bootstrapped = true
        val appContext = context.applicationContext
        runCatching {
            UserUidUtils.init(appContext)
            SubscriptionManager.initialize(appContext)
            CircleRepository.initialize(appContext)
            ZoneAlertRepository.initialize(appContext)
        }
    }
}
