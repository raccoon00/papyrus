package io.github.raccoon00.papyrus

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import io.github.raccoon00.papyrus.ui.PapyrusRoot
import io.github.raccoon00.papyrus.ui.theme.PapyrusTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PapyrusTheme {
                PapyrusRoot()
            }
        }
    }
}
