package com.example.data.cloud

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

/**
 * Structured JSON Firestore error logger conforming to required diagnostics contract.
 * Never logs message plaintext or cryptographic secrets.
 */
fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?,
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = try {
        FirebaseAuth.getInstance().currentUser
    } catch (_: Exception) {
        null
    }

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

fun friendlyArabicFirestoreError(exception: Throwable): String {
    val msg = exception.message.orEmpty()
    return when {
        exception is FirebaseFirestoreException && exception.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "تعذّر إتمام العملية بسبب قيود الأمان أو الحظر أو انتهاء صلاحية الدعوة."
        msg.contains("Quota exceeded", ignoreCase = true) ->
            "تم بلوغ الحد اليومي المجاني لقاعدة البيانات. يُعاد ضبطه غداً."
        exception is FirebaseFirestoreException && exception.code == FirebaseFirestoreException.Code.UNAVAILABLE ->
            "لا يوجد اتصال بالخادم حالياً. ستُحفظ رسالتك للإرسال عند عودة الإنترنت."
        exception is FirebaseFirestoreException && exception.code == FirebaseFirestoreException.Code.NOT_FOUND ->
            "العنصر المطلوب غير موجود أو تمت إزالته."
        msg.isNotBlank() -> msg
        else -> "حدث خطأ غير متوقع في الاتصال."
    }
}
