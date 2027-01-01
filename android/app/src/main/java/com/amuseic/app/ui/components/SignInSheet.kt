package com.amuseic.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.amuseic.app.R
import com.amuseic.app.ui.amuseicString

private enum class SignInMode { AppleAccount, UserToken }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignInSheet(
    busy: Boolean,
    needs2fa: Boolean,
    error: String,
    onDismiss: () -> Unit,
    onSignInAppleAccount: (email: String, password: String, otp: String) -> Unit,
    onSubmit2fa: (code: String) -> Unit,
    onCancel2fa: () -> Unit,
    onImportUserToken: (token: String, storefront: String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var mode by remember { mutableStateOf(SignInMode.AppleAccount) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var otpCode by remember { mutableStateOf("") }
    var userToken by remember { mutableStateOf("") }
    var storefront by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = scheme.surfaceContainerLow,
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = scheme.onSurfaceVariant.copy(alpha = 0.35f),
            )
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = amuseicString(R.string.ase_web_platform_shared_ax_signin),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = scheme.onSurface,
            )

            ExpressiveConnectedButtonGroup(
                options = listOf(
                    SignInMode.AppleAccount to "Apple Account",
                    SignInMode.UserToken to "Media User Token",
                ),
                selected = mode,
                onSelect = { if (!busy) mode = it },
                height = 44.dp,
            )

            if (mode == SignInMode.AppleAccount) {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    singleLine = true,
                    enabled = !busy && !needs2fa,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next,
                    ),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    enabled = !busy && !needs2fa,
                    visualTransformation = if (showPassword) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                        IconButton(
                            onClick = { showPassword = !showPassword },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = if (showPassword) {
                                    Icons.Outlined.VisibilityOff
                                } else {
                                    Icons.Outlined.Visibility
                                },
                                contentDescription = if (showPassword) "Hide password" else "Show password",
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (!busy && email.isNotBlank() && password.isNotEmpty()) {
                                onSignInAppleAccount(email, password, otpCode)
                            }
                        },
                    ),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )

                AnimatedVisibility(visible = needs2fa) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Enter the 6-digit verification code sent to your Apple device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = otpCode,
                            onValueChange = { value ->
                                otpCode = value.filter(Char::isDigit).take(6)
                            },
                            label = { Text("Verification Code") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.NumberPassword,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    if (otpCode.isNotBlank()) onSubmit2fa(otpCode)
                                },
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                            OutlinedButton(
                                onClick = {
                                    otpCode = ""
                                    onCancel2fa()
                                },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(amuseicString(R.string.ase_web_music_cancel))
                            }
                            @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                            FilledTonalButton(
                                onClick = { onSubmit2fa(otpCode) },
                                enabled = otpCode.isNotBlank(),
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.weight(1f),
                            ) {
                                @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                                Text("Verify", style = MaterialTheme.typography.labelLargeEmphasized)
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = userToken,
                    onValueChange = { userToken = it },
                    label = { Text("Media User Token") },
                    minLines = 2,
                    maxLines = 4,
                    enabled = !busy,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = storefront,
                    onValueChange = { storefront = it.lowercase().take(4) },
                    label = { Text("Storefront (optional, e.g. us, id)") },
                    singleLine = true,
                    enabled = !busy,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (error.isNotBlank()) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                )
            }

            if (!needs2fa) {
                Spacer(modifier = Modifier.height(2.dp))
                if (busy) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ExpressiveLoadingIndicator(modifier = Modifier.size(38.dp))
                    }
                } else {
                    ExpressiveActionPill(
                        label = amuseicString(R.string.ase_web_platform_shared_ax_signin),
                        onClick = {
                            if (mode == SignInMode.AppleAccount) {
                                onSignInAppleAccount(email, password, otpCode)
                            } else {
                                onImportUserToken(userToken, storefront)
                            }
                        },
                        enabled = when (mode) {
                            SignInMode.AppleAccount -> email.isNotBlank() && password.isNotEmpty()
                            SignInMode.UserToken -> userToken.isNotBlank()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}
