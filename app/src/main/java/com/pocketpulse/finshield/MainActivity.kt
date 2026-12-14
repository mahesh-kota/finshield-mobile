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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import java.net.URLDecoder
import java.util.Calendar
import java.util.concurrent.Executors

// iQOO Motorsport & Cyber-Tactical Palette
val IqooObsidian = Color(0xFF090B10)
val IqooSurface = Color(0xFF121622)
val IqooSurfaceElevated = Color(0xFF1A2030)
val IqooRacingGold = Color(0xFFFFB800)
val IqooElectricCyan = Color(0xFF00E5FF)
val IqooCrimsonAlert = Color(0xFFFF2A55)
val IqooAmberWarn = Color(0xFFFF9100)
val IqooEmeraldSafe = Color(0xFF00E676)
val IqooTextPrimary = Color(0xFFF4F6FA)
val IqooTextMuted = Color(0xFF8E9BB0)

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

    val service: FinShieldApi by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(FinShieldApi::class.java)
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

        val iqooColorScheme = darkColorScheme(
            primary = IqooRacingGold,
            onPrimary = IqooObsidian,
            secondary = IqooElectricCyan,
            onSecondary = IqooObsidian,
            background = IqooObsidian,
            surface = IqooSurface,
            onBackground = IqooTextPrimary,
            onSurface = IqooTextPrimary
        )

        setContent {
            MaterialTheme(colorScheme = iqooColorScheme) {
                FinShieldScreen(sharedImageUri = sharedImageUri)
            }
        }
    }
}

@Composable
fun FinShieldScreen(sharedImageUri: Uri?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var qrInput by remember { mutableStateOf("upi://pay?pa=quickpay99@oksbi&pn=Charitable%20Trust&am=5000") }
    var stickerName by remember { mutableStateOf("Charitable Trust") }
    var extractedText by remember { mutableStateOf("") }
    var verdict by remember { mutableStateOf("READY") }
    var score by remember { mutableStateOf(0) }
    var reasons by remember { mutableStateOf<List<String>>(emptyList()) }
    var coolingSeconds by remember { mutableStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var isScanningCamera by remember { mutableStateOf(false) }
    var captureOcrTrigger by remember { mutableStateOf(false) }

    fun runTextAudit(ocrText: String, source: String) {
        scope.launch {
            isLoading = true
            try {
                val res = ApiClient.service.analyzeText(TextAnalyzeReq(ocrText, source))
                score = res.risk_score ?: 0
                verdict = res.verdict
                reasons = res.red_flags
                coolingSeconds = if (score >= 60) 15 else 0
            } catch (e: Exception) {
                verdict = "BACKEND ERROR"
                score = 0
                reasons = listOf("Ensure Uvicorn is running on 0.0.0.0:8000 (${e.message})")
            } finally {
                isLoading = false
            }
        }
    }

    fun runUpiAudit(payload: String, merchant: String) {
        scope.launch {
            isLoading = true
            try {
                val upiRes = ApiClient.service.verifyUpi(UPIVerifyReq(payload, merchant))
                val onCall = isUserOnActiveCall(context)
                val lateNight = isLateNightHour()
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
            } catch (e: Exception) {
                verdict = "BACKEND ERROR"
                score = 0
                reasons = listOf("Ensure Uvicorn is running on 0.0.0.0:8000 (${e.message})")
            } finally {
                isLoading = false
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(colors = listOf(Color(0xFF0E131F), IqooObsidian)))
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // iQOO Tactical Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "FINSHIELD",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.5.sp,
                        color = IqooRacingGold
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "PRO",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = IqooObsidian,
                        modifier = Modifier
                            .background(IqooElectricCyan, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    "ON-DEVICE UPI & SCAM TELEMETRY",
                    fontSize = 11.sp,
                    letterSpacing = 1.sp,
                    color = IqooTextMuted
                )
            }

            Surface(
                color = IqooSurfaceElevated,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, IqooRacingGold.copy(alpha = 0.5f))
            ) {
                Text(
                    "iQOO Z7s",
                    color = IqooRacingGold,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        // Telemetry Sensor Status Strip
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val onCall = isUserOnActiveCall(context)
            val lateNight = isLateNightHour()
            TelemetryChip(
                label = if (onCall) "CALL: ACTIVE!" else "CALL: CLEAR",
                activeAlert = onCall,
                modifier = Modifier.weight(1f)
            )
            TelemetryChip(
                label = if (lateNight) "WINDOW: NIGHT" else "WINDOW: NORMAL",
                activeAlert = lateNight,
                modifier = Modifier.weight(1f)
            )
        }

        // Dual-Mode Live CameraX Scanner (QR + Screen OCR)
        if (isScanningCamera) {
            Card(
                colors = CardDefaults.cardColors(containerColor = IqooSurface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.5.dp, IqooElectricCyan),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "DUAL OPTICS // QR + SCREEN OCR",
                            color = IqooElectricCyan,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        TextButton(onClick = { isScanningCamera = false }) {
                            Text("CLOSE", color = IqooCrimsonAlert, fontWeight = FontWeight.Bold)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(2.dp, IqooRacingGold, RoundedCornerShape(10.dp))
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
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = IqooElectricCyan,
                            contentColor = IqooObsidian
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("CAPTURE & AUDIT SCREEN TEXT (OCR)", fontWeight = FontWeight.Black, fontSize = 12.sp)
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
                border = BorderStroke(1.5.dp, IqooElectricCyan),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = IqooSurface,
                    contentColor = IqooElectricCyan
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    "OPEN LIVE SCANNER (QR + SCREEN OCR)",
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
            }
        }

        // Input Telemetry Card
        Card(
            colors = CardDefaults.cardColors(containerColor = IqooSurface),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, Color(0xFF263044)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = qrInput,
                    onValueChange = { qrInput = it },
                    label = { Text("UPI QR Payload URI", color = IqooElectricCyan) },
                    textStyle = LocalTextStyle.current.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        color = IqooTextPrimary
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IqooRacingGold,
                        unfocusedBorderColor = Color(0xFF33415C),
                        cursorColor = IqooRacingGold
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = stickerName,
                    onValueChange = { stickerName = it },
                    label = { Text("Displayed Merchant / Sticker Name", color = IqooElectricCyan) },
                    textStyle = LocalTextStyle.current.copy(color = IqooTextPrimary),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IqooRacingGold,
                        unfocusedBorderColor = Color(0xFF33415C),
                        cursorColor = IqooRacingGold
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Primary iQOO Gold Action Trigger
        Button(
            onClick = { runUpiAudit(qrInput, stickerName) },
            enabled = !isLoading,
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = IqooRacingGold,
                contentColor = IqooObsidian,
                disabledContainerColor = IqooRacingGold.copy(alpha = 0.4f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Text(
                if (isLoading) "RUNNING RISK FUSION..." else "VERIFY PAYMENT & DEVICE RISK",
                fontWeight = FontWeight.Black,
                fontSize = 14.sp,
                letterSpacing = 0.8.sp
            )
        }

        // Risk Verdict Telemetry Banner
        val accentColor = when (verdict) {
            "HIGH RISK", "BACKEND ERROR", "CAMERA DENIED" -> IqooCrimsonAlert
            "CAUTION" -> IqooAmberWarn
            "SAFE" -> IqooEmeraldSafe
            else -> IqooElectricCyan
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = IqooSurfaceElevated),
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
                        fontSize = 17.sp,
                        letterSpacing = 0.6.sp
                    )
                    Text(
                        "$score / 100",
                        color = IqooTextPrimary,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 16.sp
                    )
                }

                LinearProgressIndicator(
                    progress = { (score.coerceIn(0, 100)) / 100f },
                    color = accentColor,
                    trackColor = IqooObsidian,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                )

                if (coolingSeconds > 0) {
                    Surface(
                        color = IqooCrimsonAlert.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, IqooRacingGold),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "COOLING-OFF SHIELD ACTIVE: WAIT ${coolingSeconds}s",
                            color = IqooRacingGold,
                            fontWeight = FontWeight.Black,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (reasons.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        reasons.forEach { reason ->
                            Row(verticalAlignment = Alignment.Top) {
                                Text("▸ ", color = accentColor, fontWeight = FontWeight.Bold)
                                Text(reason, color = IqooTextPrimary, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TelemetryChip(label: String, activeAlert: Boolean, modifier: Modifier = Modifier) {
    val color = if (activeAlert) IqooCrimsonAlert else IqooEmeraldSafe
    Surface(
        color = IqooSurface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.6f)),
        modifier = modifier
    ) {
        Text(
            text = label,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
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