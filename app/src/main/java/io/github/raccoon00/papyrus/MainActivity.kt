package io.github.raccoon00.papyrus

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.github.raccoon00.papyrus.ui.PapyrusRoot
import io.github.raccoon00.papyrus.ui.theme.PapyrusTheme
import kotlinx.coroutines.flow.MutableStateFlow

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val externalPdf = MutableStateFlow<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            acceptViewIntent(intent)
        }
        setContent {
            val externalPdfUri by externalPdf.collectAsStateWithLifecycle()
            PapyrusTheme {
                PapyrusRoot(
                    externalPdfUri = externalPdfUri,
                    onExternalPdfHandled = { externalPdf.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptViewIntent(intent)
    }

    private fun acceptViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        val mime = intent.type ?: runCatching { contentResolver.getType(uri) }.getOrNull()
        val looksLikePdf = mime == "application/pdf" ||
            uri.lastPathSegment?.endsWith(".pdf", ignoreCase = true) == true
        if (looksLikePdf) {
            externalPdf.value = uri
        }
    }
}
