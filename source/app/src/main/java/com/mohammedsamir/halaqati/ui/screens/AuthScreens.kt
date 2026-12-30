@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mohammedsamir.halaqati.ui.screens

import com.mohammedsamir.halaqati.ui.components.HalaqatiAlertDialog

import com.mohammedsamir.halaqati.ui.theme.motionEnter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import com.mohammedsamir.halaqati.R
import com.mohammedsamir.halaqati.model.Profile
import com.mohammedsamir.halaqati.model.UserRole
import com.mohammedsamir.halaqati.ui.components.nourHeroFill
import com.mohammedsamir.halaqati.ui.components.StateNotice
import com.mohammedsamir.halaqati.ui.theme.HalaqatiDesignColors
import com.mohammedsamir.halaqati.ui.theme.HalaqatiUiTokens
import com.mohammedsamir.halaqati.ui.auth.NativeGoogleSignIn
import kotlinx.coroutines.launch

private val SELF_REGISTER_ROLES = listOf(
    "guardian" to "ولي أمر",
    "student" to "طالب",
    "teacher" to "محفّظ الحلقة",
    "supervisor" to "مشرف الحلقات",
    "observer" to "مانح",
)

@Composable
private fun GoogleGIcon(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = Color.White,
        border = BorderStroke(0.5.dp, Color(0xFFDADCE0)),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
        ) {
            val stroke = size.minDimension * 0.22f
            val diameter = size.minDimension - stroke
            val topLeft = Offset(stroke / 2f, stroke / 2f)
            val arcSize = Size(diameter, diameter)
            val strokeStyle = Stroke(width = stroke, cap = StrokeCap.Butt)

            // Red top arc
            drawArc(
                color = Color(0xFFEA4335),
                startAngle = -140f,
                sweepAngle = 98f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = strokeStyle,
            )
            // Yellow left arc
            drawArc(
                color = Color(0xFFFBBC05),
                startAngle = 140f,
                sweepAngle = 80f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = strokeStyle,
            )
            // Green bottom arc
            drawArc(
                color = Color(0xFF34A853),
                startAngle = 42f,
                sweepAngle = 98f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = strokeStyle,
            )
            // Blue bottom-right arc
            drawArc(
                color = Color(0xFF4285F4),
                startAngle = -8f,
                sweepAngle = 52f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = strokeStyle,
            )
            // Blue horizontal bar
            val cy = size.height * 0.5f
            drawLine(
                color = Color(0xFF4285F4),
                start = Offset(size.width * 0.5f, cy),
                end = Offset(size.width - stroke * 0.15f, cy),
                strokeWidth = stroke,
                cap = StrokeCap.Butt,
            )
        }
    }
}

@Composable
private fun RoleSelectorGrid(
    selectedRole: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SELF_REGISTER_ROLES.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowItems.forEach { (value, label) ->
                    val selected = selectedRole == value
                    Surface(
                        selected = selected,
                        onClick = { onSelect(value) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = HalaqatiUiTokens.TouchTarget),
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                if (rowItems.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun AuthScreen(
    error: String? = null,
    onLogin: (String, String) -> Unit,
    onRegister: (String, String, String, String, String) -> Unit,
    onGoogleIdToken: (String, String) -> Unit,
    onGoogleOAuthUrl: () -> String,
    onResetPassword: (String, (String) -> Unit) -> Unit,
    initialRegister: Boolean = false,
    onExplore: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var register by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initialRegister) }
    var requestedRole by remember { mutableStateOf("guardian") }
    var resetDialog by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }
    var googleBusy by remember { mutableStateOf(false) }
    var brandVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { brandVisible = true }

    val statusTop = maxOf(
        WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
        WindowInsets.displayCutout.asPaddingValues().calculateTopPadding(),
    )

    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .verticalScroll(rememberScrollState())
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Compact ornamented emerald+gold header (~130-145dp + status bar inset) so login fits in one viewport.
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                    .nourHeroFill(MaterialTheme.colorScheme.primary),
            ) {
                com.mohammedsamir.halaqati.ui.components.HalaqatiAmbient(
                    modifier = Modifier.align(Alignment.CenterEnd).offset(x = 76.dp).size(190.dp),
                    onBand = true,
                    strength = 0.16f,
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = statusTop + 14.dp, bottom = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AnimatedVisibility(
                            visible = brandVisible,
                            enter = motionEnter(fadeIn(tween(240)) + scaleIn(tween(320), initialScale = .88f)),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = Color(0xFF144D3D),
                                border = BorderStroke(1.5.dp, HalaqatiDesignColors.AntiqueGold),
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.launcher_legacy),
                                    contentDescription = "شعار حلقاتي",
                                    modifier = Modifier
                                        .padding(5.dp)
                                        .size(50.dp)
                                        .clip(RoundedCornerShape(14.dp)),
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "حلقاتي",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "أدوات متابعة القرآن الكريم",
                                style = MaterialTheme.typography.bodySmall,
                                color = HalaqatiDesignColors.GoldSoft,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Column(
                Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (register) "إنشاء حساب جديد" else "أهلًا بك في حلقاتي",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    onExplore?.let { explore ->
                        TextButton(
                            onClick = explore,
                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "الجولة التعريفية",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Text(
                    text = if (register) {
                        "أنشئ حسابك؛ لولي الأمر والطالب يُربط الحساب فورًا برقم الهوية في الخطوة التالية."
                    } else {
                        "رحلة القرآن، أقرب إليك. سجّل دخولك للوصول إلى حلقتك."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                error?.let { StateNotice(it, kind = "error") }
                info?.let {
                    StateNotice(
                        it,
                        kind = when {
                            it.startsWith("تعذر") -> "error"
                            it.startsWith("تم إلغاء") -> "warning"
                            else -> "success"
                        },
                    )
                }

                if (!register) {
                    // PRIMARY CTA: Google Sign-In with crisp 4-color vector G badge.
                    Button(
                        onClick = {
                            if (googleBusy) return@Button
                            googleBusy = true
                            info = null
                            scope.launch {
                                runCatching { NativeGoogleSignIn.launch(context) }
                                    .onSuccess { result -> onGoogleIdToken(result.idToken, result.rawNonce) }
                                    .onFailure { e ->
                                        googleBusy = false
                                        if (NativeGoogleSignIn.shouldFallbackToOAuth(e)) {
                                            runCatching {
                                                NativeGoogleSignIn.launchOAuthFallback(context, onGoogleOAuthUrl())
                                            }.onSuccess {
                                                info = "اختر حساب Google من النافذة الآمنة لإكمال الدخول."
                                            }.onFailure { fallbackError ->
                                                info = "تعذر فتح تسجيل Google: ${fallbackError.message ?: "خطأ"}"
                                            }
                                        } else {
                                            info = when {
                                                e.message?.contains("canceled", ignoreCase = true) == true -> "تم إلغاء اختيار حساب Google."
                                                else -> "تعذر تسجيل الدخول بحساب Google: ${e.message ?: "خطأ"}"
                                            }
                                        }
                                    }
                            }
                        },
                        enabled = !googleBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = HalaqatiUiTokens.ActionHeight),
                        shape = RoundedCornerShape(16.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp),
                    ) {
                        if (googleBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "جارٍ فتح حسابات Google…",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            GoogleGIcon(modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "الدخول بحساب Google",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = "أو بالبريد الإلكتروني",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                    }
                } else {
                    Text(
                        text = if (requestedRole == "guardian" || requestedRole == "student") {
                            "لولي الأمر والطالب: بعد إنشاء الحساب يتم الربط الفوري برقم هوية الطالب دون انتظار موافقة."
                        } else {
                            "لحسابات المحفّظ والمشرف والمانح: يُرسل طلبك للاعتماد قبل فتح الصلاحيات."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("الاسم الكامل") },
                        leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("رقم الجوال") },
                        leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true,
                    )
                    Text(
                        text = "نوع الحساب",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    RoleSelectorGrid(
                        selectedRole = requestedRole,
                        onSelect = { requestedRole = it },
                    )
                    androidx.compose.runtime.key(requestedRole) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            com.mohammedsamir.halaqati.ui.components.HalaqatiRoleArt(
                                when (requestedRole) {
                                    "teacher" -> UserRole.TEACHER
                                    "supervisor" -> UserRole.SUPERVISOR
                                    "observer" -> UserRole.OBSERVER
                                    "student" -> UserRole.STUDENT
                                    else -> UserRole.GUARDIAN
                                },
                                size = 68.dp,
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("البريد الإلكتروني") },
                    leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("كلمة المرور") },
                    leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    singleLine = true,
                )

                val formReady = email.isNotBlank() && password.length >= 6 && (!register || name.trim().length >= 3)
                if (register) {
                    Button(
                        onClick = { onRegister(email.trim(), password, name.trim(), phone.trim(), requestedRole) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.ActionHeight),
                        shape = RoundedCornerShape(16.dp),
                        enabled = formReady,
                    ) {
                        Text(
                            text = if (requestedRole == "guardian" || requestedRole == "student") "إنشاء الحساب والمتابعة" else "إرسال طلب إنشاء الحساب",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    FilledTonalButton(
                        onClick = { onLogin(email.trim(), password) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                        shape = RoundedCornerShape(14.dp),
                        enabled = formReady,
                    ) {
                        Text(
                            text = "دخول بالبريد الإلكتروني",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (!register) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = { resetDialog = true },
                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "نسيت كلمة المرور؟",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(
                            onClick = { register = true },
                            modifier = Modifier.heightIn(min = HalaqatiUiTokens.TouchTarget),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "إنشاء حساب جديد",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else {
                    TextButton(
                        onClick = { register = false },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .heightIn(min = HalaqatiUiTokens.TouchTarget),
                    ) {
                        Text(
                            text = "لدي حساب بالفعل",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Handyman, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                    Text("صُنع بأيدٍ شرقية", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Brush, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                    Text("Designed by : Dr. Mohammed Samir Abu Younis", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    if (resetDialog) {
        var resetEmail by remember(resetDialog) { mutableStateOf(email) }
        HalaqatiAlertDialog(
            onDismissRequest = { resetDialog = false },
            title = { Text("استرجاع كلمة المرور") },
            text = {
                OutlinedTextField(
                    value = resetEmail,
                    onValueChange = { resetEmail = it },
                    label = { Text("البريد الإلكتروني") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    enabled = resetEmail.contains('@'),
                    onClick = {
                        onResetPassword(resetEmail) { result -> info = result }
                        resetDialog = false
                    },
                ) { Text("إرسال الرابط") }
            },
            dismissButton = { TextButton(onClick = { resetDialog = false }) { Text("إلغاء") } },
        )
    }
}

@Composable
fun PendingApprovalScreen(profile: Profile, onRefresh: () -> Unit, onLogout: () -> Unit) {
    // RC27.42: which step the request is at (teacher / supervisor / admin); null on servers without the new SQL.
    var stageText by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableStateOf(0) }
    LaunchedEffect(profile.id, profile.approvalStatus, refreshTick) {
        stageText = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { com.mohammedsamir.halaqati.data.AppGraph.repo.mySignupStatusText() }.getOrNull()
        }
    }
    val rejected = profile.approvalStatus == "rejected"
    val blocked = profile.approvalStatus == "approved" && !profile.active
    val roleLabel = when (profile.requestedRole.takeIf { it != UserRole.UNKNOWN } ?: profile.role) {
        UserRole.GUARDIAN -> "ولي أمر"
        UserRole.STUDENT -> "طالب"
        UserRole.TEACHER -> "محفّظ الحلقة"
        UserRole.SUPERVISOR -> "مشرف الحلقات"
        UserRole.ADMIN -> "مدير"
        UserRole.OBSERVER -> "مانح"
        else -> "مستخدم"
    }

    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Card(shape = RoundedCornerShape(26.dp)) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    when {
                        rejected -> "لم تتم الموافقة على الحساب"
                        blocked -> "الحساب موقوف"
                        else -> "الحساب قيد اعتماد المسؤول"
                    },
                    style = MaterialTheme.typography.headlineSmall,
                )
                com.mohammedsamir.halaqati.ui.components.HalaqatiRoleArt(profile.requestedRole.takeIf { it != UserRole.UNKNOWN } ?: profile.role, size = 96.dp)
                Text(profile.fullName)
                Text("نوع الحساب المطلوب: $roleLabel")
                Text(
                    when {
                        rejected -> profile.rejectionReason.ifBlank { "راجع مسؤول النظام لمعرفة سبب رفض الطلب." }
                        blocked -> "تم إيقاف الحساب من إدارة النظام. تواصل مع مسؤول الحلقات."
                        else -> stageText?.let { "$it. الوصول إلى بيانات الحلقة لن يفتح حتى يكتمل الاعتماد." }
                            ?: "تم التحقق من بيانات الدخول، لكن الوصول إلى بيانات الحلقة لن يفتح حتى يعتمد المسؤول الحساب."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!blocked && (profile.requestedRole == UserRole.GUARDIAN || profile.role == UserRole.GUARDIAN) && !rejected) {
                    // RC27.42: a wrong id/birth date or a rejected link can be retried without contacting the admin.
                    AddChildCard(retry = true)
                }
                Button(onClick = { refreshTick++; onRefresh() }) { Text("تحديث حالة الاعتماد") }
                TextButton(onClick = onLogout) { Text("تسجيل الخروج") }
            }
        }
    }
}

@Composable
fun PasswordRecoveryScreen(
    email: String,
    onSubmit: (String, (String?) -> Unit) -> Unit,
    onCancel: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val valid = password.length >= 6 && password == confirm

    Surface {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Card(Modifier.widthIn(max = 520.dp)) {
                Column(
                    Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("تعيين كلمة مرور جديدة", style = MaterialTheme.typography.headlineSmall)
                    if (email.isNotBlank()) {
                        Text(email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        "اكتب كلمة المرور الجديدة مرتين. بعد نجاح التغيير سيتم إنهاء جلسة الاسترجاع ويمكنك تسجيل الدخول بالكلمة الجديدة.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    error?.let { StateNotice(it, kind = "error") }
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it; error = null },
                        label = { Text("كلمة المرور الجديدة") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { confirm = it; error = null },
                        label = { Text("تأكيد كلمة المرور") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        isError = confirm.isNotBlank() && password != confirm,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (confirm.isNotBlank() && password != confirm) {
                        Text(
                            "كلمتا المرور غير متطابقتين.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Button(
                        onClick = {
                            busy = true
                            error = null
                            onSubmit(password) { message ->
                                busy = false
                                error = message
                            }
                        },
                        enabled = valid && !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = HalaqatiUiTokens.TouchTarget),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (busy) "جارٍ الحفظ…" else "حفظ كلمة المرور")
                    }
                    TextButton(
                        onClick = onCancel,
                        enabled = !busy,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) { Text("إلغاء والعودة لتسجيل الدخول") }
                }
            }
        }
    }
}


internal fun normalizeBirthDate(raw: String): String? {
    val text = raw.trim().map { c -> if (c in '\u0660'..'\u0669') '0' + (c - '\u0660') else c }.joinToString("").replace('/', '-')
    return runCatching { java.time.LocalDate.parse(text).toString() }.getOrNull()
}

/**
 * RC27.42: first screen after a new sign-in (Google or e-mail): confirm the name, pick the account type and, for a
 * guardian, identify the child by national id + date of birth. The request then waits for approval
 * (guardian: the child's teacher, then the system admin · teacher: a supervisor or the admin · supervisor: the admin).
 */
@Composable
fun CompleteSignupScreen(
    profile: Profile,
    onSubmit: (String, String, String, String, String, (String?) -> Unit) -> Unit,
    onLogout: () -> Unit,
) {
    var name by remember { mutableStateOf(profile.fullName.takeUnless { it == "مستخدم جديد" || it.contains("@") }.orEmpty()) }
    var phone by remember { mutableStateOf("") }
    var role by remember {
        mutableStateOf(
            when (profile.requestedRole) {
                UserRole.TEACHER -> "teacher"
                UserRole.SUPERVISOR -> "supervisor"
                UserRole.OBSERVER -> "observer"
                UserRole.STUDENT -> "student"
                else -> "guardian"
            },
        )
    }
    var nationalId by remember { mutableStateOf("") }
    var birth by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val birthDate = remember(birth) { normalizeBirthDate(birth) }
    val needsStudentId = role == "guardian" || role == "student"
    val valid = name.trim().length >= 3 &&
        (!needsStudentId || nationalId.count { it.isDigit() || it in '\u0660'..'\u0669' } >= 5)

    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 22.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Text("إكمال بيانات الحساب", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    if (needsStudentId) "أدخل رقم هوية الطالب للربط الفوري بحلقته بدون انتظار موافقة (يُرسل إشعار للمحفّظ والإدارة)."
                    else "أخبرنا من أنت لنرسل طلبك للجهة المناسبة. لن يُفتح الحساب إلا بعد اعتماده.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                error?.let { StateNotice(it, kind = "error") }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("الاسم الكامل") },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(15.dp),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("رقم الجوال (اختياري)") },
                    leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(15.dp),
                    singleLine = true,
                )
                Text("نوع الحساب", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                RoleSelectorGrid(
                    selectedRole = role,
                    onSelect = { role = it; error = null },
                )
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    com.mohammedsamir.halaqati.ui.components.HalaqatiRoleArt(
                        when (role) {
                            "teacher" -> UserRole.TEACHER
                            "supervisor" -> UserRole.SUPERVISOR
                            "observer" -> UserRole.OBSERVER
                            "student" -> UserRole.STUDENT
                            else -> UserRole.GUARDIAN
                        },
                        size = 72.dp,
                    )
                }
                when (role) {
                    "guardian", "student" -> {
                        Text(
                            if (role == "student") "للانضمام كطالب: أدخل رقم هويتك كما هو مسجّل في الحلقة. يُفتح الحساب فورًا مع حد أقصى 3 محاولات خاطئة."
                            else "للربط بابنك فورًا: أدخل رقم هوية الطالب فقط كما هو مسجّل في الحلقة (حد أقصى 3 محاولات خاطئة، مع إشعار للمحفّظ والإدارة).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(
                            value = nationalId,
                            onValueChange = { nationalId = it.filter { c -> c.isDigit() || c in '\u0660'..'\u0669' }; error = null },
                            label = { Text("رقم هوية الطالب") },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(15.dp),
                            singleLine = true,
                        )
                    }
                    "teacher" -> Text(
                        "يوافق على طلبك مشرف الحلقات أو مسؤول النظام.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    "observer" -> Text(
                        "حساب المانح لدعم المكرَّمين والكفالات. يوافق على طلبك مسؤول النظام، وتصلك رسالة عند الاعتماد.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> Text(
                        "يوافق على طلبك مسؤول النظام.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = {
                        busy = true
                        error = null
                        onSubmit(name.trim(), phone.trim(), role, nationalId.trim(), birthDate.orEmpty()) { message ->
                            busy = false
                            error = message
                        }
                    },
                    enabled = valid && !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) { Text(if (busy) "جارٍ التحقق…" else if (needsStudentId) "دخول وربط فوري" else "إرسال الطلب") }
                TextButton(onClick = onLogout, modifier = Modifier.fillMaxWidth()) { Text("تسجيل الخروج") }
            }
        }
    }
}

/** RC53: shown instead of the app while an administrator keeps the account frozen. */
@Composable
fun FrozenAccountScreen(profile: Profile, onRefresh: () -> Unit, onLogout: () -> Unit) {
    var tick by remember { mutableStateOf(0) }
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Card(shape = RoundedCornerShape(26.dp)) {
            Column(
                Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("الحساب مجمّد", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                com.mohammedsamir.halaqati.ui.components.HalaqatiRoleArt(profile.role, size = 96.dp)
                Text(profile.fullName, fontWeight = FontWeight.SemiBold)
                Text(
                    "تم تجميد هذا الحساب مؤقتًا. تواصل مع مسؤول النظام، وسيُفتح لك الوصول بمجرد فك التجميد.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = { tick++; onRefresh() }, modifier = Modifier.heightIn(min = 48.dp)) { Text("تحديث الحالة") }
                TextButton(onClick = onLogout, modifier = Modifier.heightIn(min = 48.dp)) { Text("تسجيل الخروج") }
            }
        }
    }
}
