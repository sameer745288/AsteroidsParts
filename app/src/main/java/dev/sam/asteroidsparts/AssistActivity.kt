package dev.sam.asteroidsparts

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import dev.sam.asteroidsparts.features.assist.AssistGestureActivity
import dev.sam.asteroidsparts.features.assist.AssistSettingsModel
import dev.sam.asteroidsparts.features.assist.tour.AssistKeyEntry
import dev.sam.asteroidsparts.ui.theme.AsteroidsPartsTheme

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
                AssistKeyEntry(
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
