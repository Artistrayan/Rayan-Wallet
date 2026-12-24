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
fun PinSetupScreen(navController: NavController, onPinSetup: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }
    var isConfirming by remember { mutableStateOf(false) }
    
    val context = LocalContext.current
    val authManager = remember { LocalAuthManager(context) }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = if (isConfirming) "Confirm PIN" else "Create PIN",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                text = "This PIN will be used to unlock your wallet.",
                style = MaterialTheme.typography.bodyLarge
            )
            Spacer(modifier = Modifier.height(32.dp))
            
            OutlinedTextField(
                value = if (isConfirming) confirmPin else pin,
                onValueChange = { 
                    if (it.length <= 6) {
                        if (isConfirming) confirmPin = it else pin = it
                        showError = false
                    }
                },
                label = { Text(if (isConfirming) "Confirm 6-digit PIN" else "6-digit PIN") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                isError = showError
            )
            
            if (showError) {
                Text(
                    text = "PINs do not match or are invalid.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.Start).padding(top = 4.dp)
                )
            }
            
            Spacer(modifier = Modifier.height(32.dp))
            
            Button(
                onClick = {
                    if (!isConfirming) {
                        if (pin.length >= 4) {
                            isConfirming = true
                        }
                    } else {
                        if (pin == confirmPin) {
                            authManager.setupPin(pin)
                            onPinSetup()
                        } else {
                            showError = true
                            confirmPin = ""
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) {
                Text("Continue")
            }
        }
    }
}
