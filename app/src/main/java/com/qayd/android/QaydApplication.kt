package com.qayd.android

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.qayd.android.core.cloud.PartnerCloudManager
import com.qayd.android.core.model.AppRole
import com.qayd.android.core.security.AccountabilityManager
import com.qayd.android.core.security.BlocklistUpdater
import com.qayd.android.core.security.DeviceAdminPolicyHelper
import com.qayd.android.core.security.SecureConfigStore
import com.qayd.android.service.QaydHealthWorker
import java.util.concurrent.TimeUnit

class QaydApplication : Application() {
    lateinit var configStore: SecureConfigStore
        private set
    lateinit var partnerCloudManager: PartnerCloudManager
        private set
    lateinit var accountabilityManager: AccountabilityManager
        private set
    lateinit var blocklistUpdater: BlocklistUpdater
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        configStore = SecureConfigStore(this)
        partnerCloudManager = PartnerCloudManager(configStore)
        accountabilityManager = AccountabilityManager(this, configStore, partnerCloudManager)
        blocklistUpdater = BlocklistUpdater(this)

        createNotificationChannels()
        if (configStore.get().appRole != AppRole.PARTNER_ONLY) {
            DeviceAdminPolicyHelper.applyMaximumLockIfOwner(this, configStore.get())
        }
        scheduleHealthWorker()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ALERTS,
                    getString(R.string.alert_notif_channel),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
            nm.createNotificationChannel(
                NotificationChannel(
                    com.qayd.android.service.QaydFirebaseMessagingService.CHANNEL_PARTNER_REQUESTS,
                    "طلبات وموافقات شريك الأمان",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }
    }

    private fun scheduleHealthWorker() {
        val req = PeriodicWorkRequestBuilder<QaydHealthWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "qayd_health_worker",
            ExistingPeriodicWorkPolicy.KEEP,
            req
        )
    }

    companion object {
        const val CHANNEL_ALERTS = "qayd_alerts"

        lateinit var instance: QaydApplication
            private set
    }
}
