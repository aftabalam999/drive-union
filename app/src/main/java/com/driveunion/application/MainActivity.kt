package com.driveunion.application

import android.accounts.AccountManager
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.common.AccountPicker
import com.driveunion.application.ui.HomeScreen
import com.driveunion.application.ui.MainViewModel
import com.driveunion.application.ui.SignInScreen

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF1B5E20), secondary = Color(0xFF33691E))) {
                val state by vm.state.collectAsStateWithLifecycle()

                val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
                    r.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)?.let(vm::addAccount)
                }
                val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
                    vm.consentResult(r.resultCode == Activity.RESULT_OK)
                }
                val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                    vm.upload(uris)
                }

                LaunchedEffect(state.consent) {
                    state.consent?.let {
                        vm.consentLaunched()
                        consent.launch(IntentSenderRequest.Builder(it.pendingIntent.intentSender).build())
                    }
                }

                val pickAccount = {
                    picker.launch(
                        AccountPicker.newChooseAccountIntent(
                            AccountPicker.AccountChooserOptions.Builder()
                                .setAllowableAccountsTypes(listOf("com.google"))
                                .setAlwaysShowAccountPicker(true)
                                .build()
                        )
                    )
                }

                BackHandler(enabled = state.path.isNotEmpty() || state.query.isNotEmpty()) { vm.back() }

                if (state.accounts.isEmpty()) {
                    SignInScreen(message = state.message, onSignIn = pickAccount)
                } else {
                    HomeScreen(
                        state = state,
                        vm = vm,
                        onAddAccount = pickAccount,
                        onUpload = { files.launch(arrayOf("*/*")) },
                        onOpen = { link ->
                            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                        },
                    )
                }
            }
        }
    }
}
