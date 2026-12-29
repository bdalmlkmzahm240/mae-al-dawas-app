package com.maealdawas.app.screens.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.maealdawas.app.data.SupabaseClient
import com.maealdawas.app.security.InputValidation
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(
    onLoginSuccess: (String) -> Unit
) {
    val scope = rememberCoroutineScope()

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isRegister by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "مياه الدواس",
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.primary
        )

        Spacer(Modifier.height(8.dp))

        Text(
            text = if (isRegister) "إنشاء حساب موزع جديد" else "تسجيل الدخول",
            style = MaterialTheme.typography.titleLarge
        )

        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = email,
            onValueChange = {
                if (it.length <= 254) {
                    email = it
                    message = ""
                }
            },
            label = { Text("البريد الإلكتروني") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = !loading,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
        )

        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = password,
            onValueChange = {
                if (it.length <= InputValidation.MAX_PASSWORD_LENGTH) {
                    password = it
                    message = ""
                }
            },
            label = { Text("كلمة المرور") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = !loading,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = if (showPassword) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                TextButton(
                    enabled = !loading,
                    onClick = { showPassword = !showPassword }
                ) {
                    Text(if (showPassword) "إخفاء" else "إظهار")
                }
            }
        )

        Spacer(Modifier.height(20.dp))

        Button(
            enabled = !loading,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
                val cleanEmail = email.trim()

                if (!InputValidation.isValidEmail(cleanEmail)) {
                    message = "أدخل بريداً إلكترونياً صحيحاً."
                    return@Button
                }

                val minLen = if (isRegister) {
                    InputValidation.MIN_REGISTER_PASSWORD_LENGTH
                } else {
                    InputValidation.MIN_LOGIN_PASSWORD_LENGTH
                }

                if (password.isBlank() || password.length < minLen) {
                    message = if (isRegister) {
                        "كلمة المرور للحساب الجديد يجب ألا تقل عن 8 أحرف."
                    } else {
                        "كلمة المرور يجب ألا تقل عن 6 أحرف."
                    }
                    return@Button
                }

                val submittedPassword = password
                loading = true
                message = ""

                scope.launch {
                    try {
                        if (isRegister) {
                            SupabaseClient.client.auth.signUpWith(Email) {
                                this.email = cleanEmail
                                this.password = submittedPassword
                            }
                            // Clear password immediately and avoid keeping an unverified session open.
                            password = ""
                            showPassword = false
                            SupabaseClient.safeSignOut()

                            message =
                                "تم إرسال طلب التسجيل. إذا كان البريد صالحاً سيصلك تأكيد لإكمال تفعيل الحساب."
                        } else {
                            SupabaseClient.client.auth.signInWith(Email) {
                                this.email = cleanEmail
                                this.password = submittedPassword
                            }

                            val role = SupabaseClient.getActiveRole()
                            password = ""
                            showPassword = false
                            onLoginSuccess(role)
                        }
                    } catch (e: Exception) {
                        SupabaseClient.safeSignOut()
                        message = InputValidation.sanitizeErrorMessage(
                            e,
                            if (isRegister) {
                                "تعذر إنشاء الحساب. تحقق من البيانات والاتصال."
                            } else {
                                "تعذر تسجيل الدخول. تحقق من البيانات والاتصال."
                            }
                        )
                    } finally {
                        loading = false
                    }
                }
            }
        ) {
            Text(
                when {
                    loading -> "يرجى الانتظار..."
                    isRegister -> "إنشاء حساب موزع"
                    else -> "دخول"
                }
            )
        }

        TextButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = !loading,
            onClick = {
                isRegister = !isRegister
                password = ""
                showPassword = false
                message = ""
            }
        ) {
            Text(
                if (isRegister) {
                    "لدي حساب بالفعل"
                } else {
                    "إنشاء حساب موزع جديد"
                }
            )
        }

        Spacer(Modifier.height(12.dp))

        Text(
            text = message,
            color = if (message.startsWith("تم إرسال")) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.error
            },
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
