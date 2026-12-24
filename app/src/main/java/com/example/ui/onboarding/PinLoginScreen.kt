package com.example.ui.onboarding

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.example.security.LocalAuthManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PinLoginScreen(navController: NavController) {
    var pin by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    
    val context = LocalContext.current
    val authManager = remember { LocalAuthManager(context) }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "Welcome Back",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                text = "Enter your PIN to unlock.",
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(32.dp))
            
            OutlinedTextField(
                value = pin,
                onValueChange = { 
                    if (it.length <= 6) {
                        pin = it
                        showError = false
                        
                        if (pin.length >= 4) {
                            if (authManager.authenticate(pin)) {
                                navController.navigate("wallet_home") {
                                    popUpTo("pin_login") { inclusive = true }
                                }
                            } else if (pin.length == 6) {
                                showError = true
                            }
                        }
                    }
                },
                label = { Text("PIN") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                isError = showError
            )
            
            if (showError) {
                Text(
                    text = "Incorrect PIN. Please try again.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.Start).padding(top = 4.dp)
                )
            }
        }
    }
}
