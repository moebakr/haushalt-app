package de.haushaltsapp

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
import de.haushaltsapp.ui.HaushaltsApp
import de.haushaltsapp.ui.LocalAppContainer
import de.haushaltsapp.ui.theme.HaushaltsTheme

/**
 * AppCompatActivity (statt ComponentActivity), damit AppCompatDelegate.setApplicationLocales
 * die Sprache (Deutsch/Arabisch) auch unter Android 12 und älter umstellt.
 */
class MainActivity : AppCompatActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    val container = (application as HaushaltsApplication).container
    setContent {
      CompositionLocalProvider(LocalAppContainer provides container) {
        HaushaltsTheme {
          HaushaltsApp()
        }
      }
    }
  }
}
