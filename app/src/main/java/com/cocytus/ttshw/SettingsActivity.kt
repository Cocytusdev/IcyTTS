package com.cocytus.ttshw

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.google.android.material.appbar.MaterialToolbar
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Collections
import java.util.Locale

class SettingsActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    data class VoiceInfo(
        val name: String,
        val gender: String,
        val languageCode: String,
        val country: String,
        val displayName: String
    )

    private val tag = "SettingsActivity"
    private val prefsName = "prefs"
    private val keyPremium = "premium_unlocked"
    private val keyTtsVoice = "tts_selected_voice"
    private val keyStrokeColor = "stroke_color"
    private val keyTtsRate = "tts_rate"
    private val keyTtsMethod = "tts_method"
    private val keyProcessedTokens = "processed_purchase_tokens"
    private val initialQuota = 70000
    private val skuIcyTtsPremium = "icypaid"
    private val sampleText = "Hello, this is a voice sample."

    private lateinit var prefs: SharedPreferences
    private lateinit var billingClient: BillingClient
    private lateinit var tts: TextToSpeech
    private lateinit var firebaseAuth: FirebaseAuth
    private lateinit var firestore: FirebaseFirestore

    private var samplePlayer: MediaPlayer? = null
    private var pendingPurchaseSku: String? = null
    private var cancelToastShown: Boolean = false
    var isPremium: Boolean = false
        private set
    private var isTtsReady: Boolean = false
    private var voicesList: List<Voice> = emptyList()
    private val httpClient = OkHttpClient()
    private val inFlightTokens: MutableSet<String> = Collections.synchronizedSet(HashSet())

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        handlePurchasesUpdated(billingResult, purchases)
    }

    private val billingStateListener = object : BillingClientStateListener {
        override fun onBillingSetupFinished(billingResult: BillingResult) {
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                Log.d(tag, "BillingClient 9.2.1 connected")
                reconcileActivePlayPurchases(showUserFeedback = false)
            } else {
                Log.e(tag, "Billing setup failed: ${billingResult.debugMessage}")
            }
        }

        override fun onBillingServiceDisconnected() {
            Log.w(tag, "Billing service disconnected")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.parseColor("#333333")),
            navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#424242"))
        )
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val settingsRoot: View = findViewById(R.id.settings_root)
        val toolbar: MaterialToolbar = findViewById(R.id.toolbar)
        val settingsContainer: View = findViewById(R.id.settings_container)

        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        ViewCompat.setOnApplyWindowInsetsListener(settingsRoot) { _, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            toolbar.setPadding(insets.left, insets.top, insets.right, 0)
            toolbar.layoutParams.height =
                resources.getDimensionPixelSize(R.dimen.default_actionbar_height) + insets.top
            settingsContainer.setPadding(insets.left, 0, insets.right, insets.bottom)
            WindowInsetsCompat.CONSUMED
        }

        firebaseAuth = FirebaseAuth.getInstance()
        firestore = FirebaseFirestore.getInstance()

        prefs = getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        isPremium = prefs.getBoolean(keyPremium, false)

        findViewById<TextView>(R.id.tv_quota).visibility = View.GONE

        billingClient = BillingClient.newBuilder(this)
            .setListener(purchasesUpdatedListener)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .build()
            )
            .enableAutoServiceReconnection()
            .build()
        billingClient.startConnection(billingStateListener)

        tts = TextToSpeech(this, this)

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.settings_container, SettingsFragment())
                .commit()
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    override fun onResume() {
        super.onResume()
        isPremium = prefs.getBoolean(keyPremium, false)
        val tvQuota = findViewById<TextView>(R.id.tv_quota)
        if (!isPremium) {
            tvQuota.visibility = View.GONE
        } else {
            val remaining = prefs.getInt("cached_remaining_quota", initialQuota)
            tvQuota.text = getString(R.string.menu_chars_remaining, remaining)
            tvQuota.visibility = View.VISIBLE
        }
        if (::billingClient.isInitialized && billingClient.isReady) {
            reconcileActivePlayPurchases(showUserFeedback = false)
        }
    }

    override fun onStop() {
        super.onStop()
        samplePlayer?.let { player ->
            try {
                if (player.isPlaying) player.stop()
            } catch (_: Exception) {
            }
            player.release()
        }
        samplePlayer = null
    }

    override fun onDestroy() {
        if (::billingClient.isInitialized) {
            billingClient.endConnection()
        }
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        super.onDestroy()
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            Log.e(tag, "TTS init error: status=$status")
            Toast.makeText(this, getString(R.string.msg_tts_unavailable), Toast.LENGTH_LONG).show()
            return
        }
        tts.language = Locale.getDefault()
        isTtsReady = true
    }

    fun showPremiumInfoDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_premium_info, null)
        val dialog = AlertDialog.Builder(this)
            .setView(view)
            .create()
        view.findViewById<Button>(R.id.btn_buy_premium).setOnClickListener {
            startPremiumPurchase()
            dialog.dismiss()
        }
        dialog.show()
    }

    private fun startPremiumPurchase() {
        if (pendingPurchaseSku != null) return
        pendingPurchaseSku = skuIcyTtsPremium
        cancelToastShown = false

        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(skuIcyTtsPremium)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        )
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        billingClient.queryProductDetailsAsync(params) { result, productDetailsResult ->
            val productDetailsList = productDetailsResult.productDetailsList
            if (result.responseCode != BillingClient.BillingResponseCode.OK || productDetailsList.isEmpty()) {
                Log.e(
                    tag,
                    "Error fetching product details: code=${result.responseCode}, " +
                        "debug=${result.debugMessage}, unfetched=${productDetailsResult.unfetchedProductList}"
                )
                runOnUiThread {
                    Toast.makeText(
                        this,
                        getString(R.string.msg_purchase_error, result.debugMessage.ifBlank { "Unavailable" }),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                pendingPurchaseSku = null
                return@queryProductDetailsAsync
            }

            val productDetails = productDetailsList.first()
            val productDetailsParamsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(productDetails)

            // Set offerToken only when multi-offer metadata provides a non-empty value
            val offerToken = productDetails.oneTimePurchaseOfferDetailsList
                ?.firstOrNull()
                ?.offerToken
                ?.takeIf { it.isNotEmpty() }
            if (offerToken != null) {
                productDetailsParamsBuilder.setOfferToken(offerToken)
            }

            val flowParamsBuilder = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(productDetailsParamsBuilder.build()))

            firebaseAuth.currentUser?.uid?.let { uid ->
                flowParamsBuilder.setObfuscatedAccountId(sha256Hex(uid))
            }

            val flowParams = flowParamsBuilder.build()
            runOnUiThread {
                val launchResult = billingClient.launchBillingFlow(this, flowParams)
                if (launchResult.responseCode != BillingClient.BillingResponseCode.OK) {
                    pendingPurchaseSku = null
                    Toast.makeText(
                        this,
                        getString(R.string.msg_purchase_error, launchResult.debugMessage),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun handlePurchasesUpdated(billingResult: BillingResult, purchases: List<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                purchases
                    ?.filter { it.products.contains(skuIcyTtsPremium) }
                    ?.forEach { purchase ->
                        when (purchase.purchaseState) {
                            Purchase.PurchaseState.PURCHASED -> {
                                grantAndConsumePurchase(purchase, showActivatedToast = true)
                            }
                            Purchase.PurchaseState.PENDING -> {
                                runOnUiThread {
                                    Toast.makeText(
                                        this,
                                        getString(R.string.msg_purchase_pending),
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            }
                            else -> Unit
                        }
                    }
                pendingPurchaseSku = null
                cancelToastShown = false
            }

            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                pendingPurchaseSku = null
                cancelToastShown = false
                reconcileActivePlayPurchases(showUserFeedback = true)
            }

            BillingClient.BillingResponseCode.USER_CANCELED -> {
                if (pendingPurchaseSku != null) {
                    if (!cancelToastShown) {
                        Toast.makeText(this, getString(R.string.msg_purchase_canceled), Toast.LENGTH_SHORT).show()
                    }
                    pendingPurchaseSku = null
                    cancelToastShown = false
                }
            }

            BillingClient.BillingResponseCode.DEVELOPER_ERROR -> {
                Log.e(tag, "Developer error in purchase flow: ${billingResult.debugMessage}")
                Toast.makeText(
                    this,
                    getString(R.string.msg_billing_developer_error, billingResult.debugMessage),
                    Toast.LENGTH_LONG
                ).show()
                pendingPurchaseSku = null
                cancelToastShown = false
            }

            else -> {
                Log.e(tag, "Purchase failed: ${billingResult.debugMessage}")
                Toast.makeText(
                    this,
                    getString(R.string.msg_purchase_error, billingResult.debugMessage),
                    Toast.LENGTH_LONG
                ).show()
                pendingPurchaseSku = null
                cancelToastShown = false
            }
        }
    }

    /**
     * Persists the purchased character pack idempotently in Firestore and SharedPreferences
     * before consuming the purchase token.
     */
    private fun grantAndConsumePurchase(purchase: Purchase, showActivatedToast: Boolean) {
        val token = purchase.purchaseToken
        if (!inFlightTokens.add(token)) return

        val alreadyProcessedLocally =
            prefs.getStringSet(keyProcessedTokens, emptySet())?.contains(token) == true

        lifecycleScope.launch {
            try {
                if (!alreadyProcessedLocally) {
                    val quantity = purchase.quantity.coerceAtLeast(1)
                    val addedChars = initialQuota * quantity
                    val uid = firebaseAuth.currentUser?.uid
                    var finalQuota: Int? = null

                    if (uid != null) {
                        val docRef = firestore.collection("users").document(uid)
                        finalQuota = runCatching {
                            firestore.runTransaction { tx ->
                                val snap = tx.get(docRef)
                                @Suppress("UNCHECKED_CAST")
                                val remoteTokens =
                                    (snap.get("processedTokens") as? List<String>).orEmpty()
                                val currentRemoteQuota =
                                    snap.getLong("remainingQuota")?.toInt()
                                        ?: prefs.getInt("cached_remaining_quota", initialQuota)
                                val newQuota = if (remoteTokens.contains(token)) {
                                    currentRemoteQuota
                                } else {
                                    currentRemoteQuota + addedChars
                                }
                                tx.set(
                                    docRef,
                                    mapOf(
                                        "premiumUnlocked" to true,
                                        "remainingQuota" to newQuota,
                                        "processedTokens" to FieldValue.arrayUnion(token),
                                        "updatedAt" to FieldValue.serverTimestamp()
                                    ),
                                    SetOptions.merge()
                                )
                                newQuota
                            }.await()
                        }.onFailure { err ->
                            Log.e(tag, "Firestore purchase sync error; applying local fallback", err)
                        }.getOrNull()
                    }

                    val updatedLocalQuota = finalQuota
                        ?: (prefs.getInt("cached_remaining_quota", 0) + addedChars)
                    val updatedSet = HashSet(prefs.getStringSet(keyProcessedTokens, emptySet()).orEmpty())
                    updatedSet.add(token)

                    prefs.edit()
                        .putInt("cached_remaining_quota", updatedLocalQuota)
                        .putBoolean(keyPremium, true)
                        .putBoolean("pending_firestore_premium_sync", finalQuota == null)
                        .putStringSet(keyProcessedTokens, updatedSet)
                        .apply()

                    isPremium = true

                    withContext(Dispatchers.Main) {
                        updateQuotaDisplay()
                        (supportFragmentManager.findFragmentById(R.id.settings_container) as? SettingsFragment)
                            ?.updatePremiumPreferencesVisibility(true)
                        if (showActivatedToast) {
                            Toast.makeText(
                                this@SettingsActivity,
                                getString(R.string.msg_premium_activated),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }

                val consumeParams = ConsumeParams.newBuilder()
                    .setPurchaseToken(token)
                    .build()
                billingClient.consumeAsync(consumeParams) { result, _ ->
                    inFlightTokens.remove(token)
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        Log.d(tag, "Token consumed, ready for another purchase")
                    } else {
                        Log.e(tag, "Error consuming token: ${result.debugMessage}")
                    }
                }
            } catch (e: Exception) {
                inFlightTokens.remove(token)
                Log.e(tag, "Unexpected error granting purchase", e)
            }
        }
    }

    private fun reconcileActivePlayPurchases(showUserFeedback: Boolean) {
        val queryParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        billingClient.queryPurchasesAsync(queryParams) { result, purchasesList ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                Log.e(tag, "queryPurchasesAsync error: ${result.debugMessage}")
                return@queryPurchasesAsync
            }
            val matching = purchasesList.filter {
                it.products.contains(skuIcyTtsPremium) &&
                    it.purchaseState == Purchase.PurchaseState.PURCHASED
            }
            matching.forEach { purchase ->
                grantAndConsumePurchase(purchase, showActivatedToast = showUserFeedback)
            }
        }
    }

    /**
     * Reconciles unconsumed Play Store purchases and syncs entitlement state from Firestore.
     */
    fun restorePurchases() {
        Toast.makeText(this, getString(R.string.msg_checking_purchases), Toast.LENGTH_SHORT).show()

        val queryParams = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()

        billingClient.queryPurchasesAsync(queryParams) { result, purchasesList ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                Log.e(tag, "Play Billing queryPurchasesAsync failed: ${result.debugMessage}")
            }

            val activePurchases = purchasesList.filter {
                it.products.contains(skuIcyTtsPremium) &&
                    it.purchaseState == Purchase.PurchaseState.PURCHASED
            }

            if (activePurchases.isNotEmpty()) {
                activePurchases.forEach { purchase ->
                    grantAndConsumePurchase(purchase, showActivatedToast = false)
                }
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.msg_restore_success), Toast.LENGTH_SHORT).show()
                }
                return@queryPurchasesAsync
            }

            val uid = firebaseAuth.currentUser?.uid
            if (uid == null) {
                runOnUiThread {
                    Toast.makeText(this, getString(R.string.msg_not_signed_in), Toast.LENGTH_SHORT).show()
                }
                return@queryPurchasesAsync
            }

            firestore.collection("users").document(uid).get()
                .addOnSuccessListener { snapshot ->
                    val cloudPremium = snapshot.getBoolean("premiumUnlocked") == true
                    val cloudQuota = snapshot.getLong("remainingQuota")?.toInt()
                    if (cloudPremium) {
                        val restoredQuota = cloudQuota ?: prefs.getInt("cached_remaining_quota", initialQuota)
                        prefs.edit()
                            .putBoolean(keyPremium, true)
                            .putInt("cached_remaining_quota", restoredQuota)
                            .apply()
                        isPremium = true
                        updateQuotaDisplay()
                        (supportFragmentManager.findFragmentById(R.id.settings_container) as? SettingsFragment)
                            ?.updatePremiumPreferencesVisibility(true)
                        Toast.makeText(this, getString(R.string.msg_restore_success), Toast.LENGTH_SHORT).show()
                    } else if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                        Toast.makeText(this, getString(R.string.msg_restore_failed), Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(this, getString(R.string.msg_restore_none), Toast.LENGTH_SHORT).show()
                    }
                }
                .addOnFailureListener { e ->
                    Log.e(tag, "Firestore restore check failed", e)
                    Toast.makeText(this, getString(R.string.msg_restore_failed), Toast.LENGTH_LONG).show()
                }
        }
    }

    fun updateQuotaDisplay() {
        val tvQuota = findViewById<TextView>(R.id.tv_quota)
        val remaining = prefs.getInt("cached_remaining_quota", 0)
        tvQuota.text = getString(R.string.menu_chars_remaining, remaining)
        tvQuota.visibility = View.VISIBLE
    }

    fun handleStandardVoiceSettings() {
        if (!isTtsReady) {
            Toast.makeText(this, getString(R.string.msg_tts_not_ready), Toast.LENGTH_SHORT).show()
            return
        }
        val availableVoices = tts.voices?.toList().orEmpty()
        voicesList = availableVoices
        if (availableVoices.isEmpty()) {
            Toast.makeText(this, getString(R.string.msg_no_voices_installed), Toast.LENGTH_LONG).show()
            return
        }

        val labels = ArrayList<String>(availableVoices.size)
        for (voice in availableVoices) {
            val locale = voice.locale
            val lang = locale.getDisplayLanguage(locale).replaceFirstChar {
                if (it.isLowerCase()) it.titlecase(locale) else it.toString()
            }
            val country = locale.getDisplayCountry(locale)
            val countrySuffix = if (country.isNotEmpty()) " ($country)" else ""
            val quality = when {
                voice.quality >= Voice.QUALITY_HIGH -> "High quality"
                voice.quality >= Voice.QUALITY_NORMAL -> "Normal quality"
                else -> "Low quality"
            }
            labels.add("$lang$countrySuffix – $quality")
        }

        val currentVoiceName = prefs.getString(keyTtsVoice, getString(R.string.voice_default))
        var selectedIndex = availableVoices.indexOfFirst { it.name == currentVoiceName }
            .takeIf { it >= 0 } ?: 0

        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.title_select_voice))
            .setSingleChoiceItems(labels.toTypedArray(), selectedIndex) { _, which ->
                selectedIndex = which
                availableVoices.getOrNull(which)?.let { voice ->
                    tts.setPitch(1.0f)
                    tts.setSpeechRate(1.0f)
                    tts.voice = voice
                    tts.stop()
                    tts.speak(sampleText, TextToSpeech.QUEUE_FLUSH, null, "preview")
                }
            }
            .setPositiveButton(getString(R.string.button_save)) { dlg, _ ->
                val chosen = voicesList[selectedIndex]
                prefs.edit()
                    .putString(keyTtsVoice, chosen.name)
                    .putString(keyTtsMethod, "STANDARD")
                    .apply()
                Toast.makeText(
                    this,
                    getString(R.string.msg_voice_saved, labels[selectedIndex]),
                    Toast.LENGTH_SHORT
                ).show()
                dlg.dismiss()
            }
            .setNegativeButton(getString(R.string.button_cancel), null)
            .create()

        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(Color.parseColor("#424242"))
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(Color.parseColor("#424242"))
    }

    @SuppressLint("ClickableViewAccessibility")
    fun handleChangeStrokeColor() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_color_picker, null)
        val previewView: View = dialogView.findViewById(R.id.color_preview)
        val picker: ColorPickerView = dialogView.findViewById(R.id.color_picker_view)
        val seekBar: SeekBar = dialogView.findViewById(R.id.seekbar_hue)
        seekBar.max = 359

        val savedColor = prefs.getInt(keyStrokeColor, Color.BLACK)
        val hsv = FloatArray(3)
        Color.colorToHSV(savedColor, hsv)
        picker.setHue(hsv[0])
        seekBar.progress = hsv[0].toInt()
        picker.selectedColor = savedColor
        previewView.setBackgroundColor(savedColor)

        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, progress: Int, fromUser: Boolean) {
                val hue = progress.toFloat()
                picker.setHue(hue)
                val currentHsv = floatArrayOf(hue, 0f, 0f)
                Color.colorToHSV(picker.selectedColor, currentHsv)
                currentHsv[0] = hue
                val updatedColor = Color.HSVToColor(currentHsv)
                picker.selectedColor = updatedColor
                previewView.setBackgroundColor(updatedColor)
            }

            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })

        picker.setOnTouchListener { _, event ->
            picker.onTouchEvent(event)
            previewView.setBackgroundColor(picker.selectedColor)
            true
        }

        val customTitle = TextView(this).apply {
            text = getString(R.string.title_select_color)
            setPadding(32, 40, 32, 40)
            setBackgroundColor(Color.parseColor("#424242"))
            setTextColor(Color.WHITE)
            textSize = 20f
        }

        val dialog = AlertDialog.Builder(this)
            .setCustomTitle(customTitle)
            .setView(dialogView)
            .setPositiveButton(getString(R.string.button_save)) { _, _ ->
                prefs.edit().putInt(keyStrokeColor, picker.selectedColor).apply()
                Toast.makeText(this, getString(R.string.msg_color_saved), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(getString(R.string.button_cancel), null)
            .create()

        dialog.show()
        (dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.parent as? View)
            ?.setBackgroundColor(Color.parseColor("#424242"))
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(Color.WHITE)
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(Color.WHITE)
    }

    fun handleSpeechRateSettings() {
        val rates = arrayOf(
            getString(R.string.rate_05),
            getString(R.string.rate_10),
            getString(R.string.rate_15),
            getString(R.string.rate_20)
        )
        val currentRate = prefs.getFloat(keyTtsRate, 1.0f)
        var selectedIndex = when (currentRate) {
            0.5f -> 0
            1.5f -> 2
            2.0f -> 3
            else -> 1
        }

        val customTitle = TextView(this).apply {
            text = getString(R.string.title_speech_rate)
            setPadding(32, 40, 32, 40)
            setBackgroundColor(Color.WHITE)
            setTextColor(Color.BLACK)
            textSize = 20f
        }

        val dialog = AlertDialog.Builder(this)
            .setCustomTitle(customTitle)
            .setSingleChoiceItems(rates, selectedIndex) { _, which ->
                selectedIndex = which
            }
            .setPositiveButton(getString(R.string.button_save)) { _, _ ->
                val newRate = when (selectedIndex) {
                    0 -> 0.5f
                    2 -> 1.5f
                    3 -> 2.0f
                    else -> 1.0f
                }
                prefs.edit().putFloat(keyTtsRate, newRate).apply()
                Toast.makeText(
                    this,
                    getString(R.string.msg_rate_saved, rates[selectedIndex]),
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNegativeButton(getString(R.string.button_cancel), null)
            .create()

        dialog.show()
        (dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.parent as? View)
            ?.setBackgroundColor(Color.WHITE)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setTextColor(Color.parseColor("#424242"))
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setTextColor(Color.parseColor("#424242"))
    }

    fun handlePremiumVoiceSettings() {
        if (!isPremium) {
            Toast.makeText(this, getString(R.string.msg_premium_required), Toast.LENGTH_SHORT).show()
            return
        }

        val dialogCtx = ContextThemeWrapper(this, R.style.Dialog_PremiumVoice_Light)
        val dialogView = LayoutInflater.from(dialogCtx).inflate(R.layout.dialog_premium_voices, null)
        val spinnerGender: Spinner = dialogView.findViewById(R.id.spinner_gender)
        val spinnerLanguage: Spinner = dialogView.findViewById(R.id.spinner_language)
        val listViewVoices: ListView = dialogView.findViewById(R.id.listview_chirp)

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val url = "https://texttospeech.googleapis.com/v1/voices?key=${BuildConfig.GOOGLE_TTS_API_KEY}"
                val request = Request.Builder().url(url).get().build()
                val bodyStr = httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("HTTP ${response.code}")
                    }
                    response.body?.string().orEmpty()
                }

                val jsonArray = JSONObject(bodyStr).optJSONArray("voices")
                val parsedVoices = ArrayList<VoiceInfo>()
                val seenLabels = HashSet<String>()

                if (jsonArray != null) {
                    for (i in 0 until jsonArray.length()) {
                        val item = jsonArray.getJSONObject(i)
                        val name = item.optString("name", "")
                        if (!name.contains("Chirp3")) continue

                        val gender = item.optString("ssmlGender", "NEUTRAL")
                        val langCodes = item.optJSONArray("languageCodes")
                        val fullTag = langCodes?.optString(0).orEmpty()
                        if (fullTag.isEmpty()) continue

                        val locale = Locale.forLanguageTag(fullTag)
                        val languageCode = locale.language
                        val country = locale.getDisplayCountry(locale).ifEmpty { fullTag }
                        val displayName = name.substringAfterLast("-")
                        val label = "$country–$displayName"

                        if (seenLabels.add(label)) {
                            parsedVoices.add(
                                VoiceInfo(
                                    name = name,
                                    gender = gender,
                                    languageCode = languageCode,
                                    country = country,
                                    displayName = displayName
                                )
                            )
                        }
                    }
                }

                val genders = listOf("Gender", "Male", "Female")
                val languages = buildList {
                    add("Language")
                    parsedVoices
                        .map { info ->
                            val loc = Locale.forLanguageTag(info.languageCode)
                            loc.getDisplayLanguage(loc).replaceFirstChar { ch ->
                                if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
                            }
                        }
                        .distinct()
                        .sorted()
                        .forEach { add(it) }
                }

                withContext(Dispatchers.Main) {
                    if (isFinishing || isDestroyed) return@withContext

                    val genderAdapter = ArrayAdapter(
                        dialogCtx,
                        android.R.layout.simple_spinner_item,
                        genders
                    ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
                    spinnerGender.adapter = genderAdapter

                    val langAdapter = ArrayAdapter(
                        dialogCtx,
                        android.R.layout.simple_spinner_item,
                        languages
                    ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
                    spinnerLanguage.adapter = langAdapter

                    fun refreshVoiceList() {
                        val selGender = spinnerGender.selectedItem as? String ?: "Gender"
                        val selLang = spinnerLanguage.selectedItem as? String ?: "Language"
                        val filtered = parsedVoices.filter { v ->
                            val genderOk = selGender == "Gender" ||
                                v.gender == selGender.uppercase(Locale.ROOT)
                            val loc = Locale.forLanguageTag(v.languageCode)
                            val vLang = loc.getDisplayLanguage(loc)
                                .replaceFirstChar { ch ->
                                    if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
                                }
                            val langOk = selLang == "Language" || vLang == selLang
                            genderOk && langOk
                        }
                        val displayItems = filtered.map { "${it.country}–${it.displayName}" }
                        listViewVoices.adapter = ArrayAdapter(
                            dialogCtx,
                            android.R.layout.simple_list_item_single_choice,
                            displayItems
                        )
                    }

                    val itemSelectedListener = object : AdapterView.OnItemSelectedListener {
                        override fun onItemSelected(
                            parent: AdapterView<*>,
                            view: View?,
                            position: Int,
                            id: Long
                        ) {
                            refreshVoiceList()
                        }

                        override fun onNothingSelected(parent: AdapterView<*>) {}
                    }
                    spinnerGender.onItemSelectedListener = itemSelectedListener
                    spinnerLanguage.onItemSelectedListener = itemSelectedListener
                    listViewVoices.choiceMode = ListView.CHOICE_MODE_SINGLE

                    AlertDialog.Builder(dialogCtx)
                        .setTitle(getString(R.string.menu_premium_voice_settings))
                        .setView(dialogView)
                        .setPositiveButton(getString(R.string.button_save)) { dlg, _ ->
                            val pos = listViewVoices.checkedItemPosition
                            if (pos >= 0) {
                                val selectedLabel = listViewVoices.adapter.getItem(pos) as String
                                val match = parsedVoices.firstOrNull {
                                    "${it.country}–${it.displayName}" == selectedLabel
                                }
                                if (match != null) {
                                    prefs.edit()
                                        .putString(keyTtsVoice, match.name)
                                        .putString(keyTtsMethod, "PREMIUM")
                                        .apply()
                                    Toast.makeText(
                                        this@SettingsActivity,
                                        getString(R.string.msg_voice_saved, selectedLabel),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            dlg.dismiss()
                        }
                        .setNegativeButton(getString(R.string.button_cancel), null)
                        .create()
                        .show()

                    spinnerGender.setSelection(0)
                    spinnerLanguage.setSelection(0)
                    refreshVoiceList()
                }
            } catch (e: Exception) {
                Log.e(tag, "Failed loading cloud voices", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        this@SettingsActivity,
                        getString(R.string.msg_load_voices_error),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    fun handlePremiumVoiceSamples() {
        val samples = resources.getStringArray(R.array.premium_voice_samples)
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.menu_premium_voice_samples))
            .setItems(samples) { _, which ->
                val rawRes = when (which) {
                    0 -> R.raw.sample1
                    1 -> R.raw.sample2
                    2 -> R.raw.sample3
                    3 -> R.raw.sample4
                    4 -> R.raw.sample5
                    else -> null
                }
                if (rawRes != null) {
                    samplePlayer?.release()
                    val mp = MediaPlayer.create(this, rawRes)
                    if (mp == null) {
                        Toast.makeText(this, getString(R.string.msg_sample_playback_error), Toast.LENGTH_SHORT).show()
                        return@setItems
                    }
                    mp.setOnCompletionListener { player ->
                        player.release()
                        samplePlayer = null
                    }
                    mp.setOnErrorListener { player, _, _ ->
                        player.release()
                        samplePlayer = null
                        Toast.makeText(this, getString(R.string.msg_sample_playback_error), Toast.LENGTH_SHORT).show()
                        true
                    }
                    mp.start()
                    samplePlayer = mp
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .show()
    }

    fun openAbout() {
        startActivity(Intent(this, AboutActivity::class.java))
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
