package com.example.japaneseimmersion

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import java.util.Locale
import kotlin.concurrent.thread

abstract class ImmersionActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        val language = Configuration().apply { setLocale(Locale.JAPANESE) }
        super.attachBaseContext(newBase.createConfigurationContext(language))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
    }

    internal fun loadEdition(onFailure: () -> Unit, display: (Edition) -> Unit) {
        thread(name = "daily-edition") {
            val result = runCatching { EditionStore(applicationContext).use { it.today() } }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    result.onSuccess(display).onFailure {
                        onFailure()
                        Log.e("JapaneseImmersion", "Could not open edition", it)
                    }
                }
            }
        }
    }
}
