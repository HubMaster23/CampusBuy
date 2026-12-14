package com.campusbuy.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

@Composable fun AuthNav() {
    var register by remember { mutableStateOf(false) }
    if (register) RegisterScreen { register = false } else LoginScreen { register = true }
}

@Composable private fun AuthForm(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Text("CampusBuy", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable fun LoginScreen(onRegister: () -> Unit) {
    var mail by remember { mutableStateOf("") }; var pass by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
    val run = rememberRunner()
    AuthForm("Iniciar sesión") {
        OutlinedTextField(mail, { mail = it }, Modifier.fillMaxWidth(), label = { Text("Correo institucional") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), label = { Text("Contraseña") },
            singleLine = true, visualTransformation = PasswordVisualTransformation())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button({
            if (mail.isBlank() || pass.isBlank()) { error = "Escribe tu correo y contraseña"; return@Button }
            busy = true; error = null
            run {
                try { Repo.signIn(mail.trim(), pass) }
                catch (e: Exception) {
                    error = if (e.message?.startsWith("Tu cuenta") == true) e.message else "Correo o contraseña incorrectos"
                } finally { busy = false }
            }
        }, Modifier.fillMaxWidth(), enabled = !busy) { Text(if (busy) "Entrando..." else "Entrar") }
        TextButton(onRegister, Modifier.fillMaxWidth()) { Text("¿No tienes cuenta? Crear una") }
    }
}

@Composable fun RegisterScreen(onBack: () -> Unit) {
    var name by remember { mutableStateOf("") }; var mail by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }; var info by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val run = rememberRunner()
    AuthForm("Crear cuenta") {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true)
        OutlinedTextField(mail, { mail = it }, Modifier.fillMaxWidth(), label = { Text("Correo institucional") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth(), label = { Text("Contraseña (mín. 6)") },
            singleLine = true, visualTransformation = PasswordVisualTransformation())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        info?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        Button({
            error = when {
                name.isBlank() || mail.isBlank() || pass.isBlank() -> "Todos los campos son obligatorios"
                !mail.trim().endsWith(Config.DOMAIN, ignoreCase = true) -> "Usa tu correo institucional (${Config.DOMAIN})"
                pass.length < 6 -> "La contraseña debe tener al menos 6 caracteres"
                else -> null
            }
            if (error != null) return@Button
            busy = true
            run {
                try {
                    Repo.signUp(name.trim(), mail.trim(), pass)
                    if (Repo.uid == null) info = "Cuenta creada. Confirma tu correo e inicia sesión."
                } catch (e: Exception) {
                    error = if (e.message?.contains("already", true) == true || e.message?.contains("registered", true) == true)
                        "Ese correo ya tiene una cuenta" else (e.message ?: "No se pudo registrar")
                } finally { busy = false }
            }
        }, Modifier.fillMaxWidth(), enabled = !busy) { Text(if (busy) "Creando..." else "Registrarme") }
        TextButton(onBack, Modifier.fillMaxWidth()) { Text("Ya tengo cuenta") }
    }
}
