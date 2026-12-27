package com.example.ui.portal

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.BuildConfig
import com.example.data.cloud.MessagingRepository
import com.example.data.cloud.signOutGoogle
import com.example.security.SecretGateway
import com.example.ui.notebook.ConfirmDangerDialog
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AccentSoftBlue
import com.example.ui.theme.AppBg
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DangerSoftRed
import com.example.ui.theme.InkDark
import com.example.ui.theme.LineGray
import com.example.ui.theme.MutedGray
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.SuccessSoftGreen
import com.example.ui.theme.SurfaceGray
import com.example.util.ExportUtils
import kotlinx.coroutines.launch

private enum class PortalTab { CHAT, PAIR, SETTINGS }

@Composable
fun MessengerRootScreen(
    currentUserId: String,
    state: MessengerUiState,
    viewModel: MessengerViewModel,
    onLockToNotebook: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    var activeTab by remember { mutableStateOf(PortalTab.CHAT) }
    var showSafetyDialog by remember { mutableStateOf(false) }

    BackHandler {
        viewModel.setOfflineBeforeLock()
        onLockToNotebook()
    }

    LaunchedEffect(state.statusToast) {
        val msg = state.statusToast ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeToast()
    }

    LaunchedEffect(state.errorMessage) {
        val msg = state.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeError()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = AppBg,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(AppBg)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(AccentSoftBlue),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.Lock, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = when (activeTab) {
                                    PortalTab.CHAT -> "المحادثة الخاصة"
                                    PortalTab.PAIR -> "الربط والدعوات"
                                    PortalTab.SETTINGS -> "إعدادات البوابة"
                                },
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                text = if (state.isOnline) "متصل • مشفّر E2EE" else "وضع عدم الاتصال",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.isOnline) SuccessGreen else MutedGray,
                            )
                        }
                    }

                    TextButton(
                        onClick = {
                            viewModel.setOfflineBeforeLock()
                            onLockToNotebook()
                        },
                        modifier = Modifier.testTag("lock_portal_button"),
                    ) {
                        Icon(Icons.Outlined.Lock, contentDescription = "قفل", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("قفل")
                    }
                }
                HorizontalDivider(color = LineGray)
            }
        },
        bottomBar = {
            if (state.myProfile != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AppBg)
                        .navigationBarsPadding(),
                ) {
                    HorizontalDivider(color = LineGray)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(62.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PortalNavTab(
                            label = "المحادثة",
                            icon = Icons.Outlined.ChatBubbleOutline,
                            selected = activeTab == PortalTab.CHAT,
                            badgeCount = state.unreadCount,
                            onClick = { activeTab = PortalTab.CHAT },
                            modifier = Modifier.weight(1f).testTag("portal_tab_chat"),
                        )
                        PortalNavTab(
                            label = "الربط",
                            icon = Icons.Outlined.Link,
                            selected = activeTab == PortalTab.PAIR,
                            onClick = { activeTab = PortalTab.PAIR },
                            modifier = Modifier.weight(1f).testTag("portal_tab_pair"),
                        )
                        PortalNavTab(
                            label = "الإعدادات",
                            icon = Icons.Outlined.Settings,
                            selected = activeTab == PortalTab.SETTINGS,
                            onClick = { activeTab = PortalTab.SETTINGS },
                            modifier = Modifier.weight(1f).testTag("portal_tab_settings"),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
        ) {
            when {
                state.isLoadingProfile -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentBlue)
                    }
                }
                state.myProfile == null -> {
                    ProfileOnboardingScreen(
                        isBusy = state.isBusy,
                        onSaveProfile = { name, username, bio ->
                            viewModel.saveInitialProfile(name, username, bio)
                        },
                    )
                }
                else -> {
                    when (activeTab) {
                        PortalTab.CHAT -> ChatScreen(
                            state = state,
                            currentUserId = currentUserId,
                            viewModel = viewModel,
                            onOpenPairTab = { activeTab = PortalTab.PAIR },
                            onOpenSafetyDialog = { showSafetyDialog = true },
                        )
                        PortalTab.PAIR -> InviteAndPairScreen(
                            state = state,
                            viewModel = viewModel,
                        )
                        PortalTab.SETTINGS -> MessengerSettingsScreen(
                            state = state,
                            viewModel = viewModel,
                            onOpenSafetyDialog = { showSafetyDialog = true },
                            onExportBackup = onExportBackup,
                            onImportBackup = onImportBackup,
                            onSignOut = {
                                signOutGoogle(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    beforeSignOut = { viewModel.setOfflineBeforeLock() },
                                    onComplete = onLockToNotebook,
                                )
                            },
                            onAccountDeleted = {
                                signOutGoogle(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    onComplete = onLockToNotebook,
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    if (showSafetyDialog && state.safetyNumber.isNotBlank()) {
        SafetyNumberDialog(
            safetyNumber = state.safetyNumber,
            isVerified = state.isPeerFingerprintVerified,
            onVerify = {
                viewModel.markSafetyNumberVerified()
                showSafetyDialog = false
            },
            onDismiss = { showSafetyDialog = false },
        )
    }
}

@Composable
private fun PortalNavTab(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    badgeCount: Int = 0,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = if (selected) AccentBlue else MutedGray
    Column(
        modifier = modifier
            .height(62.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box {
            Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(21.dp))
            if (badgeCount > 0) {
                Surface(
                    shape = CircleShape,
                    color = DangerRed,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(16.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (badgeCount > 9) "9+" else badgeCount.toString(),
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun ProfileOnboardingScreen(
    isBusy: Boolean,
    onSaveProfile: (displayName: String, username: String, bio: String) -> Unit,
) {
    var displayName by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var bio by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("إنشاء ملفك الخاص", style = MaterialTheme.typography.headlineMedium)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            "هذا الملف لا يظهر للعامة إطلاقاً، بل يظهر فقط للشخص الواحد الذي تربط معه عبر رمز دعوة.",
            style = MaterialTheme.typography.bodyMedium,
            color = MutedGray,
        )
        Spacer(modifier = Modifier.height(22.dp))

        OutlinedTextField(
            value = displayName,
            onValueChange = { if (it.length <= 60) displayName = it },
            label = { Text("الاسم الظاهر") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("profile_name_input"),
        )
        Spacer(modifier = Modifier.height(14.dp))
        OutlinedTextField(
            value = username,
            onValueChange = { username = MessagingRepository.sanitizeUsername(it).take(24) },
            label = { Text("اسم المستخدم الفريد (a-z, 0-9, _)") },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().testTag("profile_username_input"),
        )
        Spacer(modifier = Modifier.height(14.dp))
        OutlinedTextField(
            value = bio,
            onValueChange = { if (it.length <= 200) bio = it },
            label = { Text("نبذة قصيرة (اختياري)") },
            maxLines = 3,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = { onSaveProfile(displayName, username, bio) },
            enabled = !isBusy && displayName.isNotBlank() && MessagingRepository.USERNAME_REGEX.matches(username),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("create_profile_button"),
        ) {
            if (isBusy) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            else Text("حفظ الملف والمتابعة")
        }
    }
}

@Composable
private fun InviteAndPairScreen(
    state: MessengerUiState,
    viewModel: MessengerViewModel,
) {
    val context = LocalContext.current
    var inviteInput by remember { mutableStateOf("") }
    var showUnlinkConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (state.activePair != null && state.partnerProfile != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceGray,
                    border = BorderStroke(1.dp, LineGray),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(AccentSoftBlue),
                                contentAlignment = Alignment.Center,
                            ) {
                                val avatarBmp = remember(state.partnerProfile.avatarBase64) {
                                    if (state.partnerProfile.avatarBase64.isNotBlank()) {
                                        val b = MessagingRepository.decodeBase64(state.partnerProfile.avatarBase64)
                                        BitmapFactory.decodeByteArray(b, 0, b.size)
                                    } else null
                                }
                                if (avatarBmp != null) {
                                    Image(
                                        bitmap = avatarBmp.asImageBitmap(),
                                        contentDescription = "صورة الشريك",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(Icons.Outlined.PersonOutline, contentDescription = null, tint = AccentBlue)
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(state.partnerProfile.displayName, style = MaterialTheme.typography.titleMedium)
                                Text("@${state.partnerProfile.username}", style = MaterialTheme.typography.bodySmall)
                            }
                            Surface(
                                shape = CircleShape,
                                color = SuccessSoftGreen,
                            ) {
                                Text(
                                    "مرتبط",
                                    color = SuccessGreen,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                        if (state.partnerProfile.bio.isNotBlank()) {
                            Text(state.partnerProfile.bio, style = MaterialTheme.typography.bodySmall, color = MutedGray)
                        }
                        HorizontalDivider(color = LineGray)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { viewModel.toggleBlockPartner(!state.isBlockedByMe) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).testTag("block_partner_button"),
                            ) {
                                Icon(Icons.Outlined.Block, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (state.isBlockedByMe) SuccessGreen else DangerRed)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (state.isBlockedByMe) "إلغاء الحظر" else "حظر", color = if (state.isBlockedByMe) SuccessGreen else DangerRed)
                            }
                            OutlinedButton(
                                onClick = { showUnlinkConfirm = true },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).testTag("unlink_partner_button"),
                            ) {
                                Icon(Icons.Outlined.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp), tint = DangerRed)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("فك الربط", color = DangerRed)
                            }
                        }
                    }
                }
            }
        } else {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceGray,
                    border = BorderStroke(1.dp, LineGray),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("إنشاء رمز دعوة لمرة واحدة", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "أرسل هذا الرمز للشخص الآخر فقط. يُستخدم مرة واحدة وينتهي بعد 24 ساعة، ويمنع الخادم دخول أي شخص ثالث.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedGray,
                        )
                        Button(
                            onClick = { viewModel.createInvitation(24) },
                            enabled = !state.isBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("create_invite_button"),
                        ) {
                            Text("توليد رمز دعوة جديد")
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceGray,
                    border = BorderStroke(1.dp, LineGray),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("قبول رمز دعوة", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = inviteInput,
                            onValueChange = { inviteInput = it.uppercase().replace(Regex("[^A-Z0-9]"), "").take(24) },
                            placeholder = { Text("أدخل الرمز المكون من 16 حرفاً") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = AppBg, unfocusedContainerColor = AppBg),
                            modifier = Modifier.fillMaxWidth().testTag("redeem_invite_input"),
                        )
                        Button(
                            onClick = {
                                viewModel.redeemInvitation(inviteInput)
                                inviteInput = ""
                            },
                            enabled = !state.isBusy && inviteInput.length >= 12,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("redeem_invite_button"),
                        ) {
                            Text("ربط الحساب")
                        }
                    }
                }
            }
        }

        if (state.myInvitations.isNotEmpty()) {
            item {
                Text("سجل دعواتك", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
            }
            items(state.myInvitations, key = { it.id }) { invite ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AppBg,
                    border = BorderStroke(1.dp, LineGray),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = invite.id,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = InkDark,
                            )
                            val expiresMs = invite.expiresAt?.toDate()?.time
                            val remainingHours = expiresMs?.let { ((it - System.currentTimeMillis()) / 3_600_000L) }
                            val isExpired = remainingHours != null && expiresMs <= System.currentTimeMillis()
                            Text(
                                text = when {
                                    invite.status == "active" && isExpired -> "منتهية الصلاحية"
                                    invite.status == "active" && remainingHours != null -> "نشط • متبقٍ نحو ${remainingHours.coerceAtLeast(1)} ساعة"
                                    invite.status == "active" -> "نشط • قابل للاستخدام مرة واحدة"
                                    invite.status == "used" -> "مُستخدم"
                                    else -> "مُلغى"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (invite.status == "active" && !isExpired) SuccessGreen else MutedGray,
                            )
                        }
                        if (invite.status == "active") {
                            Row {
                                IconButton(onClick = {
                                    ExportUtils.copyToClipboard(context, "invite", invite.id)
                                    viewModel.postToast("تم نسخ رمز الدعوة")
                                }) {
                                    Icon(Icons.Outlined.ContentCopy, contentDescription = "نسخ الرمز", tint = AccentBlue)
                                }
                                IconButton(onClick = { viewModel.revokeInvitation(invite.id) }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "إلغاء الدعوة", tint = DangerRed)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showUnlinkConfirm) {
        ConfirmDangerDialog(
            title = "فك الارتباط؟",
            message = "سيتم إنهاء الربط الحالي بين الحسابين. ستحتاج إلى رمز دعوة جديد إذا أردت الربط مرة أخرى.",
            confirmLabel = "فك الارتباط",
            onConfirm = viewModel::unlinkPartner,
            onDismiss = { showUnlinkConfirm = false },
        )
    }
}

@Composable
private fun MessengerSettingsScreen(
    state: MessengerUiState,
    viewModel: MessengerViewModel,
    onOpenSafetyDialog: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onSignOut: () -> Unit,
    onAccountDeleted: () -> Unit,
) {
    val profile = state.myProfile ?: return
    var name by remember(profile.displayName) { mutableStateOf(profile.displayName) }
    var username by remember(profile.username) { mutableStateOf(profile.username) }
    var bio by remember(profile.bio) { mutableStateOf(profile.bio) }
    var showDeleteAccountConfirm by remember { mutableStateOf(false) }
    var showChangePasscodeDialog by remember { mutableStateOf(false) }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.updateProfile(name, username, bio, avatarUri = uri)
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        // Profile editor
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceGray,
                border = BorderStroke(1.dp, LineGray),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(AccentSoftBlue)
                                .clickable {
                                    avatarPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            val bmp = remember(profile.avatarBase64) {
                                if (profile.avatarBase64.isNotBlank()) {
                                    val b = MessagingRepository.decodeBase64(profile.avatarBase64)
                                    BitmapFactory.decodeByteArray(b, 0, b.size)
                                } else null
                            }
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "الصورة الشخصية",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(Icons.Outlined.PersonOutline, contentDescription = null, tint = AccentBlue)
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text("الملف الشخصي", style = MaterialTheme.typography.titleMedium)
                            Text("اضغط على الصورة لتغييرها", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 60) name = it },
                        label = { Text("الاسم الظاهر") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = AppBg, unfocusedContainerColor = AppBg),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = MessagingRepository.sanitizeUsername(it).take(24) },
                        label = { Text("اسم المستخدم") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = AppBg, unfocusedContainerColor = AppBg),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = bio,
                        onValueChange = { if (it.length <= 200) bio = it },
                        label = { Text("النبذة") },
                        maxLines = 2,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = AppBg, unfocusedContainerColor = AppBg),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { viewModel.updateProfile(name, username, bio) },
                        enabled = !state.isBusy && name.isNotBlank() && MessagingRepository.USERNAME_REGEX.matches(username),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("حفظ تعديلات الملف") }
                }
            }
        }

        // Security & E2EE info
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceGray,
                border = BorderStroke(1.dp, LineGray),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("الأمان والتشفير (E2EE)", style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("قفل تلقائي عند مغادرة التطبيق", style = MaterialTheme.typography.bodyMedium)
                            Text("يعيد التطبيق إلى المفكرة لحماية الخصوصية", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = state.securitySettings.autoLockOnBackground,
                            onCheckedChange = {
                                viewModel.updateAutoLock(it, state.securitySettings.autoLockTimeoutSeconds)
                            },
                        )
                    }
                    if (state.securitySettings.autoLockOnBackground) {
                        val timeouts = listOf(0 to "فوري", 30 to "30 ث", 60 to "دقيقة", 300 to "5 د")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            timeouts.forEach { (sec, label) ->
                                FilterChip(
                                    selected = state.securitySettings.autoLockTimeoutSeconds == sec,
                                    onClick = { viewModel.updateAutoLock(true, sec) },
                                    label = { Text(label, fontSize = 11.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AccentSoftBlue,
                                        selectedLabelColor = AccentBlue,
                                    ),
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { showChangePasscodeDialog = true },
                        modifier = Modifier.fillMaxWidth().testTag("change_passcode_button"),
                    ) {
                        Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تغيير الرمز السري")
                    }
                    Text(
                        "بصمة مفتاح جهازك (EC P-256):\n${state.myKeyFingerprint}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = MutedGray,
                    )
                    Text(
                        "تنبيه: المفتاح الخاص يُحفظ محلياً داخل Android Keystore ولا يُرفع للخادم. عند حذف التطبيق أو تبديل الجهاز يتولّد مفتاح جديد ولا يمكن فك تشفير الرسائل القديمة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedGray,
                    )
                    if (state.safetyNumber.isNotBlank()) {
                        OutlinedButton(onClick = onOpenSafetyDialog, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Outlined.VerifiedUser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("عرض والتحقق من رقم الأمان")
                        }
                    }
                }
            }
        }

        // Devices / sessions
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceGray,
                border = BorderStroke(1.dp, LineGray),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Devices, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("الأجهزة والجلسات (${state.myDevices.size})", style = MaterialTheme.typography.titleMedium)
                    }
                    state.myDevices.forEach { dev ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.deviceName, style = MaterialTheme.typography.bodyMedium)
                                Text("الإصدار ${dev.appVersion}", style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = { viewModel.removeDevice(dev.id) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "إزالة الجهاز", tint = DangerRed, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Storage, Backup, Sign out & Delete account
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceGray,
                border = BorderStroke(1.dp, LineGray),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("التخزين والنسخ الاحتياطي", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "المساحة المؤقتة للمرفقات والتصديرات: ${ExportUtils.formatFileSize(state.localStorageBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(onClick = viewModel::clearLocalAttachmentCache, modifier = Modifier.fillMaxWidth()) {
                        Text("تنظيف الملفات المؤقتة")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onExportBackup, modifier = Modifier.weight(1f)) { Text("تصدير المفكرة") }
                        OutlinedButton(onClick = onImportBackup, modifier = Modifier.weight(1f)) { Text("استعادة المفكرة") }
                    }
                    HorizontalDivider(color = LineGray)
                    OutlinedButton(onClick = onSignOut, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("تسجيل الخروج من Google")
                    }
                    Button(
                        onClick = { showDeleteAccountConfirm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = DangerSoftRed, contentColor = DangerRed),
                        modifier = Modifier.fillMaxWidth().testTag("delete_account_button"),
                    ) {
                        Text("حذف الحساب والبيانات السحابية")
                    }
                    Text(
                        "المفكرة • الإصدار ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedGray,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    if (showDeleteAccountConfirm) {
        ConfirmDangerDialog(
            title = "حذف حساب المراسلة؟",
            message = "سيتم حذف ملفك الشخصي ومفتاح التشفير المحلي وفك الارتباط نهائياً. لن تتأثر ملاحظاتك ومهامك المحلية.",
            confirmLabel = "حذف الحساب",
            onConfirm = { viewModel.deleteAccount(onAccountDeleted) },
            onDismiss = { showDeleteAccountConfirm = false },
        )
    }

    if (showChangePasscodeDialog) {
        ChangePasscodeDialog(
            viewModel = viewModel,
            onDismiss = { showChangePasscodeDialog = false },
        )
    }
}

@Composable
private fun ChangePasscodeDialog(
    viewModel: MessengerViewModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var currentCode by remember { mutableStateOf("") }
    var newCode by remember { mutableStateOf("") }
    var confirmCode by remember { mutableStateOf("") }
    var showPasswords by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var issuedRecoveryKey by remember { mutableStateOf<String?>(null) }
    var confirmedSaved by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (issuedRecoveryKey == null) onDismiss() },
        containerColor = AppBg,
        title = {
            Text(
                if (issuedRecoveryKey == null) "تغيير الرمز السري" else "رمز الاستعادة الجديد",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (issuedRecoveryKey == null) {
                    val vis = if (showPasswords) VisualTransformation.None else PasswordVisualTransformation()
                    OutlinedTextField(
                        value = currentCode,
                        onValueChange = { if (it.length <= SecretGateway.MAX_LENGTH) { currentCode = it; errorMsg = null } },
                        label = { Text("الرمز السري الحالي") },
                        singleLine = true,
                        visualTransformation = vis,
                        trailingIcon = {
                            IconButton(onClick = { showPasswords = !showPasswords }) {
                                Icon(
                                    if (showPasswords) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = "إظهار أو إخفاء الرموز",
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("change_current_passcode_input"),
                    )
                    OutlinedTextField(
                        value = newCode,
                        onValueChange = { if (it.length <= SecretGateway.MAX_LENGTH) { newCode = it; errorMsg = null } },
                        label = { Text("الرمز السري الجديد (4-32)") },
                        singleLine = true,
                        visualTransformation = vis,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("change_new_passcode_input"),
                    )
                    OutlinedTextField(
                        value = confirmCode,
                        onValueChange = { if (it.length <= SecretGateway.MAX_LENGTH) { confirmCode = it; errorMsg = null } },
                        label = { Text("تأكيد الرمز الجديد") },
                        singleLine = true,
                        visualTransformation = vis,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("change_confirm_passcode_input"),
                    )
                    errorMsg?.let { msg ->
                        Text(msg, color = DangerRed, style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text(
                        "تم تحديث الرمز السري وإبطال رمز الاستعادة القديم. احفظ الرمز الجديد في مكان آمن:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedGray,
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SurfaceGray,
                        border = BorderStroke(1.dp, LineGray),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = issuedRecoveryKey.orEmpty(),
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = InkDark,
                                textAlign = TextAlign.Center,
                            )
                            TextButton(onClick = {
                                ExportUtils.copyToClipboard(context, "recovery_key", issuedRecoveryKey.orEmpty())
                                copied = true
                            }) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (copied) "تم النسخ" else "نسخ الرمز")
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = confirmedSaved, onCheckedChange = { confirmedSaved = it })
                        Text("حفظت الرمز الجديد", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            if (issuedRecoveryKey == null) {
                Button(
                    enabled = !isSaving && currentCode.isNotEmpty() && newCode.isNotEmpty() && confirmCode.isNotEmpty(),
                    onClick = {
                        isSaving = true
                        errorMsg = null
                        scope.launch {
                            val res = viewModel.changePasscodeWithVerification(currentCode, newCode, confirmCode)
                            isSaving = false
                            res.onSuccess { recovery ->
                                currentCode = ""
                                newCode = ""
                                confirmCode = ""
                                issuedRecoveryKey = recovery
                                viewModel.postToast("تم تغيير الرمز السري بنجاح")
                            }.onFailure { err ->
                                errorMsg = err.message ?: "تعذّر تغيير الرمز السري"
                            }
                        }
                    },
                ) {
                    if (isSaving) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    else Text("حفظ التغيير")
                }
            } else {
                Button(enabled = confirmedSaved, onClick = onDismiss) { Text("تم") }
            }
        },
        dismissButton = {
            if (issuedRecoveryKey == null) {
                TextButton(onClick = onDismiss) { Text("إلغاء") }
            }
        },
    )
}

@Composable
private fun SafetyNumberDialog(
    safetyNumber: String,
    isVerified: Boolean,
    onVerify: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppBg,
        title = { Text("رقم الأمان (E2EE)", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "قارن هذا الرقم مع شريكك عبر وسيلة أخرى للتأكد من عدم وجود أي طرف وسيط:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedGray,
                )
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceGray,
                    border = BorderStroke(1.dp, LineGray),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = safetyNumber,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        textAlign = TextAlign.Center,
                        color = InkDark,
                        modifier = Modifier.padding(16.dp),
                    )
                }
                if (isVerified) {
                    Text("تم تأكيد هذا الرقم سابقاً ✓", color = SuccessGreen, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (!isVerified) {
                Button(onClick = onVerify) { Text("تأكيد المطابقة") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        },
    )
}
