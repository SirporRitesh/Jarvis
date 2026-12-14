package tv.aura.launcher

import android.app.Application
import tv.aura.launcher.apps.AppRepository

class AuraApp : Application() {
    val apps by lazy { AppRepository(this) }
}
