package com.qayd.android.core.cloud

/**
 * Replace these two public values with your Supabase project's Project URL & anon public key.
 * NEVER place SUPABASE_SERVICE_ROLE_KEY, RECOVERY_ENC_KEY, or FCM_SERVICE_ACCOUNT_JSON in Android!
 */
object SupabaseConfig {
    const val SUPABASE_URL = "https://iudbirarabbqpyrlptbx.supabase.co"
    const val SUPABASE_ANON_KEY = "sb_publishable_gVnYkYrirXbi1eoOJPU_Yw_Cw9hfHov"
    const val SUPABASE_HOST = "iudbirarabbqpyrlptbx.supabase.co"
    const val AUTH_REDIRECT_URL = "qayd://auth/confirm"

    fun isConfigured(): Boolean =
        SUPABASE_URL.startsWith("https://") &&
            !SUPABASE_URL.contains("YOUR_PROJECT_REF") &&
            SUPABASE_ANON_KEY.isNotBlank() &&
            !SUPABASE_ANON_KEY.contains("YOUR_SUPABASE_ANON_KEY")

    fun isProtectedCloudHost(normalizedHost: String): Boolean {
        if (normalizedHost.isBlank()) return false
        if (normalizedHost == "supabase.co" || normalizedHost.endsWith(".supabase.co")) return true
        return !SUPABASE_HOST.contains("YOUR_PROJECT_REF") && normalizedHost == SUPABASE_HOST.lowercase()
    }
}
