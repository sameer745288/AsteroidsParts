
package dev.sam.asteroidsparts

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.ui.theme.AsteroidsPartsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            AsteroidsPartsTheme {
                var page by rememberSaveable {
                    mutableStateOf("home")
                }

                when (page) {
                    "glyph" -> GlyphScreen(
                        onBack = { page = "home" }
                    )
                    "assist" -> AssistPlaceholder(
                        onBack = { page = "home" }
                    )
                    else -> HomeScreen(
                        onGlyph = { page = "glyph" },
                        onAssist = { page = "assist" }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    onGlyph: () -> Unit,
    onAssist: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AsteroidsParts") }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Personalize your Nothing Phone (3a)",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FeatureCard(
                "Glyph Interface",
                "Lighting, animations and notifications",
                onGlyph
            )

            FeatureCard(
                "Assist Key",
                "Customize your hardware button",
                onAssist
            )
        }
    }
}

@Composable
private fun FeatureCard(
    title: String,
    description: String,
    onClick: () -> Unit
) {
    ElevatedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                description,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssistPlaceholder(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Assist Key") },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text("Back")
                    }
                }
            )
        }
    ) { padding ->
        Text(
            "Assist Key customization is coming next.",
            modifier = Modifier
                .padding(padding)
                .padding(24.dp)
        )
    }
}
