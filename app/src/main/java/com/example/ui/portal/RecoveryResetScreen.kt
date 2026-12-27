package com.example.ui.portal

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.security.PasscodeManager
import com.example.security.SecretGateway
import com.example.ui.theme.AccentBlue
import com.example.ui.theme.AccentSoftBlue
import com.example.ui.theme.AppBg
import com.example.ui.theme.DangerRed
import com.example.ui.theme.DangerSoftRed
import com.example.ui.theme.InkDark
import com.example.ui.theme.LineGray
import com.example.ui.theme.MutedGray
import com.example.ui.theme.SurfaceGray
import com.example.util.ExportUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Safe recovery-code passcode rotation screen.
 * Reached stealthily only after PBKDF2 verification of the one-time recovery key
 * (entered as `recovery:XXXX-XXXX-XXXX-XXXX` inside any note editor).
 */
@Composable
fun RecoveryResetScreen(
    verifiedRecoveryCode: String,
    passcodeManager: PasscodeManager,
    onCompleted: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var newCode by remember { mutableStateOf("") }
    var confirmCode by remember { mutableStateOf("") }
    var showNew by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var nextRecoveryKey by remember { mutableStateOf<String?>(null) }
    var savedConfirmed by remember { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf(false) }

    BackHandler(onBack = onCancel)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = AppBg,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 32.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(AccentSoftBlue),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Key,
                        contentDescription = null,
                        tint = AccentBlue,
                        modifier = Modifier.size(24.dp),
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                if (nextRecoveryKey == null) {
                    Text("إعادة تعيين الرمز السري", style = MaterialTheme.typography.headlineMedium, color = InkDark)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "تم التحقق من رمز الاستعادة بنجاح. اختر رمزاً سرياً جديداً، وسيتم إصدار رمز استعادة جديد لمرة واحدة.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedGray,
                        lineHeight = 23.sp,
                    )
                    Spacer(modifier = Modifier.height(24.dp))

                    Text("الرمز السري الجديد", style = MaterialTheme.typography.labelLarge, color = InkDark)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = newCode,
                        onValueChange = { if (it.length <= SecretGateway.MAX_LENGTH) { newCode = it; errorMsg = null } },
                        placeholder = { Text("من 4 إلى 32 حرفاً أو رقماً") },
                        singleLine = true,
                        visualTransformation = if (showNew) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showNew = !showNew }) {
                                Icon(
                                    imageVector = if (showNew) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = "إظهار أو إخفاء الرمز الجديد",
                                    tint = MutedGray,
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentBlue,
                            unfocusedBorderColor = LineGray,
                            focusedContainerColor = AppBg,
                            unfocusedContainerColor = SurfaceGray,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recovery_new_code_input"),
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Text("تأكيد الرمز السري الجديد", style = MaterialTheme.typography.labelLarge, color = InkDark)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = confirmCode,
                        onValueChange = { if (it.length <= SecretGateway.MAX_LENGTH) { confirmCode = it; errorMsg = null } },
                        placeholder = { Text("أعد إدخال الرمز الجديد") },
                        singleLine = true,
                        visualTransformation = if (showConfirm) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showConfirm = !showConfirm }) {
                                Icon(
                                    imageVector = if (showConfirm) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = "إظهار أو إخفاء التأكيد",
                                    tint = MutedGray,
                                )
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentBlue,
                            unfocusedBorderColor = LineGray,
                            focusedContainerColor = AppBg,
                            unfocusedContainerColor = SurfaceGray,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recovery_confirm_code_input"),
                    )

                    if (errorMsg != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(shape = RoundedCornerShape(12.dp), color = DangerSoftRed, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = errorMsg.orEmpty(),
                                color = DangerRed,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(22.dp))

                    Button(
                        onClick = {
                            val validationError = SecretGateway.validateNewPasscode(newCode, confirmCode)
                            if (validationError != null) {
                                errorMsg = validationError
                                return@Button
                            }
                            isSaving = true
                            errorMsg = null
                            scope.launch {
                                val issued = withContext(Dispatchers.Default) {
                                    passcodeManager.resetWithRecoveryCode(verifiedRecoveryCode, newCode)
                                }
                                isSaving = false
                                if (issued == null) {
                                    errorMsg = "تعذّر التحقق من رمز الاستعادة أو انتهت المحاولات مؤقتاً."
                                } else {
                                    newCode = ""
                                    confirmCode = ""
                                    nextRecoveryKey = issued
                                }
                            }
                        },
                        enabled = !isSaving && newCode.isNotEmpty() && confirmCode.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("recovery_save_button"),
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                        } else {
                            Text("حفظ الرمز الجديد", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                        Text("إلغاء والعودة إلى المفكرة", color = MutedGray)
                    }
                } else {
                    Text("رمز الاستعادة الجديد", style = MaterialTheme.typography.headlineMedium, color = InkDark)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "احتفظ بهذا الرمز الجديد في مكان آمن خارج التطبيق. تم إبطال الرمز القديم ولن يُعرض هذا الرمز مجدداً.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedGray,
                        lineHeight = 23.sp,
                    )
                    Spacer(modifier = Modifier.height(22.dp))

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceGray,
                        border = BorderStroke(1.dp, LineGray),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = nextRecoveryKey.orEmpty(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = InkDark,
                                textAlign = TextAlign.Center,
                                letterSpacing = 1.5.sp,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            TextButton(
                                onClick = {
                                    ExportUtils.copyToClipboard(context, "recovery_key", nextRecoveryKey.orEmpty())
                                    copiedFeedback = true
                                },
                            ) {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (copiedFeedback) "تم النسخ" else "نسخ رمز الاستعادة")
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = savedConfirmed, onCheckedChange = { savedConfirmed = it })
                        Text("حفظت رمز الاستعادة الجديد في مكان آمن", style = MaterialTheme.typography.bodyMedium, color = InkDark)
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                    Button(
                        onClick = onCompleted,
                        enabled = savedConfirmed,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("recovery_finish_button"),
                    ) {
                        Text("العودة إلى المفكرة", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
