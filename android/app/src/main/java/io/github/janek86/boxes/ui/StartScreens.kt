package io.github.janek86.boxes.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.janek86.boxes.R
import io.github.janek86.boxes.data.Repository

private const val MIN_PASSWORD = 8

class AuthViewModel(private val repository: Repository) : ActionViewModel() {
    fun submit(email: String, password: String, newAccount: Boolean) = run {
        if (newAccount) repository.signUp(email.trim(), password) else repository.signIn(email.trim(), password)
    }
}

@Composable
fun AuthScreen(model: AuthViewModel) = StartColumn {
    var newAccount by rememberSaveable { mutableStateOf(false) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") } // never written to saved state

    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall)
    OutlinedTextField(
        email, { email = it }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.email)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
    )
    OutlinedTextField(
        password, { password = it }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.password)) },
        supportingText = if (newAccount) ({ Text(stringResource(R.string.password_hint)) }) else null,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
    ErrorText(model.error)
    Button(
        onClick = { model.submit(email, password, newAccount) },
        enabled = !model.busy && "@" in email && password.length >= if (newAccount) MIN_PASSWORD else 1,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(if (newAccount) R.string.sign_up else R.string.sign_in)) }
    TextButton(onClick = {
        newAccount = !newAccount
        model.clearError()
    }) { Text(stringResource(if (newAccount) R.string.to_sign_in else R.string.to_sign_up)) }
}

@Composable
fun HouseholdScreen(home: HomeViewModel) = StartColumn {
    var name by rememberSaveable { mutableStateOf("") }
    var memberName by rememberSaveable { mutableStateOf("") }
    val words = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)

    Text(stringResource(R.string.home_setup_title), style = MaterialTheme.typography.headlineMedium)
    Text(stringResource(R.string.home_setup_text))
    OutlinedTextField(
        name, { name = it.take(100) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.home_name)) }, singleLine = true, keyboardOptions = words,
    )
    OutlinedTextField(
        memberName, { memberName = it.take(60) }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.your_name)) }, singleLine = true, keyboardOptions = words,
    )
    ErrorText(home.error)
    Button(
        onClick = { home.createHousehold(name, memberName) },
        enabled = !home.busy && name.isNotBlank() && memberName.isNotBlank(),
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.create_home)) }
    TextButton(onClick = home::signOut) { Text(stringResource(R.string.sign_out)) }
}

@Composable
fun ErrorText(error: Int?) {
    if (error != null) Text(stringResource(error), color = MaterialTheme.colorScheme.error)
}

@Composable
private fun StartColumn(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
    Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    Alignment.CenterHorizontally,
    content,
)
