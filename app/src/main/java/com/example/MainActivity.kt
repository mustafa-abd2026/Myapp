package com.example

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.cloud.MessagingRepository
import com.example.data.local.NoteEntity
import com.example.data.local.NotebookDatabase
import com.example.data.local.NotebookRepository
import com.example.security.PasscodeManager
import com.example.ui.notebook.NoteEditorScreen
import com.example.ui.notebook.NotebookScreen
import com.example.ui.notebook.NotebookViewModel
import com.example.ui.portal.MessengerAuthScreen
import com.example.ui.portal.MessengerRootScreen
import com.example.ui.portal.MessengerViewModel
import com.example.ui.portal.RecoveryResetScreen
import com.example.ui.portal.SetupPasscodeScreen
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AlMufakiraTheme
import com.example.util.NetworkMonitor
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private sealed interface AppScreenState {
    data object Loading : AppScreenState
    data object SetupPasscode : AppScreenState
    data object NotebookHome : AppScreenState
    data class NoteEditor(val note: NoteEntity) : AppScreenState
    data class RecoveryReset(val recoveryCode: String) : AppScreenState
    data object PrivatePortal : AppScreenState
}

class MainActivity : ComponentActivity() {

    private var lastBackgroundMs: Long = 0L
    private var autoLockEnabled: Boolean = true
    private var autoLockTimeoutMs: Long = 30_000L
    private var forceLockCallback: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val db = NotebookDatabase.getInstance(applicationContext)
        val notebookRepo = NotebookRepository(db.notebookDao())
        val passcodeManager = PasscodeManager(applicationContext)
        val networkMonitor = NetworkMonitor(applicationContext)

        setContent {
            AlMufakiraTheme {
                val scope = rememberCoroutineScope()
                var screenState by remember { mutableStateOf<AppScreenState>(AppScreenState.Loading) }

                val notebookVm: NotebookViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer { NotebookViewModel(notebookRepo) }
                    }
                )
                val notebookState by notebookVm.uiState.collectAsStateWithLifecycle()
                val securitySettings by passcodeManager.settingsFlow.collectAsStateWithLifecycle(
                    initialValue = PasscodeManager.SecuritySettings()
                )

                LaunchedEffect(securitySettings.autoLockOnBackground, securitySettings.autoLockTimeoutSeconds) {
                    autoLockEnabled = securitySettings.autoLockOnBackground
                    autoLockTimeoutMs = securitySettings.autoLockTimeoutSeconds * 1000L
                }

                LaunchedEffect(Unit) {
                    val configured = passcodeManager.isConfigured()
                    screenState = if (configured) AppScreenState.NotebookHome else AppScreenState.SetupPasscode
                }

                // Apply FLAG_SECURE whenever on setup, recovery reset, or hidden messaging portal
                val isSensitiveScreen = screenState is AppScreenState.SetupPasscode ||
                    screenState is AppScreenState.RecoveryReset ||
                    screenState is AppScreenState.PrivatePortal
                DisposableEffect(isSensitiveScreen) {
                    if (isSensitiveScreen) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                    onDispose { }
                }

                DisposableEffect(Unit) {
                    forceLockCallback = {
                        if (screenState is AppScreenState.PrivatePortal) {
                            screenState = AppScreenState.NotebookHome
                        }
                    }
                    onDispose {
                        forceLockCallback = null
                        networkMonitor.unregister()
                    }
                }

                // Zero-permission SAF JSON backup export & restore
                val exportBackupLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/json")
                ) { uri ->
                    if (uri != null) {
                        scope.launch {
                            try {
                                val json = notebookVm.exportBackupJson()
                                contentResolver.openOutputStream(uri)?.use { out ->
                                    out.write(json.toByteArray(Charsets.UTF_8))
                                }
                                notebookVm.postToast("تم تصدير النسخة الاحتياطية بنجاح")
                            } catch (_: Exception) {
                                notebookVm.postToast("تعذّر حفظ ملف النسخة الاحتياطية")
                            }
                        }
                    }
                }

                val importBackupLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        scope.launch {
                            try {
                                val json = contentResolver.openInputStream(uri)?.use {
                                    it.bufferedReader(Charsets.UTF_8).readText()
                                } ?: return@launch
                                notebookVm.importBackupJson(json)
                            } catch (_: Exception) {
                                notebookVm.postToast("تعذّرت قراءة ملف النسخة الاحتياطية")
                            }
                        }
                    }
                }

                when (val current = screenState) {
                    AppScreenState.Loading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = AccentBlue)
                        }
                    }
                    AppScreenState.SetupPasscode -> {
                        SetupPasscodeScreen(
                            passcodeManager = passcodeManager,
                            onSetupCompleted = { screenState = AppScreenState.NotebookHome },
                        )
                    }
                    AppScreenState.NotebookHome -> {
                        NotebookScreen(
                            state = notebookState,
                            viewModel = notebookVm,
                            onOpenNote = { note -> screenState = AppScreenState.NoteEditor(note) },
                            onExportBackup = {
                                exportBackupLauncher.launch("almufakira_backup_${System.currentTimeMillis()}.json")
                            },
                            onImportBackup = {
                                importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                        )
                    }
                    is AppScreenState.NoteEditor -> {
                        NoteEditorScreen(
                            initialNote = current.note,
                            categories = notebookState.categories,
                            allNotes = notebookState.allNotes,
                            passcodeManager = passcodeManager,
                            onSave = notebookVm::saveNote,
                            onDelete = { id -> notebookVm.deleteNote(id, showToast = false) },
                            onBack = { screenState = AppScreenState.NotebookHome },
                            onSecretUnlocked = { screenState = AppScreenState.PrivatePortal },
                            onRecoveryResetTriggered = { code -> screenState = AppScreenState.RecoveryReset(code) },
                        )
                    }
                    is AppScreenState.RecoveryReset -> {
                        RecoveryResetScreen(
                            verifiedRecoveryCode = current.recoveryCode,
                            passcodeManager = passcodeManager,
                            onCompleted = { screenState = AppScreenState.NotebookHome },
                            onCancel = { screenState = AppScreenState.NotebookHome },
                        )
                    }
                    AppScreenState.PrivatePortal -> {
                        PortalAuthGate(
                            localRepo = notebookRepo,
                            passcodeManager = passcodeManager,
                            networkMonitor = networkMonitor,
                            onLockToNotebook = { screenState = AppScreenState.NotebookHome },
                            onExportBackup = {
                                exportBackupLauncher.launch("almufakira_backup_${System.currentTimeMillis()}.json")
                            },
                            onImportBackup = {
                                importBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        lastBackgroundMs = System.currentTimeMillis()
        if (autoLockEnabled && autoLockTimeoutMs == 0L) {
            forceLockCallback?.invoke()
        }
    }

    override fun onStart() {
        super.onStart()
        if (autoLockEnabled && lastBackgroundMs > 0L) {
            val elapsed = System.currentTimeMillis() - lastBackgroundMs
            if (elapsed >= autoLockTimeoutMs) {
                forceLockCallback?.invoke()
            }
        }
    }
}

@Composable
private fun PortalAuthGate(
    localRepo: NotebookRepository,
    passcodeManager: PasscodeManager,
    networkMonitor: NetworkMonitor,
    onLockToNotebook: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth -> currentUser = auth.currentUser }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        MessengerAuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser },
            onLockToNotebook = onLockToNotebook,
        )
    } else {
        val uid = user.uid
        key(uid) {
            val messengerVm: MessengerViewModel = viewModel(
                key = uid,
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY])
                        val dbId = app.getString(R.string.firestore_database_id)
                        val firestore = FirebaseFirestore.getInstance(dbId)
                        val cloudRepo = MessagingRepository(firestore)
                        MessengerViewModel(
                            appContext = app,
                            currentUserId = uid,
                            cloudRepo = cloudRepo,
                            localRepo = localRepo,
                            passcodeManager = passcodeManager,
                            networkMonitor = networkMonitor,
                        )
                    }
                },
            )
            val state by messengerVm.uiState.collectAsStateWithLifecycle()
            MessengerRootScreen(
                currentUserId = uid,
                state = state,
                viewModel = messengerVm,
                onLockToNotebook = onLockToNotebook,
                onExportBackup = onExportBackup,
                onImportBackup = onImportBackup,
            )
        }
    }
}
