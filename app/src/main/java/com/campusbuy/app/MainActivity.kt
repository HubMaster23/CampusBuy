package com.campusbuy.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.status.SessionStatus

class MainActivity : ComponentActivity() {
    private val route = mutableStateOf<String?>(null)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Local.init(this); Notifier.init(this)
        route.value = intent.getStringExtra("route")
        setContent {
            val scheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme(primary = Color(0xFF1565C0))
            MaterialTheme(colorScheme = scheme) { App(route) }
        }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); route.value = intent.getStringExtra("route") }
}

@Composable fun App(route: MutableState<String?>) {
    val status by supabase.auth.sessionStatus.collectAsState()
    // Mantiene Main (y su navegación) vivo mientras la sesión se reinicializa, para no volver a "Inicio"
    var wasAuth by rememberSaveable { mutableStateOf(false) }
    if (status is SessionStatus.Authenticated) wasAuth = true
    else if (status is SessionStatus.NotAuthenticated) wasAuth = false
    Surface(Modifier.fillMaxSize()) {
        when {
            status is SessionStatus.Authenticated || (wasAuth && status is SessionStatus.Initializing) -> Main(route)
            status is SessionStatus.Initializing -> Box(Modifier.fillMaxSize(), Alignment.Center) {   // pantalla de bienvenida
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("CampusBuy", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
                    CircularProgressIndicator()
                }
            }
            else -> AuthNav()
        }
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

@Composable fun Main(pending: MutableState<String?>) {
    val nav = rememberNavController(); val ctx = LocalContext.current
    val tabs = listOf(Tab("home", "Inicio", Icons.Default.Home), Tab("fav", "Favoritos", Icons.Default.Favorite),
        Tab("chats", "Mensajes", Icons.Default.Email), Tab("mine", "Vender", Icons.Default.Store),
        Tab("profile", "Perfil", Icons.Default.Person))

    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        Local.load()
        //Notifier.show(ctx, "Prueba", "Si ves esto, las notificaciones funcionan", "home")
        if (Build.VERSION.SDK_INT >= 33) perm.launch(Manifest.permission.POST_NOTIFICATIONS)
        runCatching { Repo.checkSuspended() }
    }
    LaunchedEffect(Unit) {
        try { Notifier.listen(ctx.applicationContext) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { ctx.toast("Tiempo real: ${e.message}") }
    }
    LaunchedEffect(pending.value) { pending.value?.let { nav.navigate(it) { launchSingleTop = true }; pending.value = null } }

    val cur = nav.currentBackStackEntryAsState().value?.destination?.route
    Scaffold(bottomBar = {
        if (tabs.any { it.route == cur }) NavigationBar {
            tabs.forEach { t ->
                NavigationBarItem(selected = cur == t.route, icon = { Icon(t.icon, t.label) }, label = { Text(t.label) },
                    onClick = { nav.navigate(t.route) { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true } })
            }
        }
    }) { pad ->
        NavHost(nav, "home", Modifier.padding(pad)) {
            composable("home") { HomeScreen(nav) }
            composable("fav") { FavoritesScreen(nav) }
            composable("chats") { ChatsScreen(nav) }
            composable("mine") { MyListingsScreen(nav) }
            composable("profile") { ProfileScreen(nav) }
            composable("cart") { CartScreen(nav) }
            composable("publish") { PublishScreen(nav) }
            composable("detail/{id}", listOf(navArgument("id") { type = NavType.StringType })) {
                DetailScreen(it.arguments!!.getString("id")!!, nav) }
            composable("edit/{id}") { EditScreen(it.arguments!!.getString("id")!!, nav) }
            composable("chat/{uid}") { ChatScreen(it.arguments!!.getString("uid")!!, nav) }
            composable("orders/{kind}") { OrdersScreen(it.arguments!!.getString("kind")!!, nav) }
        }
    }
}
