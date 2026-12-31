package com.yhchat.canary.ui.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import com.yhchat.canary.MainActivity
import com.yhchat.canary.data.di.EndpointAccess
import com.yhchat.canary.ui.base.BaseActivity
import androidx.compose.material3.Surface
import com.yhchat.canary.ui.theme.YhchatCanaryTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * 设置页面Activity
 */
@AndroidEntryPoint
class SettingsActivity : BaseActivity() {
    
    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, SettingsActivity::class.java).apply {
                if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        val accountSync = EndpointAccess.from(this).accountSync()
        
        setContent {
            YhchatCanaryTheme {
                val settingsViewModel: SettingsViewModel = hiltViewModel()
                ObserveLogout(settingsViewModel)
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    SettingsScreen(
                        accountSync = accountSync,
                        onLogout = settingsViewModel::logout,
                        onBackClick = {
                            finish()
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
internal fun Activity.ObserveLogout(model: SettingsViewModel) {
    val state by model.logoutState.collectAsStateWithLifecycle()
    LaunchedEffect(state) {
        when (state) {
            LogoutState.Done -> {
                startActivity(Intent(this@ObserveLogout, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                })
                finish()
            }
            LogoutState.Failed -> {
                Toast.makeText(this@ObserveLogout, "退出失败，请确认当前账号后重试", Toast.LENGTH_SHORT).show()
                model.acknowledgeFailure()
            }
            else -> Unit
        }
    }
}
