package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.audio.WalkieAudioEngine
import com.example.data.LocalPrefsStore
import com.example.ui.WalkieScreen
import com.example.ui.WalkieViewModel
import com.example.ui.theme.WalkieNetTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WalkieNetTheme {
                val walkieViewModel: WalkieViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer {
                            val app = checkNotNull(this[APPLICATION_KEY]) {
                                "APPLICATION_KEY missing from CreationExtras"
                            }
                            WalkieViewModel(
                                prefsStore = LocalPrefsStore(app.applicationContext),
                                audioEngine = WalkieAudioEngine(app.applicationContext)
                            )
                        }
                    }
                )
                WalkieScreen(viewModel = walkieViewModel)
            }
        }
    }
}
