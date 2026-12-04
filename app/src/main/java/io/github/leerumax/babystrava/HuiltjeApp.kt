package io.github.leerumax.babystrava

import android.app.Application

/** Draait bij elke start van de app (ook voor widget, wekker en delen): wat er na een wijziging moet gebeuren. */
class HuiltjeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Db.naWijziging = { lokaal ->
            // Eerst het delen: gaat er hierna iets mis (widget, seintjes), dan komt de wijziging toch bij de partner.
            if (lokaal) { Delen.nu(this); Relay.duw(this) }
            Widget.bijwerken(this)
            Herinneringen.controleer(this)
        }
    }
}
