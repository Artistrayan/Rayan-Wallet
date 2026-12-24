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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.tooling.preview.Preview
import com.example.ui.theme.MyApplicationTheme
import com.example.security.LocalAuthManager
import com.example.walletcore.Bip32Generator
import com.example.crypto.TronAddress
import com.example.crypto.SecureMemory
import java.math.BigInteger
import org.bouncycastle.crypto.ec.CustomNamedCurves
import org.bouncycastle.crypto.params.ECDomainParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val authManager = remember { LocalAuthManager(context) }
    
    var tronAddress by remember { mutableStateOf<String?>("Loading...") }
    val isUnlocked = !authManager.isLocked.collectAsState().value

    LaunchedEffect(isUnlocked) {
        if (isUnlocked) {
            withContext(Dispatchers.IO) {
                try {
                    val seed = authManager.getSessionSeed()
                    if (seed != null) {
                        val rootKey = Bip32Generator.deriveMasterKey(seed)
                        
                        // m/44'/195'/0'/0/0
                        val hardenedOffset = 0x80000000.toInt()
                        val purpose = Bip32Generator.deriveChildKey(rootKey, 44 or hardenedOffset)
                        val coinType = Bip32Generator.deriveChildKey(purpose, 195 or hardenedOffset)
                        val account = Bip32Generator.deriveChildKey(coinType, 0 or hardenedOffset)
                        val change = Bip32Generator.deriveChildKey(account, 0)
                        val index0 = Bip32Generator.deriveChildKey(change, 0)
                        
                        val curve = CustomNamedCurves.getByName("secp256k1")
                        val domain = ECDomainParameters(curve.curve, curve.g, curve.n, curve.h)
                        val privBN = BigInteger(1, index0.privateKey)
                        val pubKeyUncompressed = domain.g.multiply(privBN).getEncoded(false)
                        
                        val address = TronAddress.fromUncompressedPublicKey(pubKeyUncompressed)
                        tronAddress = address
                        
                        // Clear sensitive keys from memory
                        rootKey.clear()
                        purpose.clear()
                        coinType.clear()
                        account.clear()
                        change.clear()
                        index0.clear()
                    } else {
                        tronAddress = "Wallet data unavailable"
                    }
                } catch (e: Exception) {
                    tronAddress = "Wallet data unavailable"
                }
            }
        } else {
            tronAddress = "Wallet Locked"
        }
    }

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
                title = "Cold Wallet",
                icon = Icons.Default.AcUnit,
                isUnlocked = isUnlocked,
                address = tronAddress ?: "Loading...",
                color = MaterialTheme.colorScheme.tertiaryContainer,
                onColor = MaterialTheme.colorScheme.onTertiaryContainer
            )
            
            WalletCard(
                title = "Hot Wallet",
                icon = Icons.Default.LocalFireDepartment,
                isUnlocked = isUnlocked,
                address = "Balance hidden. RPC Disabled.",
                color = MaterialTheme.colorScheme.errorContainer,
                onColor = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
fun WalletCard(
    title: String,
    icon: ImageVector,
    isUnlocked: Boolean,
    address: String,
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
                
                Icon(
                    imageVector = if (isUnlocked) Icons.Default.LockOpen else Icons.Default.Lock,
                    contentDescription = if (isUnlocked) "Lock" else "Unlock"
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (isUnlocked) {
                Text(text = "Status: Unlocked", style = MaterialTheme.typography.bodyMedium)
                Spacer(modifier = Modifier.height(8.dp))
                if (title.contains("Cold")) {
                    Text(text = "Address:\n$address", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                } else {
                    Text(text = address, style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Text(text = "Status: Locked", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}
