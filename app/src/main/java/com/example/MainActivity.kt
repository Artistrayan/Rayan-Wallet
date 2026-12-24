package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.WalletScreen
import com.example.ui.onboarding.OnboardingScreen
import com.example.ui.onboarding.CreateWalletScreen
import com.example.ui.onboarding.RestoreWalletScreen
import com.example.ui.onboarding.PinSetupScreen
import com.example.ui.onboarding.PinLoginScreen
import com.example.security.LocalAuthManager

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    
    // STRICT SECURITY RULE: Prevent screenshots and screen recording
    window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
    
    val authManager = LocalAuthManager(this)
    val startDestination = if (authManager.hasPin()) "pin_login" else "onboarding"

    enableEdgeToEdge()
    setContent {
      MyApplicationTheme {
        val navController = rememberNavController()
        
        NavHost(navController = navController, startDestination = startDestination) {
            composable("onboarding") {
                OnboardingScreen(navController = navController)
            }
            composable("create_wallet") {
                CreateWalletScreen(navController = navController)
            }
            composable("restore_wallet") {
                RestoreWalletScreen(navController = navController)
            }
            composable("pin_setup") {
                PinSetupScreen(navController = navController, onPinSetup = {
                    navController.navigate("wallet_home") {
                        popUpTo("pin_setup") { inclusive = true }
                    }
                })
            }
            composable("pin_login") {
                PinLoginScreen(navController = navController)
            }
            composable("wallet_home") {
                WalletScreen(modifier = Modifier.fillMaxSize())
            }
        }
      }
    }
  }
}
