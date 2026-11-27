package dev.sam.asteroidsparts

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.sam.asteroidsparts.ui.theme.AsteroidsPartsTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            AsteroidsPartsTheme {
                HomeScreen(
                    onGlyph = {
                        startActivity(Intent(this@MainActivity, GlyphActivity::class.java))
                    },
                    onAssist = {
                        startActivity(Intent(this@MainActivity, AssistActivity::class.java))
                    }
                )
            }
        }
    }
}

/** Separate activity so Android owns the predictive cross-activity transition. */
class AssistActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            AsteroidsPartsTheme {
                AssistPlaceholder(onBack = { finish() })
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
            TopAppBar(title = { Text("AsteroidsParts") })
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
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssistPlaceholder(onBack: () -> Unit) {
    // No BackHandler, NavHost or custom window transition here.
    // The system handles the gesture, while the toolbar can finish the activity.
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Assist Key") },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text("Back") }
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
