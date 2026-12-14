package com.pocketpulse.finshield

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

// iQOO Builders Cup — India Edition Palette
val BuildersCarbonBlack = Color(0xFF0B0B0C)
val BuildersPanelDark = Color(0xFF131416)
val BuildersPanelElevated = Color(0xFF1A1B1E)
val BuildersBorderSlate = Color(0xFF2B2D32)
val BuildersYellow = Color(0xFFF5C400)
val BuildersWhite = Color(0xFFFFFFFF)
val BuildersMutedGrey = Color(0xFF8E9299)
val BuildersCrimson = Color(0xFFFF3B5C)
val BuildersAmber = Color(0xFFFF9F1C)
val BuildersEmerald = Color(0xFF10B981)

enum class AppLang(val code: String, val displayLabel: String) {
    EN("en", "ENGLISH"),
    TE("te", "తెలుగు"),
    HI("hi", "हिन्दी")
}

data class UiStrings(
    val subtitle: String,
    val scanBtn: String,
    val qrLabel: String,
    val merchantLabel: String,
    val verifyBtn: String,
    val verifyingBtn: String,
    val verdictPrefix: String,
    val coolingLocked: String,
    val payBtn: String,
    val payLockedBtn: String,
    val settingsTitle: String,
    val langSetting: String,
    val textSizeSetting: String,
    val hapticSetting: String,
    val coolingDurationSetting: String,
    val gridOverlaySetting: String,
    val resetVaultBtn: String
)

fun getLocalizedStrings(lang: AppLang): UiStrings = when (lang) {
    AppLang.EN -> UiStrings(
        subtitle = "NPU — ON-DEVICE AI  •  INDIA EDITION",
        scanBtn = "SCAN LIVE UPI QR / SCREEN OCR  >",
        qrLabel = "UPI QR PAYLOAD URI",
        merchantLabel = "DISPLAYED MERCHANT / STICKER",
        verifyBtn = "VERIFY PAYMENT & DEVICE RISK  >",
        verifyingBtn = "RUNNING NPU RISK FUSION...",
        verdictPrefix = "VERDICT",
        coolingLocked = "COOLING-OFF SHIELD ACTIVE: LOCKED",
        payBtn = "PROCEED TO UPI APP  >",
        payLockedBtn = "SHIELDED PAY LOCKED",
        settingsTitle = "■ SYSTEM & ACCESSIBILITY SETTINGS",
        langSetting = "App Language",
        textSizeSetting = "Text Scale",
        hapticSetting = "High-Risk Haptic Alert",
        coolingDurationSetting = "Cooling-Off Timer",
        gridOverlaySetting = "Builders Cup Die Grid",
        resetVaultBtn = "RESET VAULT & LOGS"
    )
    AppLang.TE -> UiStrings(
        subtitle = "NPU — ఆన్-డివైస్ AI  •  ఇండియా ఎడిషన్",
        scanBtn = "లైవ్ UPI QR / స్క్రీన్ OCR స్కాన్  >",
        qrLabel = "UPI QR పేలోడ్ URI",
        merchantLabel = "వ్యాపారి / స్టిక్కర్ పేరు",
        verifyBtn = "చెల్లింపు & రిస్క్ తనిఖీ చేయండి  >",
        verifyingBtn = "రిస్క్ విశ్లేషణ జరుగుతోంది...",
        verdictPrefix = "ఫలితం",
        coolingLocked = "కూలింగ్-ఆఫ్ రక్షణ: చెల్లింపు లాక్ చేయబడింది",
        payBtn = "UPI యాప్‌కు వెళ్లండి  >",
        payLockedBtn = "చెల్లింపు లాక్ చేయబడింది",
        settingsTitle = "■ సెట్టింగ్‌లు & యాక్సెసిబిలిటీ",
        langSetting = "యాప్ భాష (Language)",
        textSizeSetting = "అక్షరాల పరిమాణం (Text Size)",
        hapticSetting = "హై-రిస్క్ వైబ్రేషన్ అలర్ట్",
        coolingDurationSetting = "కూలింగ్-ఆఫ్ సమయం",
        gridOverlaySetting = "బిల్డర్స్ కప్ సిలికాన్ గ్రిడ్",
        resetVaultBtn = "వాల్ట్ & లాగ్‌లను రీసెట్ చేయండి"
    )
    AppLang.HI -> UiStrings(
        subtitle = "NPU — ऑन-डिवाइस AI  •  इंडिया एडिशन",
        scanBtn = "लाइव UPI QR / स्क्रीन OCR स्कैन  >",
        qrLabel = "UPI QR पेलोड URI",
        merchantLabel = "व्यापारी / स्टिकर का नाम",
        verifyBtn = "भुगतान और जोखिम की जांच करें  >",
        verifyingBtn = "जोखिम विश्लेषण चल रहा है...",
        verdictPrefix = "परिणाम",
        coolingLocked = "कूलिंग-ऑफ शील्ड सक्रिय: भुगतान लॉक",
        payBtn = "UPI ऐप पर आगे बढ़ें  >",
        payLockedBtn = "सुरक्षित भुगतान लॉक",
        settingsTitle = "■ सेटिंग्स और एक्सेसिबिलिटी",
        langSetting = "ऐप की भाषा (Language)",
        textSizeSetting = "टेक्स्ट का आकार (Text Size)",
        hapticSetting = "हाई-रिस्क वाइब्रेशन अलर्ट",
        coolingDurationSetting = "कूलिंग-ऑफ टाइमर",
        gridOverlaySetting = "बिल्डर्स कप सिलिकॉन ग्रिड",
        resetVaultBtn = "वॉल्ट और लॉग रीसेट करें"
    )
}

data class UPIVerifyReq(val qr_payload: String, val displayed_merchant_name: String?)
data class TextAnalyzeReq(val extracted_text: String, val source_app: String = "CameraOCR")
data class RiskFusionReq(
    val upi_risk_score: Int,
    val text_risk_score: Int,
    val amount_inr: Double,
    val is_on_active_call: Boolean,
    val is_late_night: Boolean,
    val is_new_payee: Boolean = true
)

data class APIResponse(
    val risk_score: Int? = null,
    val final_risk_score: Int? = null,
    val verdict: String = "SAFE",
    val flags: List<String> = emptyList(),
    val red_flags: List<String> = emptyList(),
    val context_reasons: List<String> = emptyList(),
    val trigger_cooling_off_seconds: Int = 0
)

data class LocalAuditResult(
    val score: Int,
    val verdict: String,
    val reasons: List<String>,
    val coolingSeconds: Int,
    val engineMode: String
)

interface FinShieldApi {
    @POST("api/v1/verify-upi")
    suspend fun verifyUpi(@Body req: UPIVerifyReq): APIResponse

    @POST("api/v1/analyze-text")
    suspend fun analyzeText(@Body req: TextAnalyzeReq): APIResponse

    @POST("api/v1/risk-fusion")
    suspend fun riskFusion(@Body req: RiskFusionReq): APIResponse
}

object ApiClient {
    private const val BASE_URL = "http://127.0.0.1:8000/"

    private val fastHttpClient = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(4000, TimeUnit.MILLISECONDS)
        .writeTimeout(4000, TimeUnit.MILLISECONDS)
        .build()

    val service: FinShieldApi by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(fastHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(FinShieldApi::class.java)
    }
}

object ShieldVault {
    private const val PREFS_NAME = "finshield_vault_prefs"
    private const val KEY_TRUSTED_VPAS = "trusted_vpas"
    private const val KEY_AUDIT_LOG = "audit_log"
    private const val KEY_LANG = "app_lang"
    private const val KEY_FONT_SCALE = "app_font_scale"
    private const val KEY_HAPTIC = "app_haptic"
    private const val KEY_COOLING_SEC = "app_cooling_sec"
    private const val KEY_GRID_BG = "app_grid_bg"

    fun getLang(context: Context): AppLang {
        val code = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_LANG, "en")
        return AppLang.entries.firstOrNull { it.code == code } ?: AppLang.EN
    }

    fun setLang(context: Context, lang: AppLang) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putString(KEY_LANG, lang.code).apply()
    }

    fun getFontScale(context: Context): Float =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getFloat(KEY_FONT_SCALE, 1.0f)

    fun setFontScale(context: Context, scale: Float) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putFloat(KEY_FONT_SCALE, scale).apply()
    }

    fun isHapticEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_HAPTIC, true)

    fun setHapticEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_HAPTIC, enabled).apply()
    }

    fun getCoolingSecondsPref(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt(KEY_COOLING_SEC, 15)

    fun setCoolingSecondsPref(context: Context, seconds: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putInt(KEY_COOLING_SEC, seconds).apply()
    }

    fun isGridBgEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getBoolean(KEY_GRID_BG, true)

    fun setGridBgEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().putBoolean(KEY_GRID_BG, enabled).apply()
    }

    fun getTrustedVpas(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_TRUSTED_VPAS, emptySet()) ?: emptySet()
    }

    fun toggleTrustedVpa(context: Context, vpa: String): Boolean {
        val clean = vpa.trim().lowercase()
        if (clean.isBlank()) return false
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = getTrustedVpas(context).toMutableSet()
        val nowTrusted = if (current.contains(clean)) {
            current.remove(clean)
            false
        } else {
            current.add(clean)
            true
        }
        prefs.edit().putStringSet(KEY_TRUSTED_VPAS, current).apply()
        return nowTrusted
    }

    fun getAuditLogs(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_AUDIT_LOG, "") ?: ""
        return if (raw.isBlank()) emptyList() else raw.split("||").filter { it.isNotBlank() }
    }

    fun appendAuditLog(context: Context, entry: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val updated = (listOf(entry) + getAuditLogs(context)).take(8)
        prefs.edit().putString(KEY_AUDIT_LOG, updated.joinToString("||")).apply()
    }

    fun resetAllVaultData(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(KEY_TRUSTED_VPAS)
            .remove(KEY_AUDIT_LOG)
            .apply()
    }
}

object EdgeFraudEngine {
    fun evaluateUpiOffline(
        qrPayload: String,
        merchantSticker: String,
        onCall: Boolean,
        lateNight: Boolean,
        isTrusted: Boolean,
        customCoolingSec: Int
    ): LocalAuditResult {
        val vpa = extractVpaFromUpi(qrPayload).lowercase()
        if (isTrusted && vpa.isNotBlank()) {
            return LocalAuditResult(
                score = 0,
                verdict = "SAFE",
                reasons = listOf("Verified Trusted Payee in local Shield Vault ($vpa)"),
                coolingSeconds = 0,
                engineMode = "NPU EDGE"
            )
        }

        val flags = mutableListOf<String>()
        var score = 10
        val lowerUri = qrPayload.trim().lowercase()
        val qrName = extractPayeeNameFromUpi(qrPayload).trim()
        val amount = extractAmountFromUpi(qrPayload)

        if (!lowerUri.startsWith("upi://") || vpa.isBlank()) {
            flags.add("Malformed or non-standard UPI URI")
            score += 40
        }
        if (lowerUri.contains("mode=02") || lowerUri.contains("mode=04") || lowerUri.contains("collect")) {
            flags.add("Collect/Intent request detected (money leaves your account)")
            score += 35
        }
        val suspiciousHandles = listOf("quickpay", "prize", "refund", "kyc", "lottery", "reward", "helpdesk", "care")
        if (suspiciousHandles.any { vpa.contains(it) }) {
            flags.add("High-risk VPA handle pattern: $vpa")
            score += 35
        }
        if (merchantSticker.isNotBlank() && qrName.isNotBlank() &&
            !merchantSticker.trim().equals(qrName, ignoreCase = true)
        ) {
            flags.add("Sticker mismatch: '$merchantSticker' vs QR '$qrName'")
            score += 40
        }
        if (Regex("\\d{2,}@").containsMatchIn(vpa)) {
            flags.add("Numeric-heavy personal VPA masquerading as an organization")
            score += 20
        }
        if (onCall) {
            flags.add("Active phone/VoIP call during payment (social-engineering risk)")
            score += 25
        }
        if (lateNight) {
            flags.add("Late-night transaction window (11 PM - 5 AM)")
            score += 15
        }
        if (amount >= 2000.0 && score > 10) {
            flags.add("High-value transfer (INR ${amount.toInt()}) to unverified VPA")
            score += 15
        }

        val finalScore = score.coerceIn(0, 100)
        val verdict = when {
            finalScore >= 65 -> "HIGH RISK"
            finalScore >= 35 -> "CAUTION"
            else -> "SAFE"
        }
        val cooling = when {
            finalScore >= 65 -> customCoolingSec
            finalScore >= 35 && customCoolingSec > 0 -> 5
            else -> 0
        }
        return LocalAuditResult(
            score = finalScore,
            verdict = verdict,
            reasons = flags.ifEmpty { listOf("Valid UPI QR structure (NPU Edge Verified)") },
            coolingSeconds = cooling,
            engineMode = "NPU EDGE"
        )
    }

    fun evaluateTextOffline(extractedText: String, customCoolingSec: Int): LocalAuditResult {
        val text = extractedText.lowercase()
        val flags = mutableListOf<String>()
        var score = 5

        val rules = listOf(
            Triple(
                Regex("guaranteed\\s+return|100%\\s+profit|double\\s+your\\s+money|daily\\s+profit|pakka\\s+profit|dabbulu\\s+double|confirm\\s+return"),
                "Unrealistic guaranteed return promise (EN/HI/TE)",
                40
            ),
            Triple(
                Regex("sebi\\s+registered|vip\\s+trading|block\\s+deal|ipo\\s+allotment|insider\\s+tip|operator\\s+call"),
                "Fake SEBI / institutional insider trading lure",
                30
            ),
            Triple(
                Regex("kyc\\s+update|account\\s+blocked|suspend|electricity\\s+disconnect|apk\\s+install|khata\\s+band"),
                "Account-suspension or urgent KYC threat",
                35
            ),
            Triple(
                Regex("upi|pay\\s+now|registration\\s+fee|processing\\s+fee|tax\\s+clearance|advance\\s+pay|dabbulu\\s+pampandi"),
                "Advance-fee payment demand",
                25
            )
        )
        for ((pattern, label, weight) in rules) {
            if (pattern.containsMatchIn(text)) {
                flags.add(label)
                score += weight
            }
        }
        val finalScore = score.coerceIn(0, 100)
        val verdict = when {
            finalScore >= 60 -> "HIGH RISK"
            finalScore >= 30 -> "CAUTION"
            else -> "SAFE"
        }
        return LocalAuditResult(
            score = finalScore,
            verdict = verdict,
            reasons = flags.ifEmpty { listOf("No high-risk scam patterns found (NPU Edge)") },
            coolingSeconds = if (finalScore >= 60) customCoolingSec else 0,
            engineMode = "NPU EDGE"
        )
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val sharedImageUri: Uri? = if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
        } else null

        val buildersColorScheme = darkColorScheme(
            primary = BuildersYellow,
            onPrimary = BuildersCarbonBlack,
            secondary = BuildersWhite,
            onSecondary = BuildersCarbonBlack,
            background = BuildersCarbonBlack,
            surface = BuildersPanelDark,
            onBackground = BuildersWhite,
            onSurface = BuildersWhite
        )

        setContent {
            MaterialTheme(colorScheme = buildersColorScheme) {
                FinShieldScreen(sharedImageUri = sharedImageUri)
            }
        }
    }
}

@Composable
fun IqooBuildersCupBackground(showSiliconGrid: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = BuildersCarbonBlack)

        if (!showSiliconGrid) return@Canvas

        // Left technical ruler ticks
        val tickCount = 34
        val stepY = size.height / tickCount
        for (i in 1 until tickCount) {
            val y = i * stepY
            val tickWidth = if (i % 5 == 0) 14.dp.toPx() else 7.dp.toPx()
            drawLine(
                color = Color(0xFF2D2F34),
                start = Offset(10.dp.toPx(), y),
                end = Offset(10.dp.toPx() + tickWidth, y),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Silicon processor matrix blocks
        val blockSize = 26.dp.toPx()
        val gap = 6.dp.toPx()
        val startX = size.width * 0.48f
        val startY = size.height * 0.14f
        for (row in 0..7) {
            for (col in 0..4) {
                val x = startX + col * (blockSize + gap)
                val y = startY + row * (blockSize + gap)
                val isHighlightedCell = (row == 3 && col == 2)
                drawRect(
                    color = if (isHighlightedCell) BuildersYellow.copy(alpha = 0.25f) else Color(0xFF16171A),
                    topLeft = Offset(x, y),
                    size = Size(blockSize, blockSize)
                )
                drawRect(
                    color = if (isHighlightedCell) BuildersYellow.copy(alpha = 0.7f) else Color(0xFF222428),
                    topLeft = Offset(x, y),
                    size = Size(blockSize, blockSize),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
        }

        // Diagonal Builders Cup bevel triangle lines
        val bevelPath = Path().apply {
            moveTo(size.width * 0.22f, 0f)
            lineTo(size.width * 0.96f, size.height * 0.44f)
            lineTo(size.width * 0.18f, size.height * 0.88f)
        }
        drawPath(
            path = bevelPath,
            color = Color(0xFF26282C),
            style = Stroke(width = 2.dp.toPx())
        )
    }
}

@Composable
fun FinShieldScreen(sharedImageUri: Uri?) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val baseDensity = LocalDensity.current
    val scope = rememberCoroutineScope()
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    // User Settings States
    var currentLang by remember { mutableStateOf(ShieldVault.getLang(context)) }
    var userFontScale by remember { mutableFloatStateOf(ShieldVault.getFontScale(context)) }
    var hapticEnabled by remember { mutableStateOf(ShieldVault.isHapticEnabled(context)) }
    var coolingPrefSec by remember { mutableIntStateOf(ShieldVault.getCoolingSecondsPref(context)) }
    var showGridBg by remember { mutableStateOf(ShieldVault.isGridBgEnabled(context)) }
    var showSettingsPanel by remember { mutableStateOf(false) }

    val strings = getLocalizedStrings(currentLang)

    var qrInput by remember { mutableStateOf("upi://pay?pa=quickpay99@oksbi&pn=Charitable%20Trust&am=5000") }
    var stickerName by remember { mutableStateOf("Charitable Trust") }
    var extractedText by remember { mutableStateOf("") }
    var verdict by remember { mutableStateOf("READY") }
    var score by remember { mutableIntStateOf(0) }
    var reasons by remember { mutableStateOf<List<String>>(emptyList()) }
    var coolingSeconds by remember { mutableIntStateOf(0) }
    var engineMode by remember { mutableStateOf("NPU + MURIL") }
    var isLoading by remember { mutableStateOf(false) }
    var isScanningCamera by remember { mutableStateOf(false) }
    var captureOcrTrigger by remember { mutableStateOf(false) }
    var trustedVpas by remember { mutableStateOf(ShieldVault.getTrustedVpas(context)) }
    var auditLogs by remember { mutableStateOf(ShieldVault.getAuditLogs(context)) }

    val currentVpa = extractVpaFromUpi(qrInput).lowercase()
    val isCurrentVpaTrusted = currentVpa.isNotBlank() && trustedVpas.contains(currentVpa)

    fun triggerAlertHapticIfNeeded(resultVerdict: String) {
        if (hapticEnabled && resultVerdict == "HIGH RISK") {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    fun recordLog(targetLabel: String, resultVerdict: String, resultScore: Int, mode: String) {
        val stamp = timeFormat.format(Date())
        ShieldVault.appendAuditLog(context, "[$stamp] $resultVerdict ($resultScore/100) • $targetLabel [$mode]")
        auditLogs = ShieldVault.getAuditLogs(context)
    }

    fun runTextAudit(ocrText: String, source: String) {
        scope.launch {
            isLoading = true
            try {
                val res = ApiClient.service.analyzeText(TextAnalyzeReq(ocrText, source))
                score = res.risk_score ?: 0
                verdict = res.verdict
                reasons = res.red_flags
                coolingSeconds = if (score >= 60) coolingPrefSec else 0
                engineMode = "MURIL FUSION"
            } catch (_: Exception) {
                val offline = EdgeFraudEngine.evaluateTextOffline(ocrText, coolingPrefSec)
                score = offline.score
                verdict = offline.verdict
                reasons = offline.reasons
                coolingSeconds = offline.coolingSeconds
                engineMode = offline.engineMode
            } finally {
                isLoading = false
                triggerAlertHapticIfNeeded(verdict)
                recordLog("OCR ($source)", verdict, score, engineMode)
            }
        }
    }

    fun runUpiAudit(payload: String, merchant: String) {
        scope.launch {
            isLoading = true
            val vpa = extractVpaFromUpi(payload).lowercase()
            val trusted = vpa.isNotBlank() && ShieldVault.getTrustedVpas(context).contains(vpa)
            val onCall = isUserOnActiveCall(context)
            val lateNight = isLateNightHour()

            if (trusted) {
                score = 0
                verdict = "SAFE"
                reasons = listOf("Verified Trusted Payee in local Shield Vault ($vpa)")
                coolingSeconds = 0
                engineMode = "SHIELD VAULT"
                isLoading = false
                recordLog(vpa, verdict, score, engineMode)
                return@launch
            }

            try {
                val upiRes = ApiClient.service.verifyUpi(UPIVerifyReq(payload, merchant))
                val parsedAmount = extractAmountFromUpi(payload)
                val fusionRes = ApiClient.service.riskFusion(
                    RiskFusionReq(
                        upi_risk_score = upiRes.risk_score ?: 0,
                        text_risk_score = 0,
                        amount_inr = parsedAmount,
                        is_on_active_call = onCall,
                        is_late_night = lateNight
                    )
                )
                score = fusionRes.final_risk_score ?: 0
                verdict = fusionRes.verdict
                reasons = upiRes.flags + fusionRes.context_reasons
                coolingSeconds = if (score >= 65) coolingPrefSec else if (score >= 35 && coolingPrefSec > 0) 5 else 0
                engineMode = "MURIL FUSION"
            } catch (_: Exception) {
                val offline = EdgeFraudEngine.evaluateUpiOffline(
                    qrPayload = payload,
                    merchantSticker = merchant,
                    onCall = onCall,
                    lateNight = lateNight,
                    isTrusted = false,
                    customCoolingSec = coolingPrefSec
                )
                score = offline.score
                verdict = offline.verdict
                reasons = offline.reasons
                coolingSeconds = offline.coolingSeconds
                engineMode = offline.engineMode
            } finally {
                isLoading = false
                triggerAlertHapticIfNeeded(verdict)
                recordLog(vpa.ifBlank { "UPI URI" }, verdict, score, engineMode)
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            isScanningCamera = true
        } else {
            verdict = "CAMERA DENIED"
            reasons = listOf("Grant Camera permission in Settings to scan QR codes or screen text")
        }
    }

    LaunchedEffect(sharedImageUri) {
        sharedImageUri?.let { uri ->
            try {
                isLoading = true
                val image = InputImage.fromFilePath(context, uri)
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                recognizer.process(image).addOnSuccessListener { visionText ->
                    extractedText = visionText.text
                    runTextAudit(extractedText, "ShareSheet")
                }.addOnFailureListener { e ->
                    verdict = "OCR ERROR"
                    reasons = listOf(e.message ?: "Failed to read image")
                    isLoading = false
                }
            } catch (e: Exception) {
                verdict = "IMAGE ERROR"
                reasons = listOf(e.message ?: "Invalid image URI")
                isLoading = false
            }
        }
    }

    LaunchedEffect(coolingSeconds) {
        if (coolingSeconds > 0) {
            delay(1000L)
            coolingSeconds -= 1
        }
    }

    // Apply live user text scale across the entire Compose hierarchy
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale * userFontScale
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            IqooBuildersCupBackground(showSiliconGrid = showGridBg)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Top Competition Header Bar + Quick Settings Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "iQOO",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 2.sp,
                            color = BuildersWhite
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "BUILDERS CUP",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp,
                            color = BuildersYellow
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Quick Language Toggle Pill
                        OutlinedButton(
                            onClick = {
                                val next = when (currentLang) {
                                    AppLang.EN -> AppLang.TE
                                    AppLang.TE -> AppLang.HI
                                    AppLang.HI -> AppLang.EN
                                }
                                currentLang = next
                                ShieldVault.setLang(context, next)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            border = BorderStroke(1.dp, BuildersYellow),
                            shape = CircleShape,
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text(
                                text = currentLang.displayLabel,
                                color = BuildersYellow,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Settings Panel Toggle Pill
                        Surface(
                            onClick = { showSettingsPanel = !showSettingsPanel },
                            color = if (showSettingsPanel) BuildersYellow else BuildersPanelElevated,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, BuildersYellow)
                        ) {
                            Text(
                                text = if (showSettingsPanel) "CLOSE ✕" else "⚙ SETTINGS",
                                color = if (showSettingsPanel) BuildersCarbonBlack else BuildersWhite,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Expandable Settings & Accessibility Panel
                if (showSettingsPanel) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BuildersPanelElevated.copy(alpha = 0.97f)),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.5.dp, BuildersYellow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                strings.settingsTitle,
                                color = BuildersYellow,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black
                            )

                            // 1. Language Selector (EN / TE / HI)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(strings.langSetting, color = BuildersMutedGrey, fontSize = 11.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AppLang.entries.forEach { langOption ->
                                        val selected = currentLang == langOption
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                currentLang = langOption
                                                ShieldVault.setLang(context, langOption)
                                            },
                                            label = {
                                                Text(
                                                    langOption.displayLabel,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = BuildersYellow,
                                                selectedLabelColor = BuildersCarbonBlack
                                            )
                                        )
                                    }
                                }
                            }

                            // 2. Text Size Selector (0.9x / 1.0x / 1.2x)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(strings.textSizeSetting, color = BuildersMutedGrey, fontSize = 11.sp)
                                val scales = listOf("0.9x" to 0.9f, "1.0x" to 1.0f, "1.2x" to 1.2f)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    scales.forEach { (label, scaleVal) ->
                                        val selected = userFontScale == scaleVal
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                userFontScale = scaleVal
                                                ShieldVault.setFontScale(context, scaleVal)
                                            },
                                            label = {
                                                Text(
                                                    label,
                                                    fontSize = 11.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = BuildersYellow,
                                                selectedLabelColor = BuildersCarbonBlack
                                            )
                                        )
                                    }
                                }
                            }

                            // 3. Cooling-Off Duration Selector (OFF / 15s / 30s)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(strings.coolingDurationSetting, color = BuildersMutedGrey, fontSize = 11.sp)
                                val timers = listOf("OFF" to 0, "15s" to 15, "30s" to 30)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    timers.forEach { (label, secVal) ->
                                        val selected = coolingPrefSec == secVal
                                        FilterChip(
                                            selected = selected,
                                            onClick = {
                                                coolingPrefSec = secVal
                                                ShieldVault.setCoolingSecondsPref(context, secVal)
                                            },
                                            label = {
                                                Text(
                                                    label,
                                                    fontSize = 11.sp,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = BuildersYellow,
                                                selectedLabelColor = BuildersCarbonBlack
                                            )
                                        )
                                    }
                                }
                            }

                            // 4. Haptic Alert & Silicon Grid Toggles
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(strings.hapticSetting, color = BuildersWhite, fontSize = 12.sp)
                                Switch(
                                    checked = hapticEnabled,
                                    onCheckedChange = {
                                        hapticEnabled = it
                                        ShieldVault.setHapticEnabled(context, it)
                                    },
                                    colors = SwitchDefaults.colors(checkedThumbColor = BuildersCarbonBlack, checkedTrackColor = BuildersYellow)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(strings.gridOverlaySetting, color = BuildersWhite, fontSize = 12.sp)
                                Switch(
                                    checked = showGridBg,
                                    onCheckedChange = {
                                        showGridBg = it
                                        ShieldVault.setGridBgEnabled(context, it)
                                    },
                                    colors = SwitchDefaults.colors(checkedThumbColor = BuildersCarbonBlack, checkedTrackColor = BuildersYellow)
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    ShieldVault.resetAllVaultData(context)
                                    trustedVpas = emptySet()
                                    auditLogs = emptyList()
                                },
                                border = BorderStroke(1.dp, BuildersCrimson),
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    strings.resetVaultBtn,
                                    color = BuildersCrimson,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                // Hero Title Block
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            ">>>",
                            color = BuildersMutedGrey,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 2.sp
                        )
                        Text(
                            "ENGINE: $engineMode",
                            color = BuildersYellow,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        "FINSHIELD",
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 2.sp,
                        color = BuildersWhite
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(14.dp)
                                .background(BuildersYellow)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            strings.subtitle,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.sp,
                            color = BuildersWhite
                        )
                    }
                }

                // Hardware & Telemetry Pills
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val onCall = isUserOnActiveCall(context)
                    val lateNight = isLateNightHour()
                    BuildersPillChip(
                        label = if (onCall) "CALL: ACTIVE!" else "CALL: CLEAR",
                        alert = onCall,
                        modifier = Modifier.weight(1f)
                    )
                    BuildersPillChip(
                        label = if (lateNight) "TIME: NIGHT" else "CPU: PRIME CORE",
                        alert = lateNight,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Dual-Mode Live CameraX Scanner
                if (isScanningCamera) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BuildersPanelDark.copy(alpha = 0.95f)),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.5.dp, BuildersYellow),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "NPU OPTICS // QR + SCREEN OCR",
                                    color = BuildersYellow,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                                TextButton(onClick = { isScanningCamera = false }) {
                                    Text("CLOSE", color = BuildersCrimson, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(235.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.5.dp, BuildersYellow, RoundedCornerShape(10.dp))
                            ) {
                                CameraDualPreview(
                                    captureOcrNow = captureOcrTrigger,
                                    onOcrCaptured = { text ->
                                        captureOcrTrigger = false
                                        isScanningCamera = false
                                        extractedText = text
                                        if (text.isBlank()) {
                                            verdict = "OCR EMPTY"
                                            reasons = listOf("No readable text detected in frame—move closer and try again")
                                        } else {
                                            runTextAudit(text, "LiveCameraOCR")
                                        }
                                    },
                                    onQrDetected = { rawQr ->
                                        isScanningCamera = false
                                        qrInput = rawQr
                                        val detectedName = extractPayeeNameFromUpi(rawQr)
                                        if (detectedName.isNotBlank()) {
                                            stickerName = detectedName
                                        }
                                        runUpiAudit(rawQr, stickerName)
                                    }
                                )
                            }

                            Button(
                                onClick = { captureOcrTrigger = true },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = BuildersYellow,
                                    contentColor = BuildersCarbonBlack
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "CAPTURE & AUDIT SCREEN TEXT (OCR)  >",
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                isScanningCamera = true
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        border = BorderStroke(1.dp, BuildersWhite.copy(alpha = 0.75f)),
                        shape = CircleShape,
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = BuildersPanelDark.copy(alpha = 0.85f),
                            contentColor = BuildersWhite
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Text(
                            strings.scanBtn,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }

                // Input Telemetry Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = BuildersPanelDark.copy(alpha = 0.92f)),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, BuildersBorderSlate),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = qrInput,
                            onValueChange = { qrInput = it },
                            label = {
                                Text(
                                    strings.qrLabel,
                                    color = BuildersYellow,
                                    fontSize = 11.sp
                                )
                            },
                            textStyle = LocalTextStyle.current.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                color = BuildersWhite
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = BuildersYellow,
                                unfocusedBorderColor = BuildersBorderSlate,
                                cursorColor = BuildersYellow
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = stickerName,
                            onValueChange = { stickerName = it },
                            label = {
                                Text(
                                    strings.merchantLabel,
                                    color = BuildersYellow,
                                    fontSize = 11.sp
                                )
                            },
                            textStyle = LocalTextStyle.current.copy(color = BuildersWhite),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = BuildersYellow,
                                unfocusedBorderColor = BuildersBorderSlate,
                                cursorColor = BuildersYellow
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (currentVpa.isNotBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isCurrentVpaTrusted) "■ TRUSTED: $currentVpa" else "■ VPA: $currentVpa",
                                    color = if (isCurrentVpaTrusted) BuildersEmerald else BuildersMutedGrey,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                                TextButton(
                                    onClick = {
                                        ShieldVault.toggleTrustedVpa(context, currentVpa)
                                        trustedVpas = ShieldVault.getTrustedVpas(context)
                                        runUpiAudit(qrInput, stickerName)
                                    }
                                ) {
                                    Text(
                                        text = if (isCurrentVpaTrusted) "UNTRUST" else "TRUST VPA",
                                        color = if (isCurrentVpaTrusted) BuildersCrimson else BuildersYellow,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }

                // Primary Yellow Pill CTA
                Button(
                    onClick = { runUpiAudit(qrInput, stickerName) },
                    enabled = !isLoading,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = BuildersYellow,
                        contentColor = BuildersCarbonBlack,
                        disabledContainerColor = BuildersYellow.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(
                        if (isLoading) strings.verifyingBtn else strings.verifyBtn,
                        fontWeight = FontWeight.Black,
                        fontSize = 13.sp
                    )
                }

                // Risk Verdict Telemetry Banner
                val accentColor = when (verdict) {
                    "HIGH RISK", "BACKEND ERROR", "CAMERA DENIED" -> BuildersCrimson
                    "CAUTION" -> BuildersAmber
                    "SAFE" -> BuildersEmerald
                    else -> BuildersYellow
                }

                Card(
                    colors = CardDefaults.cardColors(containerColor = BuildersPanelElevated.copy(alpha = 0.95f)),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.5.dp, accentColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${strings.verdictPrefix}: $verdict",
                                color = accentColor,
                                fontWeight = FontWeight.Black,
                                fontSize = 16.sp
                            )
                            Text(
                                "$score / 100",
                                color = BuildersWhite,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 16.sp
                            )
                        }

                        LinearProgressIndicator(
                            progress = { (score.coerceIn(0, 100)) / 100f },
                            color = accentColor,
                            trackColor = BuildersCarbonBlack,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )

                        if (coolingSeconds > 0) {
                            Surface(
                                color = BuildersCrimson.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, BuildersYellow),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "${strings.coolingLocked} (${coolingSeconds}s)",
                                    color = BuildersYellow,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        if (reasons.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                reasons.forEach { reason ->
                                    Row(verticalAlignment = Alignment.Top) {
                                        Text("■ ", color = accentColor, fontSize = 11.sp)
                                        Text(reason, color = BuildersWhite, fontSize = 13.sp)
                                    }
                                }
                            }
                        }

                        if (qrInput.trim().lowercase().startsWith("upi://")) {
                            val payEnabled = coolingSeconds == 0 && !isLoading
                            OutlinedButton(
                                onClick = {
                                    try {
                                        val upiIntent = Intent(Intent.ACTION_VIEW, Uri.parse(qrInput.trim()))
                                        context.startActivity(Intent.createChooser(upiIntent, "Pay Safely via UPI App"))
                                    } catch (_: Exception) {
                                        reasons = reasons + "No UPI app installed to handle payment intent"
                                    }
                                },
                                enabled = payEnabled,
                                border = BorderStroke(1.dp, if (payEnabled) BuildersEmerald else BuildersMutedGrey),
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (coolingSeconds > 0) "${strings.payLockedBtn} (${coolingSeconds}s)" else strings.payBtn,
                                    color = if (payEnabled) BuildersEmerald else BuildersMutedGrey,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }

                // Persistent Local Threat Audit Log
                if (auditLogs.isNotEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BuildersPanelDark.copy(alpha = 0.92f)),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BuildersBorderSlate),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "■ SHIELD TELEMETRY LOG",
                                color = BuildersYellow,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            )
                            auditLogs.forEach { entry ->
                                Text(
                                    text = entry,
                                    color = BuildersMutedGrey,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BuildersPillChip(label: String, alert: Boolean, modifier: Modifier = Modifier) {
    val borderColor = if (alert) BuildersCrimson else BuildersWhite.copy(alpha = 0.55f)
    val textColor = if (alert) BuildersCrimson else BuildersWhite
    Surface(
        color = BuildersPanelDark.copy(alpha = 0.85f),
        shape = CircleShape,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(
                text = label,
                color = textColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 0.8.sp
            )
        }
    }
}

@Composable
fun CameraDualPreview(
    captureOcrNow: Boolean,
    onOcrCaptured: (String) -> Unit,
    onQrDetected: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    var hasDetected by remember { mutableStateOf(false) }
    val latestOcrFlag by rememberUpdatedState(captureOcrNow)

    DisposableEffect(Unit) {
        onDispose { cameraExecutor.shutdown() }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
            cameraProviderFuture.addListener({
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }

                val barcodeScanner = BarcodeScanning.getClient()
                val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage != null && !hasDetected) {
                        val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                        if (latestOcrFlag) {
                            hasDetected = true
                            textRecognizer.process(image)
                                .addOnSuccessListener { visionText ->
                                    ContextCompat.getMainExecutor(ctx).execute {
                                        onOcrCaptured(visionText.text)
                                    }
                                }
                                .addOnCompleteListener { imageProxy.close() }
                        } else {
                            barcodeScanner.process(image)
                                .addOnSuccessListener { barcodes ->
                                    val qrValue = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                    if (qrValue != null && !hasDetected) {
                                        hasDetected = true
                                        ContextCompat.getMainExecutor(ctx).execute {
                                            onQrDetected(qrValue)
                                        }
                                    }
                                }
                                .addOnCompleteListener { imageProxy.close() }
                        }
                    } else {
                        imageProxy.close()
                    }
                }

                try {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        imageAnalysis
                    )
                } catch (_: Exception) {
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
        modifier = Modifier.fillMaxSize()
    )
}

fun extractVpaFromUpi(upiUri: String): String {
    return try {
        val paMatch = Regex("[?&]pa=([^&]+)").find(upiUri)
        paMatch?.groupValues?.get(1)?.let { URLDecoder.decode(it, "UTF-8") } ?: ""
    } catch (_: Exception) {
        ""
    }
}

fun extractPayeeNameFromUpi(upiUri: String): String {
    return try {
        val pnMatch = Regex("[?&]pn=([^&]+)").find(upiUri)
        pnMatch?.groupValues?.get(1)?.let { URLDecoder.decode(it, "UTF-8") } ?: ""
    } catch (_: Exception) {
        ""
    }
}

fun extractAmountFromUpi(upiUri: String): Double {
    return try {
        val amMatch = Regex("[?&]am=([0-9.]+)").find(upiUri)
        amMatch?.groupValues?.get(1)?.toDoubleOrNull() ?: 5000.0
    } catch (_: Exception) {
        5000.0
    }
}

fun isUserOnActiveCall(context: Context): Boolean {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    return audioManager.mode == AudioManager.MODE_IN_CALL || audioManager.mode == AudioManager.MODE_IN_COMMUNICATION
}

fun isLateNightHour(): Boolean {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return hour >= 23 || hour < 5
}