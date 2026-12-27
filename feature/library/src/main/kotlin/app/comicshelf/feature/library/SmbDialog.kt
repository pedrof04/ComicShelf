package app.comicshelf.feature.library

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import app.comicshelf.core.model.ErrorLog
import app.comicshelf.core.model.SmbAddress
import app.comicshelf.core.source.ConnectionResult
import app.comicshelf.core.source.SmbParams
import kotlinx.coroutines.launch

private const val LOCAL_NETWORK_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
private const val API_ANDROID_17 = 37

/**
 * Formulário para adicionar uma NAS (SMB). A permissão de rede local só é pedida aqui.
 * A palavra-passe não fica no estado guardado do ecrã nem em registos.
 */
@Composable
internal fun SmbDialog(vm: LibraryViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val res = LocalResources.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var share by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var okParams by remember { mutableStateOf<String?>(null) }
    val current = "$host|$share|$path|$user|${password.hashCode()}"

    fun params() = SmbParams(host, share, path, user, password.toCharArray())

    fun runTest() {
        testing = true
        result = null
        scope.launch {
            val r = vm.testSmb(params())
            result = when (r) {
                is ConnectionResult.Ok -> {
                    okParams = current
                    res.getString(R.string.smb_ok, r.millis, r.total)
                }
                is ConnectionResult.Failed -> {
                    okParams = null
                    ErrorLog.record("Teste SMB (${r.kind})", RuntimeException(r.detail))
                    res.getString(r.kind.messageRes())
                }
            }
            testing = false
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) runTest() else result = res.getString(R.string.smb_permission_denied)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MenuShape,
        title = { Text(stringResource(R.string.smb_add_title)) },
        text = {
            Column(
                Modifier.widthIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.smb_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(host, { host = it }, label = { Text(stringResource(R.string.smb_host)) }, singleLine = true, modifier = Modifier.weight(1.3f))
                    OutlinedTextField(share, { share = it }, label = { Text(stringResource(R.string.smb_share)) }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(path, { path = it }, label = { Text(stringResource(R.string.smb_path)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(user, { user = it }, label = { Text(stringResource(R.string.smb_user)) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(
                        password, { password = it },
                        label = { Text(stringResource(R.string.smb_password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedButton(
                    enabled = !testing && SmbAddress.parse(host, share, path).let { it.host.isNotEmpty() && it.share.isNotEmpty() },
                    onClick = {
                        val needsPermission = Build.VERSION.SDK_INT >= API_ANDROID_17 &&
                            ContextCompat.checkSelfPermission(context, LOCAL_NETWORK_PERMISSION) != PackageManager.PERMISSION_GRANTED
                        if (needsPermission) permission.launch(LOCAL_NETWORK_PERMISSION) else runTest()
                    },
                ) { Text(stringResource(if (testing) R.string.smb_testing else R.string.smb_test)) }
                result?.let { Text(it, fontSize = 14.sp, color = if (okParams == current) Color(0xFF2E7D32) else Accent) }
                Text(stringResource(R.string.smb_readonly), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            // Só se guarda depois de um teste com sucesso com estes mesmos dados.
            Button(enabled = okParams == current, onClick = { vm.addSmb(name, params()); onDismiss() }) {
                Text(stringResource(R.string.smb_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

internal fun ConnectionResult.Kind.messageRes() = when (this) {
    ConnectionResult.Kind.HOST_NOT_FOUND -> R.string.smb_host_not_found
    ConnectionResult.Kind.TIMEOUT -> R.string.smb_timeout
    ConnectionResult.Kind.AUTH_REFUSED -> R.string.smb_auth_refused
    ConnectionResult.Kind.SHARE_NOT_FOUND -> R.string.smb_share_not_found
    ConnectionResult.Kind.PATH_NOT_FOUND -> R.string.smb_path_not_found
    ConnectionResult.Kind.LOCAL_NETWORK_BLOCKED -> R.string.smb_local_blocked
    ConnectionResult.Kind.OTHER -> R.string.smb_other
}
