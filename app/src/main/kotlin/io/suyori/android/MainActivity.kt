package io.suyori.android

import android.app.UiModeManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import coil3.SingletonImageLoader
import io.suyori.android.session.ProfileSync
import io.suyori.android.ui.auth.LoginScreen
import io.suyori.android.ui.auth.OidcCallback
import io.suyori.android.ui.components.SuyoriImageLoader
import io.suyori.android.ui.navigation.AppCoordinator
import io.suyori.android.ui.theme.SuyoriPalette
import io.suyori.android.ui.theme.SuyoriTheme
import io.suyori.core.Profile

class MainActivity : ComponentActivity() {
    private var callback by mutableStateOf<OidcCallback?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            )
        }
        super.onCreate(savedInstanceState)
        SingletonImageLoader.setSafe { SuyoriImageLoader.get(applicationContext) }

        val tv = getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

        setContent {
            SuyoriTheme(isTv = tv) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = SuyoriPalette.CanvasBase,
                ) {
                    var session by remember { mutableStateOf<ProfileSync?>(null) }
                    var activeProfile by remember { mutableStateOf<Profile?>(null) }
                    var allProfiles by remember { mutableStateOf<List<Profile>>(emptyList()) }

                    val currentSession = session
                    val currentProfile = activeProfile
                    if (currentSession == null || currentProfile == null) {
                        LoginScreen(
                            tv = tv,
                            callback = callback,
                            consumeCallback = { callback = null },
                            onSignIn = { sync, selected, owned ->
                                session = sync
                                activeProfile = selected
                                allProfiles = owned
                            },
                        )
                    } else {
                        AppCoordinator(
                            profile = currentSession,
                            activeProfile = currentProfile,
                            allProfiles = allProfiles,
                            tv = tv,
                            callback = callback,
                            consumeCallback = { callback = null },
                            onSwitchProfile = { next ->
                                activeProfile = next
                                session = ProfileSync(
                                    applicationContext,
                                    currentSession.client,
                                    next.userId,
                                    next.profileId,
                                )
                            },
                            onProfileUpdated = { updated ->
                                activeProfile = updated
                                allProfiles = allProfiles.map {
                                    if (it.profileId == updated.profileId) updated else it
                                }
                            },
                            onSignOut = {
                                callback = null
                                currentSession.logout()
                                session = null
                                activeProfile = null
                                allProfiles = emptyList()
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val data = intent.data ?: return
        if (intent.action != Intent.ACTION_VIEW || data.scheme != "suyori" || data.authority != "callback" ||
            !data.path.isNullOrEmpty()
        ) return
        callback = OidcCallback(data.getQueryParameter("code"), data.getQueryParameter("state"))
    }
}
