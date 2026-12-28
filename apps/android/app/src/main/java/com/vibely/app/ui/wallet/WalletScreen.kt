package com.vibely.app.ui.wallet

import android.app.Activity
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.razorpay.Checkout
import com.vibely.app.data.remote.ApiService
import com.vibely.app.data.remote.dto.WalletTransactionItem
import com.vibely.app.ui.viewmodel.UiState
import com.vibely.app.ui.viewmodel.WalletViewModel
import org.json.JSONObject

/** Base coin counts shown struck-through to highlight bonus value on Olamet-parity packs. */
private val BASE_COINS_BY_PACK = mapOf(
    18480 to 16800,
    38640 to 33600,
    70000 to 56000,
    193200 to 168000,
    386400 to 336000,
    616000 to 560000,
)

@Composable
fun WalletScreen(viewModel: WalletViewModel, api: ApiService? = null) {
    val context = LocalContext.current
    var showBillTab by remember { mutableStateOf(false) }
    var transactions by remember { mutableStateOf<List<WalletTransactionItem>>(emptyList()) }
    var txLoading by remember { mutableStateOf(false) }
    var txError by remember { mutableStateOf<String?>(null) }

    val balanceState by viewModel.balance.collectAsState()
    val balanceText = (balanceState as? UiState.Success)?.data?.toString() ?: "…"
    val isPurchasing by viewModel.isPurchasing.collectAsState()
    val rechargeMessage by viewModel.rechargeMessage.collectAsState()
    val checkoutRequest by viewModel.checkoutRequest.collectAsState()
    val packsState by viewModel.packs.collectAsState()

    LaunchedEffect(showBillTab) {
        if (!showBillTab || api == null) return@LaunchedEffect
        txLoading = true
        txError = null
        try {
            val resp = api.getWalletTransactions()
            if (resp.success && resp.data != null) {
                transactions = resp.data.items
            } else {
                txError = resp.message ?: "Could not load transactions"
            }
        } catch (e: Exception) {
            txError = e.message ?: "Network error"
        } finally {
            txLoading = false
        }
    }

    LaunchedEffect(rechargeMessage) {
        rechargeMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.consumeRechargeMessage()
        }
    }

    LaunchedEffect(checkoutRequest) {
        val request = checkoutRequest ?: return@LaunchedEffect
        val activity = context as? Activity
        if (activity == null) {
            Toast.makeText(context, "Can't open payment here", Toast.LENGTH_SHORT).show()
            viewModel.consumeCheckoutRequest()
            return@LaunchedEffect
        }
        val checkout = Checkout()
        checkout.setKeyID(request.keyId)
        val options = JSONObject().apply {
            put("name", "Vibely")
            put("description", "${request.diamonds} diamonds")
            put("order_id", request.orderId)
            put("currency", request.currency)
            put("amount", request.amountPaise)
        }
        try {
            checkout.open(activity, options)
        } catch (e: Exception) {
            Toast.makeText(context, "Could not open payment: ${e.message}", Toast.LENGTH_SHORT).show()
        }
        viewModel.consumeCheckoutRequest()
    }
    val packs = (packsState as? UiState.Success)?.data.orEmpty()

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFF8FAFC))) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(Color(0xFFB13BF0), Color(0xFF9350F5))))
                .padding(20.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(modifier = Modifier.weight(1f))
                Text("My Wallet", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 22.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(2f))
                Text(
                    if (showBillTab) "Shop" else "Bill",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f).clickable { showBillTab = !showBillTab }.padding(vertical = 4.dp)
                )
            }
            Row(modifier = Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Diamond balance: ", color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp)
                Text("$balanceText 💎", color = Color.White, fontWeight = FontWeight.Black, fontSize = 24.sp)
            }
        }

        if (showBillTab) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Text("Transaction History", color = Color(0xFF111827), fontWeight = FontWeight.Black, fontSize = 18.sp)
                Spacer(modifier = Modifier.height(10.dp))
                when {
                    txLoading -> Text("Loading transactions…", color = Color(0xFF9CA3AF))
                    txError != null -> Text(txError!!, color = Color(0xFFEF4444))
                    transactions.isEmpty() -> Text("No transactions yet.", color = Color(0xFF6B7280))
                    else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(transactions) { tx ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White)
                                    .border(1.dp, Color(0xFFECE7F4), RoundedCornerShape(14.dp))
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tx.type.replace("_", " "), fontWeight = FontWeight.Bold, color = Color(0xFF111827), fontSize = 13.sp)
                                    Text(tx.createdAt.take(10), color = Color(0xFF9CA3AF), fontSize = 11.sp)
                                }
                                Text(
                                    "${if (tx.amount >= 0) "+" else ""}${tx.amount} 💎",
                                    fontWeight = FontWeight.Black,
                                    color = if (tx.amount >= 0) Color(0xFF16A34A) else Color(0xFFEF4444),
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Buy diamonds", color = Color(0xFF111827), fontWeight = FontWeight.Black, fontSize = 20.sp)
                Text("Bonus included on recharge packs", color = Color(0xFF7C3AED), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
                when (val state = packsState) {
                    is UiState.Loading -> Text("Loading packs…", color = Color(0xFF9CA3AF), modifier = Modifier.padding(top = 12.dp))
                    is UiState.Error -> Text(
                        "${state.message} · Tap to retry",
                        color = Color(0xFFEF4444),
                        modifier = Modifier.padding(top = 12.dp).clickable { viewModel.loadPacks() }
                    )
                    is UiState.Success -> if (packs.isEmpty()) {
                        Text(
                            "Coin packs will appear here once store products are configured.",
                            color = Color(0xFF6B7280),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 12.dp)
                        )
                    }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.padding(top = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(packs) { pack ->
                        val baseCoins = BASE_COINS_BY_PACK[pack.coins]
                        Column(
                            modifier = Modifier
                                .alpha(if (isPurchasing) 0.6f else 1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White)
                                .border(1.dp, Color(0xFFECE7F4), RoundedCornerShape(16.dp))
                                .clickable(enabled = !isPurchasing) {
                                    val activity = context as? Activity
                                    if (activity == null) {
                                        Toast.makeText(context, "Can't open payment here", Toast.LENGTH_SHORT).show()
                                    } else {
                                        viewModel.purchase(activity, pack)
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("💎 ${pack.coins}", fontWeight = FontWeight.Black, fontSize = 13.sp, color = Color(0xFF111827), maxLines = 1)
                            if (baseCoins != null && baseCoins < pack.coins) {
                                Text(
                                    "$baseCoins",
                                    fontSize = 10.sp,
                                    color = Color(0xFF9CA3AF),
                                    textDecoration = TextDecoration.LineThrough
                                )
                            } else {
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                pack.priceLabel,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Brush.horizontalGradient(listOf(Color(0xFFFF1877), Color(0xFFA855F7))))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                Text(
                    "Secured via Google Play Billing · Localized prices shown automatically",
                    color = Color(0xFF9CA3AF),
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 18.dp)
                )
            }
        }
    }
}


