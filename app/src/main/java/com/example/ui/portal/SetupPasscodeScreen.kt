package com.example.ui.portal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.outlined.Lock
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
 * First-launch setup screen matching the original #setup-root prototype design,
 * enhanced with PBKDF2-HMAC-SHA256 hashing and a one-time hashed recovery key.
 */
@Composable
fun SetupPasscodeScreen(
    passcodeManager: PasscodeManager,
    onSetupCompleted: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var code by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var showCode by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var recoveryKey by remember { mutableStateOf<String?>(null) }
    var savedConfirmed by remember { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf(false) }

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
                        imageVector = if (recoveryKey == null) Icons.Outlined.Lock else Icons.Outlined.Key,
                        contentDescription = null,
                        tint = AccentBlue,
                        modifier = Modifier.size(24.dp),
                    )
                }

                Spacer(modifier = Modifier.height(22.dp))

                if (recoveryKey == null) {
                    Text(
                        text = "الإعداد الأولي",
                        style = MaterialTheme.typography.headlineMedium,
                        color = InkDark,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "اختر رمزاً سرياً خاصاً بك. بعد إتمام الإعداد سيفتح التطبيق على المفكرة بصورة طبيعية تماماً، ولن تظهر أي إشارة لوجود نظام مراسلة بداخله. اكتب الرمز لاحقاً داخل أي ملاحظة لفتح البوابة الخاصة.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedGray,
                        lineHeight = 23.sp,
                    )

                    Spacer(modifier = Modifier.height(26.dp))

                    Text("الرمز السري", style = MaterialTheme.typography.labelLarge, color = InkDark)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = code,
                        onValueChange = { if (it.length <= SecretGateway.MAX_LENGTH) { code = it; errorMsg = null } },
                        placeholder = { Text("من 4 إلى 32 حرفاً أو رقماً") },
                        singleLine = true,
                        visualTransformation = if (showCode) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showCode = !showCode }) {
                                Icon(
                                    imageVector = if (showCode) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = "إظهار أو إخفاء الرمز السري",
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
                            .testTag("setup_code_input"),
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    Text("تأكيد الرمز السري", style = MaterialTheme.typography.labelLarge, color = InkDark)
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { if (it.length <= SecretGateway.MAX_LENGTH) { confirm = it; errorMsg = null } },
                        placeholder = { Text("أعد إدخال الرمز السري") },
                        singleLine = true,
                        visualTransformation = if (showConfirm) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showConfirm = !showConfirm }) {
                                Icon(
                                    imageVector = if (showConfirm) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = "إظهار أو إخفاء تأكيد الرمز",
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
                            .testTag("setup_confirm_input"),
                    )

                    if (errorMsg != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = DangerSoftRed,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = errorMsg.orEmpty(),
                                color = DangerRed,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(24.dp))

                    Button(
                        onClick = {
                            val validationError = SecretGateway.validateNewPasscode(code, confirm)
                            if (validationError != null) {
                                errorMsg = validationError
                                return@Button
                            }
                            isSaving = true
                            errorMsg = null
                            scope.launch {
                                val generatedRecovery = withContext(Dispatchers.Default) {
                                    passcodeManager.configurePasscode(code)
                                }
                                code = ""
                                confirm = ""
                                isSaving = false
                                recoveryKey = generatedRecovery
                            }
                        },
                        enabled = !isSaving && code.isNotEmpty() && confirm.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("setup_submit_button"),
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp),
                            )
                        } else {
                            Text("حفظ والانتقال إلى المفكرة", fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Text(
                        text = "رمز الاستعادة لمرة واحدة",
                        style = MaterialTheme.typography.headlineMedium,
                        color = InkDark,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "احتفظ بهذا الرمز في مكان آمن خارج التطبيق. يُخزّن لدينا كتجزئة مشفرة (PBKDF2) فقط ولن يُعرض مجدداً.",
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
                                text = recoveryKey.orEmpty(),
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
                                    ExportUtils.copyToClipboard(context, "recovery_key", recoveryKey.orEmpty())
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = savedConfirmed,
                            onCheckedChange = { savedConfirmed = it },
                            modifier = Modifier.testTag("recovery_confirm_checkbox"),
                        )
                        Text(
                            text = "حفظت رمز الاستعادة في مكان آمن",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkDark,
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Button(
                        onClick = onSetupCompleted,
                        enabled = savedConfirmed,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("finish_setup_button"),
                    ) {
                        Text("فتح المفكرة", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
