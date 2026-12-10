package com.pulsefit.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UserProfile(
    val name: String = "",
    val stepGoal: Int = 8_000,
    val calorieGoal: Int = 400,
    val activeMinutesGoal: Int = 30,
    val lastName: String = "",
    /** ISO date (yyyy-MM-dd), or blank. */
    val birthDate: String = "",
    /** "Male", "Female" or blank. */
    val sex: String = "",
    val heightCm: Int? = null,
    val weightKg: Int? = null,
) {
    val age: Int? get() = runCatching { java.time.Period.between(java.time.LocalDate.parse(birthDate), java.time.LocalDate.now()).years }.getOrNull()
    val fullName: String get() = listOf(name.trim(), lastName.trim()).filter { it.isNotEmpty() }.joinToString(" ")
}

/** Small persisted user profile (name + daily goals). */
object UserPrefs {
    private lateinit var prefs: SharedPreferences
    private val _profile = MutableStateFlow(UserProfile())
    val profile: StateFlow<UserProfile> = _profile.asStateFlow()

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences("profile", Context.MODE_PRIVATE)
        _profile.value = UserProfile(
            name = prefs.getString("name", "") ?: "",
            stepGoal = prefs.getInt("step_goal", 8_000),
            calorieGoal = prefs.getInt("kcal_goal", 400),
            activeMinutesGoal = prefs.getInt("active_goal", 30),
            lastName = prefs.getString("last_name", "") ?: "",
            birthDate = prefs.getString("birth_date", "") ?: "",
            sex = prefs.getString("sex", "") ?: "",
            heightCm = prefs.getInt("height_cm", 0).takeIf { it > 0 },
            weightKg = prefs.getInt("weight_kg", 0).takeIf { it > 0 },
        )
    }

    fun update(profile: UserProfile) {
        _profile.value = profile
        prefs.edit()
            .putString("name", profile.name.trim())
            .putInt("step_goal", profile.stepGoal)
            .putInt("kcal_goal", profile.calorieGoal)
            .putInt("active_goal", profile.activeMinutesGoal)
            .putString("last_name", profile.lastName.trim())
            .putString("birth_date", profile.birthDate)
            .putString("sex", profile.sex)
            .putInt("height_cm", profile.heightCm ?: 0)
            .putInt("weight_kg", profile.weightKg ?: 0)
            .apply()
    }
}
