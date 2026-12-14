package tv.aura.launcher

import android.app.Application
import tv.aura.launcher.apps.AppRepository
import tv.aura.launcher.config.ConfigRepository

class AuraApp : Application() {
    val apps by lazy { AppRepository(this) }
    val config by lazy { ConfigRepository(this) }
}
