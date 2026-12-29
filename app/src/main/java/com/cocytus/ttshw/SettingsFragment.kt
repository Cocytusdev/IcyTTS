package com.cocytus.ttshw

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat

class SettingsFragment : PreferenceFragmentCompat() {

    private val prefs: SharedPreferences by lazy {
        requireContext().getSharedPreferences("prefs", Context.MODE_PRIVATE)
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceManager.sharedPreferencesName = "prefs"
        setPreferencesFromResource(R.xml.root_preferences, rootKey)

        updatePremiumPreferencesVisibility(prefs.getBoolean("premium_unlocked", false))

        findPreference<Preference>("pref_premium")?.setOnPreferenceClickListener {
            (activity as? SettingsActivity)?.showPremiumInfoDialog()
            true
        }

        findPreference<Preference>("pref_voice")?.setOnPreferenceClickListener {
            (activity as? SettingsActivity)?.handleStandardVoiceSettings()
            true
        }

        findPreference<SwitchPreferenceCompat>("pref_use_premium")?.setOnPreferenceChangeListener { _, newValue ->
            val usePremium = newValue as? Boolean ?: false
            prefs.edit()
                .putString("tts_method", if (usePremium) "PREMIUM" else "STANDARD")
                .apply()
            true
        }

        findPreference<Preference>("pref_color")?.setOnPreferenceClickListener {
            (activity as? SettingsActivity)?.handleChangeStrokeColor()
            true
        }

        findPreference<Preference>("pref_rate")?.setOnPreferenceClickListener {
            (activity as? SettingsActivity)?.handleSpeechRateSettings()
            true
        }

        findPreference<Preference>("pref_premium_voice_settings")?.setOnPreferenceClickListener {
            (activity as? SettingsActivity)?.handlePremiumVoiceSettings()
            true
        }

        findPreference<Preference>("pref_voice_samples")?.setOnPreferenceClickListener {
            (activity as? SettingsActivity)?.handlePremiumVoiceSamples()
            true
        }

        findPreference<Preference>("pref_restore")?.setOnPreferenceClickListener {
            (activity as? SettingsActivity)?.restorePurchases()
            true
        }

        findPreference<Preference>("pref_about")?.setOnPreferenceClickListener {
            (activity as? SettingsActivity)?.openAbout()
            true
        }
    }

    fun updatePremiumPreferencesVisibility(isPremium: Boolean) {
        findPreference<Preference>("pref_premium_voice_settings")?.isVisible = isPremium
        findPreference<Preference>("pref_voice_samples")?.isVisible = true
        findPreference<Preference>("pref_use_premium")?.isVisible = isPremium
    }
}
