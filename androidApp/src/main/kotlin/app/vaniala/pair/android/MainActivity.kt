package app.vaniala.pair.android

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider

class MainActivity : FragmentActivity() {
    private val model by lazy { ViewModelProvider(this)[AppModel::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Android 13+ pede permissão para mostrar notificações.
        if (Build.VERSION.SDK_INT >= 33) registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { PairTheme(model.themeMode) { PairApp(model) } }
    }

    override fun onStart() {
        super.onStart()
        model.cameBack()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) model.left()
    }
}
