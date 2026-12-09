package io.github.janek86.boxes

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.janek86.boxes.ui.BoxesUi
import io.github.janek86.boxes.ui.BoxesTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = (application as BoxesApp).repository
        setContent { BoxesTheme { BoxesUi(repository) } }
    }
}
