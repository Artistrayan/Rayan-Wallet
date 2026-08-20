package com.example.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

import androidx.compose.ui.tooling.preview.Preview
import com.example.ui.theme.MyApplicationTheme

@Preview(showBackground = true)
@Composable
fun WalletScreenPreview() {
    MyApplicationTheme {
        WalletScreen()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletScreen(modifier: Modifier = Modifier) {
    var isColdWalletUnlocked by remember { mutableStateOf(false) }
    var isHotWalletUnlocked by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("V.Live Wallet", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        },
        modifier = modifier
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Security Mode: Active",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            
            WalletCard(
                title = "Hot Wallet",
                icon = Icons.Default.LocalFireDepartment,
                isUnlocked = isHotWalletUnlocked,
                onToggleLock = { isHotWalletUnlocked = !isHotWalletUnlocked },
                color = MaterialTheme.colorScheme.errorContainer,
                onColor = MaterialTheme.colorScheme.onErrorContainer
            )

            WalletCard(
                title = "Cold Wallet",
                icon = Icons.Default.AcUnit,
                isUnlocked = isColdWalletUnlocked,
                onToggleLock = { isColdWalletUnlocked = !isColdWalletUnlocked },
                color = MaterialTheme.colorScheme.tertiaryContainer,
                onColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}

@Composable
fun WalletCard(
    title: String,
    icon: ImageVector,
    isUnlocked: Boolean,
    onToggleLock: () -> Unit,
    color: androidx.compose.ui.graphics.Color,
    onColor: androidx.compose.ui.graphics.Color
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = color, contentColor = onColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(32.dp))
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(text = title, style = MaterialTheme.typography.titleLarge)
                }
                
                IconButton(onClick = onToggleLock) {
                    Icon(
                        imageVector = if (isUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                        contentDescription = if (isUnlocked) "Lock" else "Unlock"
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (isUnlocked) {
                Text(text = "Status: Unlocked (Setup Incomplete)", style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = "Data unavailable.", style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(text = "Status: Locked", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}
