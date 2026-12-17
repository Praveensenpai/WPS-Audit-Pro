package com.neko.wpsaudit

import android.app.Application
import android.content.Context
import com.neko.wpsaudit.data.db.AppDatabase
import com.neko.wpsaudit.data.repo.AuditRepository
import com.neko.wpsaudit.data.repo.BruteForceRepository
import com.neko.wpsaudit.data.settings.SettingsRepository
import com.neko.wpsaudit.reports.ReportExporter
import com.neko.wpsaudit.wps.AuditStateRecorder
import com.neko.wpsaudit.wps.RootShell
import com.neko.wpsaudit.wps.WpsAssets
import com.neko.wpsaudit.wps.WpsAttemptRunner
import com.neko.wpsaudit.wps.WpsEngine

class AppContainer(application: Application) {
    val context: Context = application
    val database: AppDatabase = AppDatabase.build(application)
    val settingsRepository = SettingsRepository(application)
    val rootShell = RootShell()
    val assets = WpsAssets(application)
    val repository = AuditRepository(database, settingsRepository)
    val bruteForceRepository = BruteForceRepository(database)
    val recorder = AuditStateRecorder(database)
    val engine = WpsEngine(context, database, repository, bruteForceRepository, assets, rootShell, recorder)
    val exporter = ReportExporter(application)

    init {
        engine.launchRecovery()
    }
}

class WpsAuditApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
