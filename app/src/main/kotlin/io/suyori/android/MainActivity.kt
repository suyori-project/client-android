package io.suyori.android

import android.app.UiModeManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.suyori.android.session.ProfileSync
import io.suyori.android.ui.LibraryRoute
import io.suyori.android.ui.LoginScreen
import io.suyori.android.ui.OidcCallback

class MainActivity : ComponentActivity() {
    private var callback by mutableStateOf<OidcCallback?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tv = getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    var account by remember { mutableStateOf<ProfileSync?>(null) }
                    val session = account
                    if (session == null) {
                        LoginScreen(
                            tv = tv,
                            callback = callback,
                            consumeCallback = { callback = null },
                            onSignIn = { account = it },
                        )
                    } else {
                        LibraryRoute(session, tv) {
                            callback = null
                            session.logout()
                            account = null
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Only an in-memory pending attempt can complete a singleTask Custom Tabs callback.
        val data = intent.data ?: return
        if (intent.action != Intent.ACTION_VIEW || data.scheme != "suyori" || data.authority != "callback" ||
            !data.path.isNullOrEmpty()
        ) return
        callback = OidcCallback(data.getQueryParameter("code"), data.getQueryParameter("state"))
    }
}
