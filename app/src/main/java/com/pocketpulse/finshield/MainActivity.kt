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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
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

    fun clearAuditLogs(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_AUDIT_LOG).apply()
    }
}

object EdgeFraudEngine {
    fun evaluateUpiOffline(
        qrPayload: String,
        merchantSticker: String,
        onCall: Boolean,
        lateNight: Boolean,
        isTrusted: Boolean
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
            finalScore >= 65 -> 15
            finalScore >= 35 -> 5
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

    fun evaluateTextOffline(extractedText: String): LocalAuditResult {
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
            coolingSeconds = if (finalScore >= 60) 15 else 0,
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

// Custom Canvas Background replicating iQOO Builders Cup Silicon Die & Diagonal Bevel Geometry
@Composable
fun IqooBuildersCupBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = BuildersCarbonBlack)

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

        // Silicon processor matrix blocks in upper-right / mid-right background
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

        // Signature diagonal Builders Cup bevel triangle lines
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

        val innerBevelPath = Path().apply {
            moveTo(size.width * 0.14f, 0f)
            lineTo(size.width * 0.88f, size.height * 0.44f)
            lineTo(size.width * 0.10f, size.height * 0.88f)
        }
        drawPath(
            path = innerBevelPath,
            color = Color(0xFF1A1B1E),
            style = Stroke(width = 1.5.dp.toPx())
        )
    }
}

@Composable
fun FinShieldScreen(sharedImageUri: Uri?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

    var qrInput by remember { mutableStateOf("upi://pay?pa=quickpay99@oksbi&pn=Charitable%20Trust&am=5000") }
    var stickerName by remember { mutableStateOf("Charitable Trust") }
    var extractedText by remember { mutableStateOf("") }
    var verdict by remember { mutableStateOf("READY") }
    var score by remember { mutableStateOf(0) }
    var reasons by remember { mutableStateOf<List<String>>(emptyList()) }
    var coolingSeconds by remember { mutableStateOf(0) }
    var engineMode by remember { mutableStateOf("NPU + MURIL") }
    var isLoading by remember { mutableStateOf(false) }
    var isScanningCamera by remember { mutableStateOf(false) }
    var captureOcrTrigger by remember { mutableStateOf(false) }
    var trustedVpas by remember { mutableStateOf(ShieldVault.getTrustedVpas(context)) }
    var auditLogs by remember { mutableStateOf(ShieldVault.getAuditLogs(context)) }

    val currentVpa = extractVpaFromUpi(qrInput).lowercase()
    val isCurrentVpaTrusted = currentVpa.isNotBlank() && trustedVpas.contains(currentVpa)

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
                coolingSeconds = if (score >= 60) 15 else 0
                engineMode = "MURIL FUSION"
            } catch (_: Exception) {
                val offline = EdgeFraudEngine.evaluateTextOffline(ocrText)
                score = offline.score
                verdict = offline.verdict
                reasons = offline.reasons
                coolingSeconds = offline.coolingSeconds
                engineMode = offline.engineMode
            } finally {
                isLoading = false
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
                coolingSeconds = fusionRes.trigger_cooling_off_seconds
                engineMode = "MURIL FUSION"
            } catch (_: Exception) {
                val offline = EdgeFraudEngine.evaluateUpiOffline(
                    qrPayload = payload,
                    merchantSticker = merchant,
                    onCall = onCall,
                    lateNight = lateNight,
                    isTrusted = false
                )
                score = offline.score
                verdict = offline.verdict
                reasons = offline.reasons
                coolingSeconds = offline.coolingSeconds
                engineMode = offline.engineMode
            } finally {
                isLoading = false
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

    Box(modifier = Modifier.fillMaxSize()) {
        IqooBuildersCupBackground()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Top Competition Header Bar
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

                // Pill Badge matching "YOUR TEAM" button style
                Surface(
                    color = BuildersYellow,
                    shape = CircleShape
                ) {
                    Text(
                        engineMode,
                        color = BuildersCarbonBlack,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            // Hero Title Block matching "BUILDERS CUP INDIA EDITION"
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    ">>>",
                    color = BuildersMutedGrey,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 2.sp
                )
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
                        "NPU — ON-DEVICE AI  •  INDIA EDITION",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.2.sp,
                        color = BuildersWhite
                    )
                }
            }

            // Hardware & Telemetry Pills matching "FINALE DEC 26 - 27 | BENGALURU"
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

            // Dual-Mode Live CameraX Scanner (QR + Screen OCR)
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
                        "SCAN LIVE UPI QR / SCREEN OCR  >",
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        letterSpacing = 0.8.sp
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
                                "UPI QR PAYLOAD URI",
                                color = BuildersYellow,
                                fontFamily = FontFamily.Monospace,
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
                                "DISPLAYED MERCHANT / STICKER",
                                color = BuildersYellow,
                                fontFamily = FontFamily.Monospace,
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

            // Signature Yellow Pill CTA matching "OPEN YOUR TEAM >"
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
                    if (isLoading) "RUNNING NPU RISK FUSION..." else "VERIFY PAYMENT & DEVICE RISK  >",
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    letterSpacing = 0.8.sp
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
                            "VERDICT: $verdict",
                            color = accentColor,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 16.sp,
                            letterSpacing = 0.6.sp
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
                                "COOLING-OFF SHIELD ACTIVE: LOCKED (${coolingSeconds}s)",
                                color = BuildersYellow,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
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
                                text = if (coolingSeconds > 0) "SHIELDED PAY LOCKED (${coolingSeconds}s)" else "PROCEED TO UPI APP  >",
                                color = if (payEnabled) BuildersEmerald else BuildersMutedGrey,
                                fontFamily = FontFamily.Monospace,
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "■ SHIELD TELEMETRY LOG",
                                color = BuildersYellow,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            )
                            TextButton(onClick = {
                                ShieldVault.clearAuditLogs(context)
                                auditLogs = emptyList()
                            }) {
                                Text("CLEAR", color = BuildersMutedGrey, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                            }
                        }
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