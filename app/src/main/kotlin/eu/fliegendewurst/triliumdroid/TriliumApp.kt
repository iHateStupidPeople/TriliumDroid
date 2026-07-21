package eu.fliegendewurst.triliumdroid

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import eu.fliegendewurst.triliumdroid.util.Preferences

/**
 * Application entry point. Applies the persisted UI theme before any activity is created, so the
 * user's day/night choice survives leaving the settings screen and restarting the app.
 */
class TriliumApp : Application() {
	override fun onCreate() {
		super.onCreate()
		Preferences.init(applicationContext)
		AppCompatDelegate.setDefaultNightMode(Preferences.nightMode())
	}
}
