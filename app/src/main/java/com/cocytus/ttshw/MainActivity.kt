package com.cocytus.ttshw

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatImageButton
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.yalantis.ucrop.UCrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : AppCompatActivity() {

    enum class TtsMethod {
        STANDARD,
        PREMIUM
    }

    private val tag = "MainActivity"
    private val prefsName = "prefs"
    private val keyTutorialShown = "tutorial_shown"
    private val keyPremium = "premium_unlocked"
    private val keyUsePremium = "pref_use_premium"
    private val keyTtsVoice = "tts_selected_voice"
    private val keyTtsRate = "tts_rate"
    private val defaultCloudVoice = "es-ES-Chirp3-HD-Fenrir"
    private val initialQuota = 70000
    private val syncThreshold = 500
    private val freeItems = 5
    private val premiumItems = 20
    private val slotUttPrefix = "slotGen_"

    lateinit var prefs: SharedPreferences
    lateinit var adapter: QuickPhraseAdapter
    private lateinit var drawerLayout: DrawerLayout
    private lateinit var menuRecycler: RecyclerView
    private lateinit var shootButton: AppCompatImageButton
    private lateinit var textToSpeech: TextToSpeech
    private lateinit var googleSignInClient: GoogleSignInClient
    private lateinit var firebaseAuth: FirebaseAuth
    private lateinit var firestore: FirebaseFirestore
    private lateinit var authListener: FirebaseAuth.AuthStateListener
    private lateinit var signInLauncher: ActivityResultLauncher<Intent>

    private var digitalInkRecognizer: DigitalInkRecognizer? = null
    private var signInDialog: AlertDialog? = null
    private var bannerAdView: AdView? = null
    private var bannerHeightPx: Int = 0
    private val mobileAdsInitialized = AtomicBoolean(false)
    private var interstitialAd: InterstitialAd? = null
    private var currentPlayer: MediaPlayer? = null
    private var playerPreparing: Boolean = false

    private var ttsReady: Boolean = false
    private var modelReady: Boolean = false
    private var recognizerReady: Boolean = false
    private var isPremium: Boolean = false

    private var remainingQuota: Int = 70000
    private var localConsumed: Int = 0
    private var ttsCount: Int = 0

    private var pendingFile: File? = null
    private var pendingAudioSlot: Int? = null
    private var uCropInputUri: Uri? = null
    private var uCropOutputUri: Uri? = null
    private var cameraOutputFile: File? = null

    private var lastRecognizedText: String? = null
    private var lastAudioFile: File? = null
    private var lastAudioText: String? = null
    private var lastAudioMethod: TtsMethod? = null

    private var keyboardSavePending: Boolean = false
    private var keyboardText: String? = null
    private var keyboardAudio: File? = null

    private val httpClient = OkHttpClient()
    private val pendingSlotFiles = ConcurrentHashMap<String, File>()
    private val savingSlots: MutableSet<Int> = ConcurrentHashMap.newKeySet()

    private val uCropOptions: UCrop.Options by lazy {
        UCrop.Options().apply {
            setFreeStyleCropEnabled(true)
            setHideBottomControls(false)
            setShowCropFrame(true)
            setShowCropGrid(true)
        }
    }

    private val prefChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == keyUsePremium || key == keyPremium) {
            val latestPremium = prefs.getBoolean(keyPremium, false)
            if (latestPremium != isPremium) {
                isPremium = latestPremium
                updatePremiumLayoutState()
            }
        }
    }

    private val audioPickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val slot = pendingAudioSlot
        if (uri == null || slot == null) return@registerForActivityResult
        pendingAudioSlot = null

        var displayName = "audio_$slot.mp3"
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    cursor.getString(idx)?.let { displayName = it }
                }
            }

        val destFile = File(filesDir, "quick_phrase_audio_$slot.mp3")
        runCatching {
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: error("Cannot open audio stream")
        }.onFailure {
            Toast.makeText(this, R.string.msg_audio_playback_error, Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }

        prefs.edit()
            .putString("phrase_$slot", displayName.substringBeforeLast("."))
            .putString("phrase_audio_$slot", destFile.absolutePath)
            .apply()

        adapter.notifyItemChanged(slot)
        Toast.makeText(this, getString(R.string.msg_saved_audio_slot, slot), Toast.LENGTH_SHORT).show()
    }

    private val uCropLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val resultUri = result.data?.let { UCrop.getOutput(it) } ?: uCropOutputUri ?: return@registerForActivityResult
            processCroppedImageForOcr(resultUri)
        } else if (result.resultCode == UCrop.RESULT_ERROR && result.data != null) {
            val cropError = UCrop.getError(result.data!!)
            if (cropError != null) {
                Toast.makeText(
                    this,
                    getString(R.string.msg_crop_error, cropError.message.orEmpty()),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private val photoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            drawerLayout.closeDrawers()
            launchUCrop(uri)
        }
    }

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        drawerLayout.closeDrawers()
        val photoFile = cameraOutputFile ?: return@registerForActivityResult
        val inUri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", photoFile)
        launchUCrop(inUri)
    }

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            openCamera()
        } else {
            Toast.makeText(this, getString(R.string.msg_camera_permission_denied), Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        splashScreen.setKeepOnScreenCondition {
            !(ttsReady && modelReady && recognizerReady)
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        savedInstanceState?.let { state ->
            state.getString("UCROP_IN")?.let { uCropInputUri = Uri.parse(it) }
            state.getString("UCROP_OUT")?.let { uCropOutputUri = Uri.parse(it) }
            state.getString("CAMERA_FILE")?.let { cameraOutputFile = File(it) }
        }

        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            val insetsController = WindowCompat.getInsetsController(window, window.decorView)
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        setContentView(R.layout.activity_main)
        applyEdgeToEdgeInsets()
        pruneStartupCache()

        prefs = getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        isPremium = prefs.getBoolean(keyPremium, false)
        bannerHeightPx = resources.getDimensionPixelSize(R.dimen.default_actionbar_height)

        firebaseAuth = FirebaseAuth.getInstance()
        firestore = FirebaseFirestore.getInstance()

        @Suppress("DEPRECATION")
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(getString(R.string.default_web_client_id))
            .requestEmail()
            .build()
        @Suppress("DEPRECATION")
        googleSignInClient = GoogleSignIn.getClient(this, gso)

        signInLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { activityResult ->
            handleSignInResult(activityResult.resultCode, activityResult.data)
        }

        authListener = FirebaseAuth.AuthStateListener { auth ->
            if (auth.currentUser == null && signInDialog?.isShowing != true) {
                @Suppress("DEPRECATION")
                signInLauncher.launch(googleSignInClient.signInIntent)
            }
        }

        if (firebaseAuth.currentUser == null) {
            @Suppress("DEPRECATION")
            signInLauncher.launch(googleSignInClient.signInIntent)
        } else {
            loadUserQuota()
        }

        if (!isPremium) {
            initializeAdsAndBanner()
        }

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.fragment_container, DrawFragment())
                .commit()
        }

        drawerLayout = findViewById(R.id.drawer_layout)
        menuRecycler = findViewById(R.id.menu_recycler)
        shootButton = findViewById(R.id.shoot_button)

        val settingsButton: AppCompatImageButton = findViewById(R.id.settings_button)
        val keyboardButton: AppCompatImageButton = findViewById(R.id.keyboard_button)
        val redoButton: AppCompatImageButton = findViewById(R.id.redo_button)
        val recognizeButton: AppCompatImageButton = findViewById(R.id.recognize_button)
        val clearButton: AppCompatImageButton = findViewById(R.id.clear_button)
        val saveTtsButton: AppCompatImageButton = findViewById(R.id.save_tts_button)
        val tutorialButton: AppCompatImageButton = findViewById(R.id.tutorial_button)
        val pauseButton: AppCompatImageButton = findViewById(R.id.pause_button)

        pauseButton.setOnClickListener { handlePauseAudio() }
        tutorialButton.setOnClickListener { showTutorialDialog() }
        settingsButton.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        keyboardButton.setOnClickListener { showKeyboardInputDialog() }
        redoButton.setOnClickListener { handleReplayLastAudio() }
        saveTtsButton.setOnClickListener { handleSaveToQuickPhraseSlot() }

        adapter = QuickPhraseAdapter(
            this,
            if (isPremium) premiumItems else freeItems,
            this
        )
        menuRecycler.layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        menuRecycler.adapter = adapter
        ContextCompat.getDrawable(this, R.drawable.divider)?.let { drawable ->
            val decoration = DividerItemDecoration(this, DividerItemDecoration.VERTICAL)
            decoration.setDrawable(drawable)
            menuRecycler.addItemDecoration(decoration)
        }

        shootButton.setOnClickListener { showImageSourceDialog() }

        textToSpeech = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                textToSpeech.language = Locale.getDefault()
                applyStandardTtsVoiceConfig()
                ttsReady = true
            } else {
                Log.e(tag, "Error TTS init: status=$status")
                ttsReady = true
            }
        }
        textToSpeech.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}

            override fun onDone(utteranceId: String?) {
                if (utteranceId != null && utteranceId.startsWith(slotUttPrefix)) {
                    val file = pendingSlotFiles.remove(utteranceId)
                    if (file != null && file.length() > 0L) {
                        val slot = utteranceId.removePrefix(slotUttPrefix).toIntOrNull() ?: return
                        runOnUiThread {
                            prefs.edit().putString("phrase_audio_$slot", file.absolutePath).apply()
                            savingSlots.remove(slot)
                            adapter.notifyItemChanged(slot)
                            Toast.makeText(
                                this@MainActivity,
                                getString(R.string.msg_saved_audio_slot, slot),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                Log.e(tag, "TTS error on $utteranceId")
            }
        })

        recognizeButton.isEnabled = false
        clearButton.isEnabled = false
        initDigitalInkModel(recognizeButton, clearButton)

        recognizeButton.setOnClickListener { handleRecognizeCanvas() }
        clearButton.setOnClickListener {
            val drawFragment = supportFragmentManager.findFragmentById(R.id.fragment_container) as? DrawFragment
            drawFragment?.drawView?.clear()
        }

        updatePremiumLayoutState()
    }

    private fun applyEdgeToEdgeInsets() {
        val rootContent: View = findViewById(R.id.root_content)
        val menuPanel: View = findViewById(R.id.menu_panel)
        val rightPanel: View = findViewById(R.id.right_panel)

        ViewCompat.setOnApplyWindowInsetsListener(rootContent) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(insets.left, insets.top, insets.right, insets.bottom)
            windowInsets
        }

        ViewCompat.setOnApplyWindowInsetsListener(menuPanel) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(insets.left, insets.top, 0, insets.bottom)
            windowInsets
        }

        ViewCompat.setOnApplyWindowInsetsListener(rightPanel) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(0, insets.top, insets.right, insets.bottom)
            windowInsets
        }
    }

    private fun initializeAdsAndBanner() {
        val adContainer: FrameLayout = findViewById(R.id.ad_container)
        val adPlaceholder: View = findViewById(R.id.ad_placeholder)

        val adSize = computeAnchoredAdaptiveAdSize()
        bannerHeightPx = adSize.getHeightInPixels(this)
            .coerceAtLeast(resources.getDimensionPixelSize(R.dimen.default_actionbar_height))
        adPlaceholder.layoutParams = adPlaceholder.layoutParams.apply {
            height = bannerHeightPx
        }
        updatePremiumLayoutState()

        lifecycleScope.launch(Dispatchers.IO) {
            if (mobileAdsInitialized.compareAndSet(false, true)) {
                MobileAds.initialize(this@MainActivity) {}
            }
            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed || isPremium) return@withContext
                loadInterstitialAd()

                if (bannerAdView == null) {
                    val adView = AdView(this@MainActivity).apply {
                        adUnitId = BuildConfig.ADMOB_BANNER_UNIT_ID
                        setAdSize(adSize)
                        visibility = View.GONE
                        adListener = object : AdListener() {
                            override fun onAdLoaded() {
                                adPlaceholder.visibility = View.GONE
                                visibility = View.VISIBLE
                            }

                            override fun onAdFailedToLoad(error: LoadAdError) {
                                visibility = View.GONE
                                adPlaceholder.visibility = View.VISIBLE
                            }
                        }
                    }
                    adContainer.addView(
                        adView,
                        FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.WRAP_CONTENT,
                            Gravity.CENTER_HORIZONTAL
                        )
                    )
                    bannerAdView = adView
                    adView.loadAd(AdRequest.Builder().build())
                }
            }
        }
    }

    private fun computeAnchoredAdaptiveAdSize(): AdSize {
        val density = resources.displayMetrics.density
        val adWidthPixels = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val windowMetrics = windowManager.currentWindowMetrics
            val insets = windowMetrics.windowInsets.getInsetsIgnoringVisibility(
                android.view.WindowInsets.Type.systemBars() or
                    android.view.WindowInsets.Type.displayCutout()
            )
            windowMetrics.bounds.width() - insets.left - insets.right
        } else {
            resources.displayMetrics.widthPixels
        }
        val adWidthDp = (adWidthPixels / density).toInt().coerceAtLeast(320)
        return AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(this, adWidthDp)
    }

    private fun pruneStartupCache() {
        val now = System.currentTimeMillis()
        // Keep files younger than 1h so in-flight crop outputs survive activity recreation
        cacheDir.listFiles()?.forEach { file ->
            val name = file.name
            val isTemp = name.startsWith("ucrop_") ||
                name.startsWith("last_") ||
                name.startsWith("std_")
            if (isTemp && now - file.lastModified() > 3_600_000L) {
                file.delete()
            }
        }
    }

    private fun initDigitalInkModel(
        recognizeButton: AppCompatImageButton,
        clearButton: AppCompatImageButton
    ) {
        val preferredTag = Locale.getDefault().toLanguageTag()
        val modelIdentifier = runCatching {
            DigitalInkRecognitionModelIdentifier.fromLanguageTag(preferredTag)
        }.getOrNull() ?: runCatching {
            DigitalInkRecognitionModelIdentifier.fromLanguageTag("es")
        }.getOrNull()

        if (modelIdentifier == null) {
            Toast.makeText(this, getString(R.string.msg_language_not_supported), Toast.LENGTH_LONG).show()
            modelReady = true
            recognizerReady = true
            return
        }

        val model = DigitalInkRecognitionModel.builder(modelIdentifier).build()
        val conditions = DownloadConditions.Builder().build()
        val remoteModelManager = RemoteModelManager.getInstance()

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val alreadyDownloaded = runCatching {
                    remoteModelManager.isModelDownloaded(model).await()
                }.getOrDefault(false)
                if (!alreadyDownloaded) {
                    remoteModelManager.download(model, conditions).await()
                }
                modelReady = true
                digitalInkRecognizer = DigitalInkRecognition.getClient(
                    DigitalInkRecognizerOptions.builder(model).build()
                )
                recognizerReady = true
                withContext(Dispatchers.Main) {
                    recognizeButton.isEnabled = true
                    clearButton.isEnabled = true
                }
            } catch (e: Exception) {
                Log.e(tag, "Error downloading Digital Ink model", e)
                modelReady = true
                recognizerReady = true
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.msg_error_downloading_model),
                        Toast.LENGTH_LONG
                    ).show()
                    recognizeButton.isEnabled = false
                    clearButton.isEnabled = true
                }
            }
        }

        Handler(Looper.getMainLooper()).postDelayed({
            if (!modelReady || !recognizerReady) {
                Log.w(tag, "Digital Ink model download timeout – unblocking splash screen")
                modelReady = true
                recognizerReady = true
            }
        }, 10_000L)
    }

    private fun handleSignInResult(resultCode: Int, data: Intent?) {
        if (resultCode != RESULT_OK) {
            if (signInDialog?.isShowing != true) {
                val dialog = AlertDialog.Builder(this)
                    .setMessage(R.string.msg_must_login)
                    .setPositiveButton(R.string.try_again) { _, _ ->
                        signInDialog = null
                        @Suppress("DEPRECATION")
                        signInLauncher.launch(googleSignInClient.signInIntent)
                    }
                    .setNegativeButton(R.string.exit) { _, _ ->
                        finish()
                    }
                    .setOnDismissListener { signInDialog = null }
                    .setCancelable(false)
                    .create()
                dialog.show()
                signInDialog = dialog
            }
            return
        }

        try {
            @Suppress("DEPRECATION")
            val account = GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException::class.java)
            val credential = GoogleAuthProvider.getCredential(account.idToken, null)
            firebaseAuth.signInWithCredential(credential)
                .addOnSuccessListener {
                    loadUserQuota()
                    maybeShowFirstTimeTutorial()
                }
                .addOnFailureListener {
                    AlertDialog.Builder(this)
                        .setMessage(getString(R.string.msg_auth_failed))
                        .setPositiveButton(R.string.try_again) { _, _ ->
                            @Suppress("DEPRECATION")
                            signInLauncher.launch(googleSignInClient.signInIntent)
                        }
                        .setNegativeButton(R.string.exit) { _, _ ->
                            finish()
                        }
                        .setCancelable(false)
                        .create()
                        .show()
                }
            signInDialog?.dismiss()
            signInDialog = null
        } catch (e: Exception) {
            Log.e(tag, "Google Sign-In failed", e)
        }
    }

    private fun loadInterstitialAd() {
        if (isPremium) return
        InterstitialAd.load(
            this,
            BuildConfig.ADMOB_INTERSTITIAL_UNIT_ID,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    interstitialAd = null
                    Log.e(tag, "Interstitial failed to load: ${loadAdError.message}")
                }

                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialAd = ad
                    ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                        override fun onAdDismissedFullScreenContent() {
                            interstitialAd = null
                            loadInterstitialAd()
                        }
                    }
                    Log.d(tag, "Interstitial ad loaded")
                }
            }
        )
    }

    private fun handlePauseAudio() {
        currentPlayer?.let { player ->
            try {
                if (playerPreparing) {
                    player.reset()
                    playerPreparing = false
                    return
                } else if (player.isPlaying) {
                    player.pause()
                    return
                }
            } catch (_: Exception) {
            }
        }
        if (ttsReady && ::textToSpeech.isInitialized && textToSpeech.isSpeaking) {
            textToSpeech.stop()
        }
    }

    private fun handleRecognizeCanvas() {
        val drawFragment = supportFragmentManager.findFragmentById(R.id.fragment_container) as? DrawFragment
        val ink = drawFragment?.drawView?.getInk()
        if (ink == null) {
            Toast.makeText(this, getString(R.string.msg_draw_something_first), Toast.LENGTH_SHORT).show()
            return
        }
        digitalInkRecognizer?.recognize(ink)
            ?.addOnSuccessListener { result ->
                val text = result.candidates.firstOrNull()?.text.orEmpty()
                if (text.isBlank()) {
                    Toast.makeText(this, getString(R.string.msg_no_text_detected), Toast.LENGTH_SHORT).show()
                    return@addOnSuccessListener
                }
                lastRecognizedText = text
                speakText(text)
                ttsCount++
                if (!isPremium && ttsCount % 10 == 0) {
                    interstitialAd?.show(this)
                }
            }
            ?.addOnFailureListener { e ->
                Toast.makeText(
                    this,
                    getString(R.string.msg_error_recognizing, e.message.orEmpty()),
                    Toast.LENGTH_SHORT
                ).show()
                Log.e(tag, "Recognition failed", e)
            }
    }

    private fun showKeyboardInputDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_keyboard_input, null)
        val editText: EditText = view.findViewById(R.id.input_text)
        val btnCancel: TextView = view.findViewById(R.id.btn_cancel)
        val btnOk: TextView = view.findViewById(R.id.btn_ok)

        val dialog = AlertDialog.Builder(this)
            .setView(view)
            .create()
        dialog.show()

        btnCancel.setOnClickListener { dialog.dismiss() }
        btnOk.setOnClickListener {
            val text = editText.text.toString().trim()
            if (text.isBlank()) {
                Toast.makeText(this, R.string.toast_empty_text, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            lastRecognizedText = text
            val outFile = File(filesDir, "tts_keyboard.mp3")

            when (getCurrentTtsMethod()) {
                TtsMethod.STANDARD -> {
                    if (ttsReady) {
                        textToSpeech.stop()
                        applyStandardTtsVoiceConfig()
                        textToSpeech.speak(text, TextToSpeech.QUEUE_FLUSH, null, "keyboardSpeak")
                        textToSpeech.synthesizeToFile(text, null, outFile, "keyboardFile")
                    }
                    lastAudioFile = outFile
                    lastAudioText = text
                    lastAudioMethod = TtsMethod.STANDARD
                    keyboardSavePending = true
                    keyboardText = text
                    keyboardAudio = outFile
                    findViewById<AppCompatImageButton>(R.id.save_tts_button).isEnabled = true
                }

                TtsMethod.PREMIUM -> {
                    if (remainingQuota < text.length) {
                        Toast.makeText(this, getString(R.string.msg_quota_exhausted), Toast.LENGTH_LONG).show()
                        speakWithStandardTts(text)
                        dialog.dismiss()
                        return@setOnClickListener
                    }
                    lifecycleScope.launch(Dispatchers.IO) {
                        val bytes = fetchGoogleCloudTtsBytes(text)
                        withContext(Dispatchers.Main) {
                            if (bytes == null) {
                                Toast.makeText(
                                    this@MainActivity,
                                    R.string.msg_audio_generation_error,
                                    Toast.LENGTH_SHORT
                                ).show()
                                return@withContext
                            }
                            FileOutputStream(outFile).use { it.write(bytes) }
                            lastAudioFile = outFile
                            lastAudioText = text
                            lastAudioMethod = TtsMethod.PREMIUM
                            keyboardSavePending = true
                            keyboardText = text
                            keyboardAudio = outFile
                            consumeQuota(text.length)
                            playAudioFile(outFile)
                            findViewById<AppCompatImageButton>(R.id.save_tts_button).isEnabled = true
                        }
                    }
                }
            }
            dialog.dismiss()
        }
    }

    private fun handleReplayLastAudio() {
        val cachedFile = lastAudioFile?.takeIf { it.exists() && it.length() > 0L }
        if (cachedFile != null) {
            playAudioFile(cachedFile)
            return
        }
        val text = lastAudioText
        if (text.isNullOrEmpty()) {
            Toast.makeText(this, R.string.msg_no_text_to_replay, Toast.LENGTH_SHORT).show()
            return
        }
        if (lastAudioMethod == TtsMethod.STANDARD) {
            speakWithStandardTts(text)
        } else {
            speakText(text)
        }
    }

    private fun handleSaveToQuickPhraseSlot() {
        drawerLayout.closeDrawers()

        if (keyboardSavePending && keyboardText != null && keyboardAudio != null) {
            val slot = findFirstEmptySlot()
            if (slot != null) {
                prefs.edit().putString("phrase_$slot", keyboardText).apply()
                val slotFile = File(filesDir, "quick_phrase_audio_$slot.mp3")
                if (keyboardAudio!!.exists()) {
                    keyboardAudio!!.copyTo(slotFile, overwrite = true)
                    prefs.edit().putString("phrase_audio_$slot", slotFile.absolutePath).apply()
                }
                adapter.notifyItemChanged(slot)
                Toast.makeText(this, getString(R.string.msg_saved_audio_slot, slot), Toast.LENGTH_SHORT).show()
                keyboardSavePending = false
                keyboardText = null
                keyboardAudio = null
                lastRecognizedText = null
            } else {
                Toast.makeText(this, getString(R.string.msg_no_slot_available), Toast.LENGTH_SHORT).show()
            }
            return
        }

        val drawFragment = supportFragmentManager.findFragmentById(R.id.fragment_container) as? DrawFragment
        val ink = drawFragment?.drawView?.getInk()
        if (ink != null && ink.strokes.isNotEmpty()) {
            val slot = findFirstEmptySlot()
            if (slot == null) {
                Toast.makeText(this, getString(R.string.msg_no_slot_available), Toast.LENGTH_SHORT).show()
                return
            }
            digitalInkRecognizer?.recognize(ink)
                ?.addOnSuccessListener { result ->
                    val recognized = result.candidates.firstOrNull()?.text.orEmpty()
                    if (recognized.isBlank()) {
                        Toast.makeText(this, getString(R.string.msg_no_text_detected), Toast.LENGTH_SHORT).show()
                    } else {
                        prefs.edit().putString("phrase_$slot", recognized).apply()
                        savingSlots.add(slot)
                        val outFile = File(filesDir, "quick_phrase_audio_$slot.mp3")
                        lifecycleScope.launch(Dispatchers.IO) {
                            val path = generateAudioForSlot(recognized, outFile, slot)
                            withContext(Dispatchers.Main) {
                                if (path != null) {
                                    prefs.edit().putString("phrase_audio_$slot", path).apply()
                                    adapter.notifyItemChanged(slot)
                                    Toast.makeText(
                                        this@MainActivity,
                                        getString(R.string.msg_saved_audio_slot, slot),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    savingSlots.remove(slot)
                                } else if (getCurrentTtsMethod() == TtsMethod.STANDARD) {
                                    Toast.makeText(
                                        this@MainActivity,
                                        getString(R.string.msg_saving_audio),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    Toast.makeText(
                                        this@MainActivity,
                                        R.string.msg_audio_generation_error,
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    }
                }
                ?.addOnFailureListener { e ->
                    Toast.makeText(
                        this,
                        getString(R.string.msg_error_recognizing, e.message.orEmpty()),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            return
        }

        val ocrText = lastRecognizedText
        if (ocrText.isNullOrBlank()) {
            Toast.makeText(this, getString(R.string.msg_nothing_to_save), Toast.LENGTH_SHORT).show()
            return
        }
        val slot = findFirstEmptySlot()
        if (slot == null) {
            Toast.makeText(this, getString(R.string.msg_no_slot_available), Toast.LENGTH_SHORT).show()
            return
        }
        prefs.edit().putString("phrase_$slot", ocrText).apply()
        savingSlots.add(slot)
        val outFile = File(filesDir, "quick_phrase_audio_$slot.mp3")
        lifecycleScope.launch(Dispatchers.IO) {
            val path = generateAudioForSlot(ocrText, outFile, slot)
            withContext(Dispatchers.Main) {
                if (path != null) {
                    prefs.edit().putString("phrase_audio_$slot", path).apply()
                    adapter.notifyItemChanged(slot)
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.msg_saved_audio_slot, slot),
                        Toast.LENGTH_SHORT
                    ).show()
                    savingSlots.remove(slot)
                } else {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.msg_saving_audio),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    fun showAddQuickPhraseDialog(position: Int) {
        val view = layoutInflater.inflate(R.layout.dialog_quick_phrase, null)
        val editText: EditText = view.findViewById(R.id.input_text)
        val btnOk: TextView = view.findViewById(R.id.btn_ok)
        val btnCancel: TextView = view.findViewById(R.id.btn_cancel)
        val btnSound: ImageButton = view.findViewById(R.id.btn_sound)

        val dialog = AlertDialog.Builder(this, R.style.TransparentDialog)
            .setView(view)
            .create()

        btnOk.setOnClickListener {
            val text = editText.text.toString().trim()
            if (text.isNotEmpty()) {
                prefs.edit()
                    .putString("phrase_$position", text)
                    .remove("phrase_audio_$position")
                    .apply()
                adapter.notifyItemChanged(position)
            }
            dialog.dismiss()
        }

        btnSound.setOnClickListener {
            dialog.dismiss()
            pendingAudioSlot = position
            audioPickerLauncher.launch("audio/*")
        }

        btnCancel.setOnClickListener { dialog.dismiss() }
        dialog.show()
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    fun onPhraseClicked(position: Int, phrase: String) {
        val existingPath = prefs.getString("phrase_audio_$position", null)
        val existingFile = existingPath?.let { File(it) }
        if (existingFile != null && existingFile.exists() && existingFile.length() > 0L) {
            playAudioFile(existingFile)
            return
        }

        val outFile = File(filesDir, "quick_phrase_audio_$position.mp3")
        lifecycleScope.launch(Dispatchers.IO) {
            val path = generateAudioForSlot(phrase, outFile, position)
            withContext(Dispatchers.Main) {
                if (path != null) {
                    prefs.edit().putString("phrase_audio_$position", path).apply()
                    playAudioFile(File(path))
                } else if (getCurrentTtsMethod() == TtsMethod.STANDARD) {
                    speakWithStandardTts(phrase)
                }
            }
        }
    }

    private suspend fun generateAudioForSlot(text: String, outFile: File, slot: Int): String? {
        val cached = lastAudioFile
        if (cached != null &&
            cached.exists() &&
            cached.length() > 0L &&
            lastAudioText == text &&
            lastAudioMethod == getCurrentTtsMethod()
        ) {
            cached.copyTo(outFile, overwrite = true)
            return outFile.absolutePath
        }

        return when (getCurrentTtsMethod()) {
            TtsMethod.STANDARD -> {
                if (!ttsReady) return null
                val uttId = "$slotUttPrefix$slot"
                val params = Bundle().apply { putString("utteranceId", uttId) }
                pendingSlotFiles[uttId] = outFile
                withContext(Dispatchers.Main) {
                    textToSpeech.stop()
                    applyStandardTtsVoiceConfig()
                    textToSpeech.synthesizeToFile(text, params, outFile, uttId)
                }
                null
            }

            TtsMethod.PREMIUM -> {
                if (remainingQuota < text.length) return null
                val bytes = fetchGoogleCloudTtsBytes(text) ?: return null
                FileOutputStream(outFile).use { it.write(bytes) }
                withContext(Dispatchers.Main) {
                    consumeQuota(text.length)
                }
                outFile.absolutePath
            }
        }
    }

    private fun fetchGoogleCloudTtsBytes(text: String): ByteArray? {
        val savedVoice = prefs.getString(keyTtsVoice, defaultCloudVoice) ?: defaultCloudVoice
        val voiceName = if (
            savedVoice.contains("Chirp3") ||
            savedVoice.contains("Neural2") ||
            savedVoice.contains("Studio")
        ) {
            savedVoice
        } else {
            defaultCloudVoice
        }
        val languageCode = voiceName.split("-").take(2).joinToString("-")

        val payload = JSONObject().apply {
            put("input", JSONObject().put("text", text))
            put("voice", JSONObject().apply {
                put("languageCode", languageCode)
                put("name", voiceName)
            })
            put("audioConfig", JSONObject().put("audioEncoding", "MP3"))
        }

        val mediaType = "application/json; charset=utf-8".toMediaType()
        val body = payload.toString().toRequestBody(mediaType)
        val url = "https://texttospeech.googleapis.com/v1/text:synthesize?key=${BuildConfig.GOOGLE_TTS_API_KEY}"
        val request = Request.Builder().url(url).post(body).build()

        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                Log.e("GoogleTTS", "HTTP ${response.code}: ${response.message}")
                return@use null
            }
            val responseStr = response.body?.string() ?: return@use null
            val audioContent = JSONObject(responseStr).optString("audioContent", "").takeIf { it.isNotEmpty() }
                ?: return@use null
            Base64.decode(audioContent, Base64.DEFAULT)
        }
    }

    fun speakText(text: String) {
        if (ttsReady) {
            textToSpeech.stop()
        }
        when (getCurrentTtsMethod()) {
            TtsMethod.STANDARD -> speakWithStandardTts(text)
            TtsMethod.PREMIUM -> {
                lastRecognizedText = text
                if (remainingQuota < text.length) {
                    Toast.makeText(
                        this,
                        getString(R.string.msg_quota_exhausted),
                        Toast.LENGTH_LONG
                    ).show()
                    speakWithStandardTts(text)
                    return
                }
                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        val bytes = fetchGoogleCloudTtsBytes(text)
                        if (bytes == null) {
                            withContext(Dispatchers.Main) {
                                Toast.makeText(
                                    this@MainActivity,
                                    R.string.msg_audio_generation_error,
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            return@launch
                        }
                        lastAudioFile?.takeIf { it.exists() && it.parentFile == cacheDir }?.delete()
                        val file = File(cacheDir, "last_tts_audio.mp3")
                        FileOutputStream(file).use { it.write(bytes) }
                        lastAudioFile = file
                        lastAudioText = text
                        lastAudioMethod = TtsMethod.PREMIUM
                        withContext(Dispatchers.Main) {
                            consumeQuota(text.length)
                            playAudioFile(file)
                        }
                    } catch (e: Exception) {
                        Log.e(tag, "Synthesizing error", e)
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                this@MainActivity,
                                R.string.msg_audio_generation_error,
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }
        }
    }

    private fun speakWithStandardTts(text: String) {
        if (!ttsReady) return
        textToSpeech.stop()
        applyStandardTtsVoiceConfig()
        val unsignedHash = text.hashCode().toLong() and 0xFFFFFFFFL
        val file = File(cacheDir, "std_${unsignedHash}.mp3")
        pendingFile = file
        lastAudioFile = file
        lastAudioText = text
        lastAudioMethod = TtsMethod.STANDARD

        val streamBundle = Bundle().apply { putString("utteranceId", "STD_STREAM") }
        textToSpeech.speak(text, TextToSpeech.QUEUE_FLUSH, streamBundle, "STD_STREAM")

        val cacheBundle = Bundle().apply { putString("utteranceId", "STD_CACHE") }
        textToSpeech.synthesizeToFile(text, cacheBundle, file, "STD_CACHE")
    }

    fun playAudioFile(file: File) {
        if (!file.exists() || file.length() == 0L) {
            Toast.makeText(this, R.string.msg_audio_playback_error, Toast.LENGTH_SHORT).show()
            return
        }
        currentPlayer?.release()
        val mp = MediaPlayer()
        try {
            mp.setDataSource(file.absolutePath)
            playerPreparing = true
            mp.setOnPreparedListener { player ->
                playerPreparing = false
                player.start()
            }
            mp.setOnCompletionListener { player ->
                player.release()
                currentPlayer = null
            }
            mp.setOnErrorListener { player, _, _ ->
                playerPreparing = false
                player.release()
                currentPlayer = null
                Toast.makeText(this, R.string.msg_audio_playback_error, Toast.LENGTH_SHORT).show()
                true
            }
            mp.prepareAsync()
            currentPlayer = mp
        } catch (e: Exception) {
            playerPreparing = false
            mp.release()
            currentPlayer = null
            Toast.makeText(this, R.string.msg_audio_playback_error, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showImageSourceDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_image_source, null)
        val optCamera: View = view.findViewById(R.id.option_camera)
        val optGallery: View = view.findViewById(R.id.option_gallery)
        val optCancel: View = view.findViewById(R.id.option_cancel)

        val dialog = AlertDialog.Builder(this, R.style.TransparentDialog)
            .setView(view)
            .create()

        optCamera.setOnClickListener {
            dialog.dismiss()
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                openCamera()
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
        optGallery.setOnClickListener {
            dialog.dismiss()
            openGallery()
        }
        optCancel.setOnClickListener { dialog.dismiss() }

        dialog.show()
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun openCamera() {
        val file = File(cacheDir, "last_photo_${System.currentTimeMillis()}.png")
        cameraOutputFile = file
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
        val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
            putExtra(MediaStore.EXTRA_OUTPUT, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        cameraLauncher.launch(intent)
    }

    private fun openGallery() {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    private fun launchUCrop(sourceUri: Uri) {
        val outUri = Uri.fromFile(File(cacheDir, "ucrop_${System.currentTimeMillis()}.jpg"))
        uCropInputUri = sourceUri
        uCropOutputUri = outUri
        val cropIntent = UCrop.of(sourceUri, outUri)
            .withOptions(uCropOptions)
            .withMaxResultSize(2000, 2000)
            .getIntent(this)
        uCropLauncher.launch(cropIntent)
    }

    private fun processCroppedImageForOcr(resultUri: Uri) {
        val progress: ProgressBar = findViewById(R.id.progress_ocr)
        progress.visibility = View.VISIBLE
        progress.bringToFront()

        lifecycleScope.launch {
            try {
                val recognized = withContext(Dispatchers.IO) {
                    val rawBitmap = contentResolver.openInputStream(resultUri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    } ?: resultUri.path?.let { BitmapFactory.decodeFile(it) }
                        ?: return@withContext null

                    val scale = minOf(1024f / rawBitmap.width, 1024f / rawBitmap.height, 1f)
                    val targetBitmap = if (scale < 1f) {
                        Bitmap.createScaledBitmap(
                            rawBitmap,
                            (rawBitmap.width * scale).toInt().coerceAtLeast(1),
                            (rawBitmap.height * scale).toInt().coerceAtLeast(1),
                            true
                        ).also {
                            if (it !== rawBitmap) rawBitmap.recycle()
                        }
                    } else {
                        rawBitmap
                    }

                    val image = InputImage.fromBitmap(targetBitmap, 0)
                    OcrHelper.recognize(image)
                }

                progress.visibility = View.GONE
                if (recognized.isNullOrBlank()) {
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.msg_no_text_detected),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@launch
                }
                lastRecognizedText = recognized
                speakText(recognized)
                findViewById<AppCompatImageButton>(R.id.save_tts_button).isEnabled = true
            } catch (e: Exception) {
                progress.visibility = View.GONE
                Log.e(tag, "OCR error", e)
                Toast.makeText(
                    this@MainActivity,
                    getString(R.string.msg_ocr_error_generic),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun showTutorialDialog() {
        val images = intArrayOf(
            R.drawable.tuto_1,
            R.drawable.tuto_2,
            R.drawable.tuto_3,
            R.drawable.tuto_4,
            R.drawable.tuto_5,
            R.drawable.tuto_6,
            R.drawable.tuto_phrases,
            R.drawable.audio_tuto,
            R.drawable.ocrbutton_tuto
        )
        var currentIndex = 0

        val dialog = AlertDialog.Builder(this, R.style.TransparentDialog)
            .setView(R.layout.dialog_tutorial)
            .create()

        dialog.setOnShowListener {
            val img: ImageView = dialog.findViewById(R.id.imgTutorial) ?: return@setOnShowListener
            val arrowL: ImageView = dialog.findViewById(R.id.arrowLeft) ?: return@setOnShowListener
            val arrowR: ImageView = dialog.findViewById(R.id.arrowRight) ?: return@setOnShowListener

            fun updateArrows() {
                arrowL.visibility = if (currentIndex > 0) View.VISIBLE else View.GONE
                arrowR.visibility = if (currentIndex >= images.size - 1) View.GONE else View.VISIBLE
            }

            fun transitionTo(targetIndex: Int, forward: Boolean) {
                val w = img.width.toFloat()
                img.animate()
                    .translationX(if (forward) -w else w)
                    .setDuration(250L)
                    .withEndAction {
                        currentIndex = targetIndex
                        img.setImageResource(images[targetIndex])
                        img.translationX = if (forward) w else -w
                        img.animate().translationX(0f).setDuration(250L).start()
                        updateArrows()
                    }
                    .start()
            }

            img.setImageResource(images[currentIndex])
            updateArrows()

            img.setOnTouchListener(object : OnSwipeTouchListener(this) {
                override fun onSwipeRight() {
                    if (currentIndex > 0) transitionTo(currentIndex - 1, forward = false)
                }

                override fun onSwipeLeft() {
                    if (currentIndex < images.size - 1) transitionTo(currentIndex + 1, forward = true)
                }
            })

            arrowL.setOnClickListener {
                if (currentIndex > 0) transitionTo(currentIndex - 1, forward = false)
            }
            arrowR.setOnClickListener {
                if (currentIndex < images.size - 1) transitionTo(currentIndex + 1, forward = true)
            }
        }
        dialog.show()
    }

    private fun maybeShowFirstTimeTutorial() {
        if (prefs.getBoolean(keyTutorialShown, false)) return
        Handler(Looper.getMainLooper()).post { showTutorialDialog() }
        prefs.edit().putBoolean(keyTutorialShown, true).apply()
    }

    private fun findFirstEmptySlot(): Int? {
        val maxSlots = if (isPremium) premiumItems else freeItems
        for (i in 0 until maxSlots) {
            val saved = prefs.getString("phrase_$i", null)
            if (saved.isNullOrEmpty()) return i
        }
        return null
    }

    private fun getCurrentTtsMethod(): TtsMethod {
        return if (isPremium && prefs.getBoolean(keyUsePremium, false)) {
            TtsMethod.PREMIUM
        } else {
            TtsMethod.STANDARD
        }
    }

    private fun applyStandardTtsVoiceConfig() {
        if (!::textToSpeech.isInitialized) return
        val selected = prefs.getString(keyTtsVoice, getString(R.string.voice_default))
        when (selected) {
            getString(R.string.voice_slow) -> textToSpeech.setSpeechRate(0.8f)
            getString(R.string.voice_fast) -> textToSpeech.setSpeechRate(1.2f)
            getString(R.string.pitch_low) -> textToSpeech.setPitch(0.8f)
            getString(R.string.pitch_high) -> textToSpeech.setPitch(1.2f)
            getString(R.string.voice_default) -> {
                textToSpeech.setSpeechRate(1.0f)
                textToSpeech.setPitch(1.0f)
            }
            else -> {
                val matchingVoice = textToSpeech.voices?.firstOrNull { it.name == selected }
                if (matchingVoice != null) {
                    textToSpeech.voice = matchingVoice
                }
            }
        }
        val rate = prefs.getFloat(keyTtsRate, 1.0f)
        textToSpeech.setSpeechRate(rate)
    }

    private fun loadUserQuota() {
        val user = firebaseAuth.currentUser
        if (user == null) {
            Toast.makeText(this, getString(R.string.msg_not_signed_in), Toast.LENGTH_LONG).show()
            return
        }
        val localCachedQuota = prefs.getInt("cached_remaining_quota", initialQuota)
        val pendingOfflinePremiumSync = prefs.getBoolean("pending_firestore_premium_sync", false)
        remainingQuota = localCachedQuota
        localConsumed = 0

        val docRef = firestore.collection("users").document(user.uid)
        docRef.get()
            .addOnSuccessListener { snapshot ->
                if (!snapshot.exists()) {
                    val seedPremium = isPremium
                    val seedQuota = localCachedQuota
                    docRef.set(
                        mapOf(
                            "remainingQuota" to seedQuota,
                            "premiumUnlocked" to seedPremium
                        ),
                        SetOptions.merge()
                    )
                    return@addOnSuccessListener
                }

                val remotePremium = snapshot.getBoolean("premiumUnlocked") == true
                val remoteQuota = snapshot.getLong("remainingQuota")?.toInt()

                if (pendingOfflinePremiumSync && isPremium) {
                    // Sync pending local entitlement to Firestore before pulling remote quota
                    val mergedQuota = maxOf(localCachedQuota, remoteQuota ?: 0)
                    remainingQuota = mergedQuota
                    docRef.set(
                        mapOf(
                            "remainingQuota" to mergedQuota,
                            "premiumUnlocked" to true
                        ),
                        SetOptions.merge()
                    ).addOnSuccessListener {
                        prefs.edit()
                            .putBoolean("pending_firestore_premium_sync", false)
                            .putInt("cached_remaining_quota", mergedQuota)
                            .apply()
                    }
                } else {
                    remainingQuota = remoteQuota ?: localCachedQuota
                    val effectivePremium = isPremium || remotePremium
                    val editor = prefs.edit().putInt("cached_remaining_quota", remainingQuota)
                    if (effectivePremium != isPremium) {
                        isPremium = effectivePremium
                        editor.putBoolean(keyPremium, true)
                        updatePremiumLayoutState()
                    }
                    editor.apply()
                }
                localConsumed = 0
            }
            .addOnFailureListener { e ->
                Log.e(tag, "Error reading quota from Firestore", e)
            }
    }

    private fun consumeQuota(chars: Int) {
        remainingQuota = (remainingQuota - chars).coerceAtLeast(0)
        prefs.edit().putInt("cached_remaining_quota", remainingQuota).apply()
        localConsumed += chars
        if (localConsumed >= syncThreshold) {
            val user = firebaseAuth.currentUser
            if (user == null) {
                Log.w(tag, "syncQuota: No authenticated user")
                return
            }
            val docRef = firestore.collection("users").document(user.uid)
            val consumedToSync = localConsumed
            firestore.runTransaction { transaction ->
                val snap = transaction.get(docRef)
                val baseQuota = snap.getLong("remainingQuota")?.toInt() ?: (remainingQuota + consumedToSync)
                val updated = (baseQuota - consumedToSync).coerceAtLeast(0)
                transaction.set(docRef, mapOf("remainingQuota" to updated), SetOptions.merge())
                updated
            }.addOnSuccessListener { newQuota ->
                localConsumed = (localConsumed - consumedToSync).coerceAtLeast(0)
                remainingQuota = newQuota
                prefs.edit().putInt("cached_remaining_quota", remainingQuota).apply()
            }.addOnFailureListener { e ->
                Log.e(tag, "Quota Sync Error", e)
            }
        }
    }

    private fun updatePremiumLayoutState() {
        val adContainer: FrameLayout = findViewById(R.id.ad_container)
        val fragmentContainer: View = findViewById(R.id.fragment_container)
        val saveBtn: AppCompatImageButton = findViewById(R.id.save_tts_button)
        val saveMargin = resources.getDimensionPixelSize(R.dimen.save_btn_margin)
        val topOffset = bannerHeightPx.takeIf { it > 0 }
            ?: resources.getDimensionPixelSize(R.dimen.default_actionbar_height)

        if (isPremium) {
            adContainer.visibility = View.GONE
            bannerAdView?.destroy()
            bannerAdView = null
            interstitialAd = null

            (fragmentContainer.layoutParams as ViewGroup.MarginLayoutParams).apply {
                topMargin = 0
                fragmentContainer.layoutParams = this
            }
            (saveBtn.layoutParams as FrameLayout.LayoutParams).apply {
                gravity = Gravity.TOP or Gravity.END
                topMargin = saveMargin
                marginEnd = saveMargin
                saveBtn.layoutParams = this
            }
        } else {
            adContainer.visibility = View.VISIBLE
            (fragmentContainer.layoutParams as ViewGroup.MarginLayoutParams).apply {
                topMargin = topOffset
                fragmentContainer.layoutParams = this
            }
            (saveBtn.layoutParams as FrameLayout.LayoutParams).apply {
                gravity = Gravity.TOP or Gravity.END
                topMargin = topOffset + saveMargin
                marginEnd = saveMargin
                saveBtn.layoutParams = this
            }
        }

        if (::adapter.isInitialized) {
            val targetMax = if (isPremium) premiumItems else freeItems
            if (targetMax != adapter.maxItems) {
                adapter.maxItems = targetMax
                adapter.notifyDataSetChanged()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        firebaseAuth.addAuthStateListener(authListener)
        if (firebaseAuth.currentUser != null) {
            maybeShowFirstTimeTutorial()
        }
        val latestPremium = prefs.getBoolean(keyPremium, false)
        if (latestPremium != isPremium) {
            isPremium = latestPremium
            updatePremiumLayoutState()
        }
        prefs.registerOnSharedPreferenceChangeListener(prefChangeListener)
    }

    override fun onResume() {
        super.onResume()
        bannerAdView?.resume()
    }

    override fun onPause() {
        bannerAdView?.pause()
        super.onPause()
        if (!isPremium || localConsumed <= 0) return
        val user = firebaseAuth.currentUser ?: return
        val consumedToSync = localConsumed
        val docRef = firestore.collection("users").document(user.uid)
        firestore.runTransaction { transaction ->
            val snap = transaction.get(docRef)
            val baseQuota = snap.getLong("remainingQuota")?.toInt() ?: (remainingQuota + consumedToSync)
            val updated = (baseQuota - consumedToSync).coerceAtLeast(0)
            transaction.set(docRef, mapOf("remainingQuota" to updated), SetOptions.merge())
            updated
        }.addOnSuccessListener { syncedQuota ->
            localConsumed = (localConsumed - consumedToSync).coerceAtLeast(0)
            remainingQuota = syncedQuota
            prefs.edit().putInt("cached_remaining_quota", remainingQuota).apply()
        }.addOnFailureListener { e ->
            Log.e(tag, "Error sync onPause", e)
        }
    }

    override fun onStop() {
        firebaseAuth.removeAuthStateListener(authListener)
        super.onStop()
        prefs.unregisterOnSharedPreferenceChangeListener(prefChangeListener)
        currentPlayer?.release()
        playerPreparing = false
        currentPlayer = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        uCropInputUri?.let { outState.putString("UCROP_IN", it.toString()) }
        uCropOutputUri?.let { outState.putString("UCROP_OUT", it.toString()) }
        cameraOutputFile?.let { outState.putString("CAMERA_FILE", it.absolutePath) }
    }

    override fun onDestroy() {
        bannerAdView?.destroy()
        bannerAdView = null
        digitalInkRecognizer?.close()
        digitalInkRecognizer = null
        currentPlayer?.let { player ->
            try {
                if (player.isPlaying) player.stop()
            } catch (_: Exception) {
            }
            player.reset()
            player.release()
        }
        currentPlayer = null
        if (::textToSpeech.isInitialized) {
            textToSpeech.stop()
            textToSpeech.shutdown()
        }
        super.onDestroy()
    }
}
