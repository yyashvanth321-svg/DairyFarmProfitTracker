package com.dairyfarm.profittracker

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { DairyTrackerApp() }
    }
}

private enum class Screen { Splash, Login, Register, Dashboard, Income, Expense, Cows, Reports }
private enum class ExpenseCategory { Fodder, Medical, Labor, Other }

private data class User(
    val farmerName: String,
    val farmName: String,
    val village: String,
    val phone: String,
    val passwordHash: String
)

private data class IncomeEntry(
    val id: Long,
    val date: String,
    val cowName: String,
    val liters: Double,
    val fat: Double,
    val rate: Double
) {
    val amount: Double get() = liters * rate
}

private data class ExpenseEntry(
    val id: Long,
    val date: String,
    val category: ExpenseCategory,
    val amount: Double,
    val note: String
)

private data class FarmTotals(
    val income: Double,
    val fodder: Double,
    val medical: Double,
    val labor: Double,
    val other: Double
) {
    val expense: Double get() = fodder + medical + labor + other
    val profit: Double get() = income - expense
}

private class DairyStore(context: Context) {
    private val prefs = context.getSharedPreferences("dairy_tracker", Context.MODE_PRIVATE)

    var languageKn by mutableStateOf(prefs.getBoolean("language_kn", false))
        private set
    var user by mutableStateOf(loadUser())
        private set
    var currentUserPhone by mutableStateOf(prefs.getString("current_user_phone", null))
        private set
    var incomes by mutableStateOf(loadIncomes())
        private set
    var expenses by mutableStateOf(loadExpenses())
        private set

    val isLoggedIn: Boolean get() = currentUserPhone != null

    fun toggleLanguage() {
        languageKn = !languageKn
        prefs.edit().putBoolean("language_kn", languageKn).apply()
    }

    fun register(farmer: String, farm: String, village: String, phone: String, password: String): Boolean {
        if (farmer.isBlank() || phone.length != 10 || password.length < 4) return false
        user = User(farmer.trim(), farm.trim(), village.trim(), phone.trim(), hash(password))
        currentUserPhone = phone.trim()
        persistUser()
        prefs.edit().putString("current_user_phone", currentUserPhone).apply()
        return true
    }

    fun login(phone: String, password: String): Boolean {
        val saved = user ?: return false
        val ok = saved.phone == phone.trim() && saved.passwordHash == hash(password)
        if (ok) {
            currentUserPhone = saved.phone
            prefs.edit().putString("current_user_phone", saved.phone).apply()
        }
        return ok
    }

    fun continueAsGuest() {
        val guest = user ?: User("Guest Farmer", "My Dairy Farm", "", "0000000000", "")
        user = guest
        currentUserPhone = guest.phone
        persistUser()
        prefs.edit().putString("current_user_phone", guest.phone).apply()
    }

    fun logout() {
        currentUserPhone = null
        prefs.edit().remove("current_user_phone").apply()
    }

    fun addIncome(date: String, cow: String, liters: Double, fat: Double, rate: Double): Boolean {
        if (date.isBlank() || cow.isBlank() || liters <= 0.0 || rate <= 0.0) return false
        incomes = incomes + IncomeEntry(System.currentTimeMillis(), date.trim(), cow.trim(), liters, fat, rate)
        persistIncomes()
        return true
    }

    fun addExpense(date: String, category: ExpenseCategory, amount: Double, note: String): Boolean {
        if (date.isBlank() || amount <= 0.0) return false
        expenses = expenses + ExpenseEntry(System.currentTimeMillis(), date.trim(), category, amount, note.trim())
        persistExpenses()
        return true
    }

    fun deleteIncome(id: Long) {
        incomes = incomes.filter { it.id != id }
        persistIncomes()
    }

    fun deleteExpense(id: Long) {
        expenses = expenses.filter { it.id != id }
        persistExpenses()
    }

    fun totals(month: String = currentMonth()): FarmTotals {
        val monthIncomes = incomes.filter { it.date.startsWith(month) }
        val monthExpenses = expenses.filter { it.date.startsWith(month) }
        return FarmTotals(
            income = monthIncomes.sumOf { it.amount },
            fodder = monthExpenses.filter { it.category == ExpenseCategory.Fodder }.sumOf { it.amount },
            medical = monthExpenses.filter { it.category == ExpenseCategory.Medical }.sumOf { it.amount },
            labor = monthExpenses.filter { it.category == ExpenseCategory.Labor }.sumOf { it.amount },
            other = monthExpenses.filter { it.category == ExpenseCategory.Other }.sumOf { it.amount }
        )
    }

    fun cowNames(): List<String> = incomes.map { it.cowName }.distinct().ifEmpty { listOf("Cow 1", "Cow 2") }

    fun cowAnalysis(month: String = currentMonth()): List<Pair<String, Double>> {
        val names = cowNames()
        val sharedExpense = totals(month).expense / max(names.size, 1)
        return names.map { cow ->
            val income = incomes.filter { it.date.startsWith(month) && it.cowName == cow }.sumOf { it.amount }
            cow to (income - sharedExpense)
        }.sortedByDescending { it.second }
    }

    fun reportText(): String {
        val totals = totals()
        return """
            Dairy Farm Profit Tracker
            Farmer: ${user?.farmerName.orEmpty()}
            Month: ${currentMonth()}
            Income: ${money(totals.income)}
            Fodder: ${money(totals.fodder)}
            Medical: ${money(totals.medical)}
            Labor: ${money(totals.labor)}
            Other: ${money(totals.other)}
            Net: ${money(totals.profit)}
        """.trimIndent()
    }

    private fun persistUser() {
        val saved = user ?: return
        val json = JSONObject()
            .put("farmerName", saved.farmerName)
            .put("farmName", saved.farmName)
            .put("village", saved.village)
            .put("phone", saved.phone)
            .put("passwordHash", saved.passwordHash)
        prefs.edit().putString("user", json.toString()).apply()
    }

    private fun persistIncomes() {
        val array = JSONArray()
        incomes.forEach {
            array.put(JSONObject()
                .put("id", it.id)
                .put("date", it.date)
                .put("cowName", it.cowName)
                .put("liters", it.liters)
                .put("fat", it.fat)
                .put("rate", it.rate))
        }
        prefs.edit().putString("incomes", array.toString()).apply()
    }

    private fun persistExpenses() {
        val array = JSONArray()
        expenses.forEach {
            array.put(JSONObject()
                .put("id", it.id)
                .put("date", it.date)
                .put("category", it.category.name)
                .put("amount", it.amount)
                .put("note", it.note))
        }
        prefs.edit().putString("expenses", array.toString()).apply()
    }

    private fun loadUser(): User? = runCatching {
        val raw = prefs.getString("user", null) ?: return null
        val json = JSONObject(raw)
        User(
            json.optString("farmerName"),
            json.optString("farmName"),
            json.optString("village"),
            json.optString("phone"),
            json.optString("passwordHash")
        )
    }.getOrNull()

    private fun loadIncomes(): List<IncomeEntry> = runCatching {
        val raw = prefs.getString("incomes", "[]") ?: "[]"
        val array = JSONArray(raw)
        List(array.length()) { index ->
            val json = array.getJSONObject(index)
            IncomeEntry(
                json.optLong("id"),
                json.optString("date"),
                json.optString("cowName"),
                json.optDouble("liters"),
                json.optDouble("fat"),
                json.optDouble("rate")
            )
        }
    }.getOrDefault(emptyList())

    private fun loadExpenses(): List<ExpenseEntry> = runCatching {
        val raw = prefs.getString("expenses", "[]") ?: "[]"
        val array = JSONArray(raw)
        List(array.length()) { index ->
            val json = array.getJSONObject(index)
            ExpenseEntry(
                json.optLong("id"),
                json.optString("date"),
                ExpenseCategory.valueOf(json.optString("category", ExpenseCategory.Other.name)),
                json.optDouble("amount"),
                json.optString("note")
            )
        }
    }.getOrDefault(emptyList())
}

@Composable
private fun DairyTrackerApp() {
    val context = LocalContext.current
    val store = remember { DairyStore(context.applicationContext) }
    var screen by remember { mutableStateOf(Screen.Splash) }

    MaterialTheme(
        colorScheme = androidx.compose.material3.lightColorScheme(
            primary = Color(0xFF2D6A4F),
            secondary = Color(0xFF457B9D),
            tertiary = Color(0xFFF4A261),
            background = Color(0xFFF8FAF6),
            surface = Color.White
        )
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            AnimatedContent(
                targetState = screen,
                transitionSpec = {
                    fadeIn(animationSpec = tween(600)) togetherWith fadeOut(animationSpec = tween(600))
                },
                label = "MainTransition"
            ) { targetScreen ->
                when (targetScreen) {
                    Screen.Splash -> SplashScreen(store) {
                        screen = if (store.isLoggedIn) Screen.Dashboard else Screen.Login
                    }
                    Screen.Login -> LoginScreen(store, onDone = { screen = Screen.Dashboard }, onRegister = { screen = Screen.Register })
                    Screen.Register -> RegisterScreen(store, onDone = { screen = Screen.Dashboard }, onLogin = { screen = Screen.Login })
                    else -> {
                        Scaffold(
                            topBar = { Header(store, onLogout = { store.logout(); screen = Screen.Login }) },
                            bottomBar = { BottomNav(screen) { screen = it } }
                        ) { padding ->
                            Box(Modifier.padding(padding)) {
                                when (targetScreen) {
                                    Screen.Income -> IncomeScreen(store)
                                    Screen.Expense -> ExpenseScreen(store)
                                    Screen.Cows -> CowsScreen(store)
                                    Screen.Reports -> ReportsScreen(store)
                                    Screen.Dashboard -> DashboardScreen(store, onIncome = { screen = Screen.Income }, onExpense = { screen = Screen.Expense }, onCows = { screen = Screen.Cows })
                                    else -> {}
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SplashScreen(store: DairyStore, onTimeout: () -> Unit) {
    val scale = remember { Animatable(0f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        alpha.animateTo(1f, animationSpec = tween(1000))
        scale.animateTo(1.2f, animationSpec = tween(800))
        delay(1000)
        onTimeout()
    }

    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xFF2D6A4F)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "🐄",
                fontSize = 80.sp,
                modifier = Modifier.scale(scale.value).alpha(alpha.value)
            )
            Spacer(Modifier.height(16.dp))
            Text(
                t(store, "Dairy Farm", "ಹಾಲು ಫಾರ್ಮ್"),
                color = Color.White,
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.alpha(alpha.value)
            )
            Text(
                t(store, "Profit Tracker", "ಲಾಭ ಟ್ರ್ಯಾಕರ್"),
                color = Color.White.copy(alpha = 0.8f),
                fontSize = 18.sp,
                modifier = Modifier.alpha(alpha.value)
            )
        }
    }
}

@Composable
private fun Header(store: DairyStore, onLogout: () -> Unit) {
    val farmLabel = store.user?.farmName?.takeIf { it.isNotBlank() } ?: store.user?.farmerName.orEmpty()
    Row(
        Modifier.fillMaxWidth().background(Color(0xFFF8FAF6)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Text(t(store, "Dairy Farm", "ಹಾಲು ಫಾರ್ಮ್"), fontWeight = FontWeight.Bold, fontSize = 22.sp)
            Text(farmLabel, color = Color(0xFF5F6F65))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = store::toggleLanguage) { Text(if (store.languageKn) "EN" else "ಕನ್ನಡ") }
            TextButton(onClick = onLogout) { Text(t(store, "Logout", "ಲಾಗ್ ಔಟ್")) }
        }
    }
}

@Composable
private fun LoginScreen(store: DairyStore, onDone: () -> Unit, onRegister: () -> Unit) {
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    AuthFrame(store) {
        Text(t(store, "Welcome back", "ಮರಳಿ ಸ್ವಾಗತ"), fontWeight = FontWeight.Bold, fontSize = 28.sp)
        Text(t(store, "Manage milk, expenses, cow profit and reports.", "ಹಾಲು, ವೆಚ್ಚ, ಹಸು ಲಾಭ ಮತ್ತು ವರದಿಗಳನ್ನು ನಿರ್ವಹಿಸಿ."), color = Color(0xFF5F6F65))
        Spacer(Modifier.height(20.dp))
        OutlinedTextField(phone, { phone = it.filter(Char::isDigit).take(10) }, label = { Text(t(store, "Mobile number", "ಮೊಬೈಲ್ ಸಂಖ್ಯೆ")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(password, { password = it }, label = { Text(t(store, "Password", "ಪಾಸ್ವರ್ಡ್")) }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        if (error.isNotBlank()) Text(error, color = Color(0xFFC1121F))
        Button(onClick = { if (store.login(phone, password)) onDone() else error = t(store, "Invalid mobile number or password.", "ಮೊಬೈಲ್ ಸಂಖ್ಯೆ ಅಥವಾ ಪಾಸ್ವರ್ಡ್ ತಪ್ಪಾಗಿದೆ.") }, modifier = Modifier.fillMaxWidth()) {
            Text(t(store, "Login", "ಲಾಗಿನ್"))
        }
        OutlinedButton(onClick = { store.continueAsGuest(); onDone() }, modifier = Modifier.fillMaxWidth()) {
            Text(t(store, "Continue as guest", "ಅತಿಥಿಯಾಗಿ ಮುಂದುವರಿಸಿ"))
        }
        TextButton(onClick = onRegister, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(t(store, "Create farmer account", "ರೈತ ಖಾತೆ ತೆರೆಯಿರಿ"))
        }
    }
}

@Composable
private fun RegisterScreen(store: DairyStore, onDone: () -> Unit, onLogin: () -> Unit) {
    var farmer by remember { mutableStateOf("") }
    var farm by remember { mutableStateOf("") }
    var village by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }

    AuthFrame(store) {
        Text(t(store, "Register farm", "ಫಾರ್ಮ್ ನೋಂದಣಿ"), fontWeight = FontWeight.Bold, fontSize = 28.sp)
        OutlinedTextField(farmer, { farmer = it }, label = { Text(t(store, "Farmer name", "ರೈತರ ಹೆಸರು")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(farm, { farm = it }, label = { Text(t(store, "Farm name", "ಫಾರ್ಮ್ ಹೆಸರು")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(village, { village = it }, label = { Text(t(store, "Village", "ಗ್ರಾಮ")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(phone, { phone = it.filter(Char::isDigit).take(10) }, label = { Text(t(store, "Mobile number", "ಮೊಬೈಲ್ ಸಂಖ್ಯೆ")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(password, { password = it }, label = { Text(t(store, "Password", "ಪಾಸ್ವರ್ಡ್")) }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        if (error.isNotBlank()) Text(error, color = Color(0xFFC1121F))
        Button(onClick = { if (store.register(farmer, farm, village, phone, password)) onDone() else error = t(store, "Enter farmer name, 10 digit phone, and 4+ character password.", "ರೈತರ ಹೆಸರು, 10 ಅಂಕೆಯ ಫೋನ್ ಮತ್ತು 4+ ಅಕ್ಷರ ಪಾಸ್ವರ್ಡ್ ನಮೂದಿಸಿ.") }, modifier = Modifier.fillMaxWidth()) {
            Text(t(store, "Create account", "ಖಾತೆ ತೆರೆಯಿರಿ"))
        }
        TextButton(onClick = onLogin, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text(t(store, "Back to login", "ಲಾಗಿನ್ ಗೆ ಹಿಂತಿರುಗಿ"))
        }
    }
}

@Composable
private fun AuthFrame(store: DairyStore, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(onClick = store::toggleLanguage) { Text(if (store.languageKn) "English" else "ಕನ್ನಡ") }
        }
        Spacer(Modifier.height(24.dp))
        ElevatedCard(shape = RoundedCornerShape(8.dp), colors = CardDefaults.elevatedCardColors(containerColor = Color.White)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun DashboardScreen(store: DairyStore, onIncome: () -> Unit, onExpense: () -> Unit, onCows: () -> Unit) {
    val totals = store.totals()
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            MetricCard(
                title = t(store, "This month", "ಈ ತಿಂಗಳು"),
                value = money(totals.profit),
                subtitle = if (totals.profit >= 0) t(store, "Profit", "ಲಾಭ") else t(store, "Loss", "ನಷ್ಟ"),
                positive = totals.profit >= 0
            )
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallMetric(t(store, "Income", "ಆದಾಯ"), money(totals.income), Modifier.weight(1f))
                SmallMetric(t(store, "Expense", "ವೆಚ್ಚ"), money(totals.expense), Modifier.weight(1f))
            }
        }
        item {
            ExpenseBreakdownCard(store, totals)
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onIncome, modifier = Modifier.weight(1f)) { Text(t(store, "Add milk", "ಹಾಲು ಸೇರಿಸಿ")) }
                OutlinedButton(onClick = onExpense, modifier = Modifier.weight(1f)) { Text(t(store, "Add expense", "ವೆಚ್ಚ ಸೇರಿಸಿ")) }
            }
        }
        item {
            OutlinedButton(onClick = onCows, modifier = Modifier.fillMaxWidth()) { Text(t(store, "View cow-wise analysis", "ಹಸು-ವಾರು ವಿಶ್ಲೇಷಣೆ")) }
        }
        item { SectionTitle(t(store, "Recent activity", "ಇತ್ತೀಚಿನ ಚಟುವಟಿಕೆ")) }
        val recentIncomes = store.incomes.takeLast(3).reversed()
        val recentExpenses = store.expenses.takeLast(3).reversed()
        items(recentIncomes) {
            ListRow(it.cowName, "${it.date} • ${money(it.amount)}", onDelete = { store.deleteIncome(it.id) })
        }
        items(recentExpenses) {
            ListRow(categoryLabel(store, it.category), "${it.date} • ${money(it.amount)}", onDelete = { store.deleteExpense(it.id) })
        }
    }
}

@Composable
private fun IncomeScreen(store: DairyStore) {
    var date by remember { mutableStateOf(today()) }
    var cow by remember { mutableStateOf(store.cowNames().first()) }
    var liters by remember { mutableStateOf("") }
    var fat by remember { mutableStateOf("") }
    var rate by remember { mutableStateOf("35") }
    var message by remember { mutableStateOf("") }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionTitle(t(store, "Milk slip", "ಹಾಲಿನ ಚೀಟಿ")) }
        item {
            EntryCard {
                OutlinedTextField(date, { date = it }, label = { Text("YYYY-MM-DD") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(cow, { cow = it }, label = { Text(t(store, "Cow name", "ಹಸುವಿನ ಹೆಸರು")) }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(liters, { liters = numericInput(it) }, label = { Text(t(store, "Liters", "ಲೀಟರ್")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(fat, { fat = numericInput(it) }, label = { Text(t(store, "Fat percent", "ಕೊಬ್ಬಿನ ಶೇಕಡಾ")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(rate, { rate = numericInput(it) }, label = { Text(t(store, "Rate per liter", "ಪ್ರತಿ ಲೀಟರ್ ದರ")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                Text("${t(store, "Estimated", "ಅಂದಾಜು")}: ${money((liters.toDoubleOrNull() ?: 0.0) * (rate.toDoubleOrNull() ?: 0.0))}", fontWeight = FontWeight.SemiBold)
                Button(onClick = {
                    message = if (store.addIncome(date, cow, liters.toDoubleOrNull() ?: 0.0, fat.toDoubleOrNull() ?: 0.0, rate.toDoubleOrNull() ?: 0.0)) t(store, "Milk entry saved.", "ಹಾಲಿನ ದಾಖಲೆ ಉಳಿಸಲಾಗಿದೆ.") else t(store, "Enter valid milk details.", "ಸರಿಯಾದ ಹಾಲಿನ ವಿವರ ನಮೂದಿಸಿ.")
                }, modifier = Modifier.fillMaxWidth()) { Text(t(store, "Save milk slip", "ಹಾಲಿನ ಚೀಟಿ ಉಳಿಸಿ")) }
                if (message.isNotBlank()) Text(message, color = Color(0xFF2D6A4F))
            }
        }
        items(store.incomes.reversed()) {
            ListRow(
                title = it.cowName,
                subtitle = "${it.date} • ${it.liters} L • ${money(it.amount)}",
                onDelete = { store.deleteIncome(it.id) }
            )
        }
    }
}

@Composable
private fun ExpenseScreen(store: DairyStore) {
    var date by remember { mutableStateOf(today()) }
    var category by remember { mutableStateOf(ExpenseCategory.Fodder) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionTitle(t(store, "Expense tracker", "ವೆಚ್ಚ ಟ್ರ್ಯಾಕರ್")) }
        item {
            EntryCard {
                OutlinedTextField(date, { date = it }, label = { Text("YYYY-MM-DD") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    ExpenseCategory.entries.forEach {
                        FilterChip(selected = category == it, onClick = { category = it }, label = { Text(categoryLabel(store, it)) })
                    }
                }
                OutlinedTextField(amount, { amount = numericInput(it) }, label = { Text(t(store, "Amount", "ಮೊತ್ತ")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(note, { note = it }, label = { Text(t(store, "Note", "ಟಿಪ್ಪಣಿ")) }, modifier = Modifier.fillMaxWidth())
                Button(onClick = {
                    message = if (store.addExpense(date, category, amount.toDoubleOrNull() ?: 0.0, note)) t(store, "Expense saved.", "ವೆಚ್ಚ ಉಳಿಸಲಾಗಿದೆ.") else t(store, "Enter a valid expense.", "ಸರಿಯಾದ ವೆಚ್ಚ ನಮೂದಿಸಿ.")
                }, modifier = Modifier.fillMaxWidth()) { Text(t(store, "Save expense", "ವೆಚ್ಚ ಉಳಿಸಿ")) }
                if (message.isNotBlank()) Text(message, color = Color(0xFF2D6A4F))
            }
        }
        items(store.expenses.reversed()) {
            ListRow(
                title = categoryLabel(store, it.category),
                subtitle = "${it.date} • ${money(it.amount)} ${it.note}",
                onDelete = { store.deleteExpense(it.id) }
            )
        }
    }
}

@Composable
private fun CowsScreen(store: DairyStore) {
    val analysis = store.cowAnalysis()
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionTitle(t(store, "Cow-wise analysis", "ಹಸು-ವಾರು ವಿಶ್ಲೇಷಣೆ")) }
        items(analysis) { (name, profit) ->
            MetricCard(name, money(profit), if (profit >= 0) t(store, "Healthy contribution", "ಉತ್ತಮ ಕೊಡುಗೆ") else t(store, "Needs attention", "ಗಮನ ಬೇಕು"), profit >= 0)
        }
    }
}

@Composable
private fun ReportsScreen(store: DairyStore) {
    val context = LocalContext.current
    val totals = store.totals()
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { SectionTitle(t(store, "Monthly report", "ಮಾಸಿಕ ವರದಿ")) }
        item { SmallMetric(t(store, "Milk income", "ಹಾಲಿನ ಆದಾಯ"), money(totals.income), Modifier.fillMaxWidth()) }
        item { SmallMetric(t(store, "Fodder", "ಮೇವು"), money(totals.fodder), Modifier.fillMaxWidth()) }
        item { SmallMetric(t(store, "Medical", "ವೈದ್ಯಕೀಯ"), money(totals.medical), Modifier.fillMaxWidth()) }
        item { SmallMetric(t(store, "Labor", "ಕಾರ್ಮಿಕ"), money(totals.labor), Modifier.fillMaxWidth()) }
        item { MetricCard(t(store, "Net result", "ಒಟ್ಟು ಫಲಿತಾಂಶ"), money(totals.profit), currentMonth(), totals.profit >= 0) }
        item {
            Button(onClick = { shareReport(context, store.reportText()) }, modifier = Modifier.fillMaxWidth()) {
                Text(t(store, "Share report", "ವರದಿ ಹಂಚಿಕೊಳ್ಳಿ"))
            }
        }
    }
}

@Composable
private fun BottomNav(selected: Screen, onSelect: (Screen) -> Unit) {
    NavigationBar {
        NavigationBarItem(selected = selected == Screen.Dashboard, onClick = { onSelect(Screen.Dashboard) }, icon = { Text("⌂") }, label = { Text("Home") })
        NavigationBarItem(selected = selected == Screen.Income, onClick = { onSelect(Screen.Income) }, icon = { Text("+") }, label = { Text("Milk") })
        NavigationBarItem(selected = selected == Screen.Expense, onClick = { onSelect(Screen.Expense) }, icon = { Text("-") }, label = { Text("Cost") })
        NavigationBarItem(selected = selected == Screen.Cows, onClick = { onSelect(Screen.Cows) }, icon = { Text("C") }, label = { Text("Cows") })
        NavigationBarItem(selected = selected == Screen.Reports, onClick = { onSelect(Screen.Reports) }, icon = { Text("R") }, label = { Text("Reports") })
    }
}

@Composable
private fun MetricCard(title: String, value: String, subtitle: String, positive: Boolean) {
    Card(shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = if (positive) Color(0xFFD8F3DC) else Color(0xFFFFE8E8))) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = Color(0xFF465A4D), fontWeight = FontWeight.SemiBold)
            Text(value, fontWeight = FontWeight.Bold, fontSize = 32.sp, color = if (positive) Color(0xFF1B4332) else Color(0xFFC1121F))
            Text(subtitle, color = Color(0xFF465A4D))
        }
    }
}

@Composable
private fun SmallMetric(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = Color(0xFF5F6F65))
            Text(value, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
    }
}

@Composable
private fun ExpenseBreakdownCard(store: DairyStore, totals: FarmTotals) {
    Card(shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(t(store, "Where money goes", "ಹಣ ಎಲ್ಲಿಗೆ ಹೋಗುತ್ತದೆ"), fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                PieChart(listOf(totals.fodder, totals.medical, totals.labor, totals.other), Modifier.size(132.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Legend(Color(0xFFFF6B35), t(store, "Fodder", "ಮೇವು"), money(totals.fodder))
                    Legend(Color(0xFFE63946), t(store, "Medical", "ವೈದ್ಯಕೀಯ"), money(totals.medical))
                    Legend(Color(0xFF457B9D), t(store, "Labor", "ಕಾರ್ಮಿಕ"), money(totals.labor))
                    Legend(Color(0xFF8D99AE), t(store, "Other", "ಇತರೆ"), money(totals.other))
                }
            }
        }
    }
}

@Composable
private fun PieChart(values: List<Double>, modifier: Modifier) {
    val total = values.sum().takeIf { it > 0.0 } ?: 1.0
    val colors = listOf(Color(0xFFFF6B35), Color(0xFFE63946), Color(0xFF457B9D), Color(0xFF8D99AE))
    Canvas(modifier) {
        var start = -90f
        values.forEachIndexed { index, value ->
            val sweep = (value / total * 360f).toFloat()
            drawArc(colors[index], startAngle = start, sweepAngle = if (value == 0.0) 0f else sweep, useCenter = true)
            start += sweep
        }
        if (values.all { it == 0.0 }) drawCircle(Color(0xFFE9EFEA))
    }
}

@Composable
private fun Legend(color: Color, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(12.dp).background(color, RoundedCornerShape(2.dp)))
        Text("$label: $value", fontSize = 14.sp)
    }
}

@Composable
private fun EntryCard(content: @Composable ColumnScope.() -> Unit) {
    Card(shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            content()
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontWeight = FontWeight.Bold, fontSize = 24.sp)
}

@Composable
private fun ListRow(title: String, subtitle: String, onDelete: (() -> Unit)? = null) {
    Card(shape = RoundedCornerShape(8.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(subtitle, color = Color(0xFF5F6F65), fontSize = 13.sp)
            }
            if (onDelete != null) {
                TextButton(onClick = onDelete) {
                    Text("✕", color = Color(0xFFC1121F), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun t(store: DairyStore, en: String, kn: String): String = if (store.languageKn) kn else en

private fun categoryLabel(store: DairyStore, category: ExpenseCategory): String = when (category) {
    ExpenseCategory.Fodder -> t(store, "Fodder", "ಮೇವು")
    ExpenseCategory.Medical -> t(store, "Medical", "ವೈದ್ಯಕೀಯ")
    ExpenseCategory.Labor -> t(store, "Labor", "ಕಾರ್ಮಿಕ")
    ExpenseCategory.Other -> t(store, "Other", "ಇತರೆ")
}

private fun numericInput(value: String): String = value.filter { it.isDigit() || it == '.' }.let {
    val firstDot = it.indexOf('.')
    if (firstDot == -1) it else it.take(firstDot + 1) + it.drop(firstDot + 1).replace(".", "")
}

private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
private fun currentMonth(): String = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())

private fun money(value: Double): String =
    NumberFormat.getCurrencyInstance(Locale("en", "IN")).format(value)

private fun hash(value: String): String {
    val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    return bytes.joinToString("") { "%02x".format(it) }
}

private fun shareReport(context: Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, "Dairy Farm Profit Report")
        .putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(intent, "Share report"))
}
