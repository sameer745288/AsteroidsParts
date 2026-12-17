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
import androidx.lifecycle.ViewModelProvider
import dev.sam.asteroidsparts.ui.theme.AsteroidsPartsTheme
import dev.sam.asteroidsparts.ui.theme.settingsPageBackground
import dev.sam.asteroidsparts.ui.theme.settingsPreferenceBackground
import dev.sam.asteroidsparts.features.assist.AssistGestureActivity
import dev.sam.asteroidsparts.features.assist.AssistKeyScreen
import dev.sam.asteroidsparts.features.assist.AssistSettingsModel
import dev.sam.asteroidsparts.features.glyph.navigation.GlyphActivity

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
    private var openingPicker = false

    override fun onResume() {
        super.onResume()
        openingPicker = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val model = ViewModelProvider(this)[AssistSettingsModel::class.java]
        setContent {
            AsteroidsPartsTheme {
                AssistKeyScreen(
                    model = model,
                    onBack = { finish() },
                    onGestureClick = { gesture ->
                        if (!openingPicker && !isFinishing) {
                            openingPicker = true
                            startActivity(AssistGestureActivity.intent(this@AssistActivity, gesture))
                        }
                    }
                )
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
    val colors = MaterialTheme.colorScheme
    Scaffold(
        containerColor = colors.settingsPageBackground,
        topBar = {
            TopAppBar(
                title = { Text("AsteroidsParts") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.settingsPageBackground,
                    scrolledContainerColor = colors.settingsPageBackground
                )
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
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.settingsPreferenceBackground,
            contentColor = MaterialTheme.colorScheme.onSurface
        )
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
