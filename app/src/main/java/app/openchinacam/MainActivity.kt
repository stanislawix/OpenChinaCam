package app.openchinacam

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import app.openchinacam.ui.cameras.CamerasViewModel
import app.openchinacam.ui.theme.OccTheme

class MainActivity : ComponentActivity() {
    private val vm: CamerasViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val c = (application as OccApp).container
                return CamerasViewModel(c.cameras, c.defaultServer) as T
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { OccTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { OccNav(vm) } } }
    }
}
