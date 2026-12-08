package app.margin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.margin.feedback.FeedbackLayer
import app.margin.home.HomeScreen
import app.margin.overview.ArticleScreen
import app.margin.ui.theme.MarginTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      MarginTheme {
        // The article that is open, by its note's path; null shows the home screen. Kept when the phone turns.
        var open by rememberSaveable { mutableStateOf<String?>(null) }
        val path = open
        // Feedback on Margin itself, on both screens.
        if (path == null) FeedbackLayer("Home") { HomeScreen(onOpenArticle = { open = it }) }
        else FeedbackLayer("Article") { ArticleScreen(path, onBack = { open = null }) }
      }
    }
  }
}
