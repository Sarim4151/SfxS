package com.sarim.sfxvault

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.sarim.sfxvault.ui.SfxVaultApp
import com.sarim.sfxvault.ui.theme.SfxVaultTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SfxVaultTheme {
                SfxVaultApp()
            }
        }
    }
}
