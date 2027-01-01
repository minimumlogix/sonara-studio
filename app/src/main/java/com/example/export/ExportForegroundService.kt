package com.example.export

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.ProjectCodec
import com.example.data.SonoraDatabase
import com.example.data.SonoraRepository
import com.example.model.AspectRatioPreset
import com.example.model.ExportJob
import com.example.model.ExportJobStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class ExportForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val isProcessingQueue = AtomicBoolean(false)

    @Volatile
    private var currentJobId: String? = null

    @Volatile
    private var currentRenderJob: Job? = null

    private lateinit var repository: SonoraRepository
    private lateinit var renderer: ExportRenderer

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        val db = SonoraDatabase.getInstance(applicationContext)
        repository = SonoraRepository(applicationContext, db.sonoraDao())
        renderer = ExportRenderer(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel(this)
        val action = intent?.action ?: ACTION_PROCESS_QUEUE

        when (action) {
            ACTION_STOP -> {
                cancelCurrentAndStop()
                return START_NOT_STICKY
            }

            ACTION_CANCEL_JOB -> {
                val jobId = intent?.getStringExtra(EXTRA_JOB_ID)
                if (!jobId.isNullOrBlank()) {
                    handleCancelJob(jobId)
                }
                return START_NOT_STICKY
            }

            ACTION_CANCEL_ALL -> {
                handleCancelAll()
                return START_NOT_STICKY
            }

            ACTION_RETRY_JOB -> {
                val jobId = intent?.getStringExtra(EXTRA_JOB_ID)
                if (!jobId.isNullOrBlank()) {
                    promoteForegroundSafe("Sonora Export Queue", "Retrying export…", 0, null)
                    serviceScope.launch {
                        val existing = repository.getExportJob(jobId)
                        if (existing != null && existing.isFinished) {
                            repository.updateExportJob(
                                existing.copy(
                                    status = ExportJobStatus.QUEUED,
                                    progress = 0f,
                                    statusText = "Waiting in queue",
                                    fpsMeasured = 0f,
                                    speedMultiplier = 0f,
                                    etaSeconds = 0,
                                    errorMessage = null,
                                ),
                            )
                        }
                        kickQueueProcessor()
                    }
                }
                return START_STICKY
            }

            ACTION_PROCESS_QUEUE, ACTION_START -> {
                promoteForegroundSafe("Sonora Export Queue", "Checking queued exports…", 0, null)
                kickQueueProcessor()
                return START_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteForegroundSafe(title: String, subtitle: String, percent: Int, activeJobId: String?) {
        val notif = buildProgressNotification(this, percent, title, subtitle, activeJobId)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(NOTIFICATION_ID, notif)
            }
            serviceRunning.set(true)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to promote export service to foreground; continuing in-service", e)
            serviceRunning.set(false)
            updateNotificationOnly(this, percent, title, subtitle, activeJobId)
        }
    }

    private fun handleCancelJob(jobId: String) {
        if (currentJobId == jobId) {
            currentRenderJob?.cancel(CancellationException("Cancelled by user"))
        } else {
            serviceScope.launch {
                val job = repository.getExportJob(jobId)
                if (job != null && job.status == ExportJobStatus.QUEUED) {
                    repository.updateExportJob(
                        job.copy(
                            status = ExportJobStatus.CANCELLED,
                            statusText = "Cancelled",
                            etaSeconds = 0,
                            fpsMeasured = 0f,
                            speedMultiplier = 0f,
                        ),
                    )
                }
                maybeStopIfIdle()
            }
        }
    }

    private fun handleCancelAll() {
        serviceScope.launch {
            repository.cancelAllQueuedExportJobs()
            currentRenderJob?.cancel(CancellationException("Cancelled all exports"))
            if (currentRenderJob == null || currentRenderJob?.isActive != true) {
                stopServiceGracefully()
            }
        }
    }

    private fun cancelCurrentAndStop() {
        currentRenderJob?.cancel(CancellationException("Service stopped"))
        stopServiceGracefully()
    }

    private fun kickQueueProcessor() {
        if (!isProcessingQueue.compareAndSet(false, true)) return
        serviceScope.launch {
            try {
                // Recover any jobs left RUNNING if the process was killed previously
                repository.recoverInterruptedRunningJobs()
                while (true) {
                    val nextJob = repository.getNextQueuedExportJob() ?: break
                    processSingleJob(nextJob)
                }
            } finally {
                isProcessingQueue.set(false)
                // Re-check in case another job arrived just as we exited the loop
                val remaining = runCatching { repository.countActiveOrQueuedExports() }.getOrDefault(0)
                if (remaining > 0) {
                    kickQueueProcessor()
                } else {
                    stopServiceGracefully()
                }
            }
        }
    }

    private suspend fun processSingleJob(job: ExportJob) {
        currentJobId = job.id
        val project = ProjectCodec.decode(job.projectSnapshotJson)
        val config = ProjectCodec.decodeExportConfig(job.configJson)

        if (project == null || config == null) {
            repository.updateExportJob(
                job.copy(
                    status = ExportJobStatus.FAILED,
                    statusText = "Invalid snapshot",
                    errorMessage = "Could not restore project settings for export",
                ),
            )
            postDoneNotification(
                context = this,
                title = "Export failed: ${job.projectName}",
                subtitle = "Project snapshot could not be loaded",
                isError = true,
            )
            currentJobId = null
            return
        }

        val pendingCount = runCatching { repository.countActiveOrQueuedExports() }.getOrDefault(1)
        val queueSuffix = if (pendingCount > 1) " · ${pendingCount - 1} queued" else ""
        val startingJob = job.copy(
            status = ExportJobStatus.RUNNING,
            progress = 0.01f,
            statusText = "Preparing…",
            errorMessage = null,
        )
        repository.updateExportJob(startingJob)
        updateNotificationOnly(
            context = this,
            percent = 1,
            title = "Exporting ${job.projectName} (${job.ratioLabel})$queueSuffix",
            subtitle = "Preparing encoder…",
            activeJobId = job.id,
        )

        var lastDbWriteWall = 0L
        var lastDbProgress = 0f
        var lastNotifWall = 0L
        var activeState = startingJob
        val isTerminal = AtomicBoolean(false)

        val workerJob = serviceScope.launch {
            try {
                // Ensure the exact single ratio is rendered for per-ratio queue jobs
                val targetRatio = AspectRatioPreset.entries.firstOrNull { it.label == job.ratioLabel }
                val scopedConfig = if (targetRatio != null) {
                    config.copy(ratios = setOf(targetRatio))
                } else config

                val published = renderer.renderProjectWithMedia(
                    project = project,
                    config = scopedConfig,
                    snapshotTimeMs = job.snapshotTimeMs,
                ) { update ->
                    if (isTerminal.get()) return@renderProjectWithMedia
                    val now = System.currentTimeMillis()
                    val statusLabel = when {
                        update.ratioLabel.endsWith("…") -> update.ratioLabel
                        update.fps > 0f -> "${update.fps.toInt()} FPS · ETA ${update.etaSeconds}s"
                        else -> "Rendering ${update.ratioLabel}…"
                    }
                    activeState = activeState.copy(
                        progress = update.progress.coerceIn(0f, 0.99f),
                        statusText = statusLabel,
                        fpsMeasured = update.fps,
                        speedMultiplier = update.speedMultiplier,
                        etaSeconds = update.etaSeconds,
                    )
                    if (now - lastDbWriteWall >= 280L || update.progress - lastDbProgress >= 0.03f) {
                        lastDbWriteWall = now
                        lastDbProgress = update.progress
                        val snapshot = activeState
                        serviceScope.launch {
                            if (!isTerminal.get() && snapshot.progress >= activeState.progress - 0.001f) {
                                repository.updateExportJob(snapshot)
                            }
                        }
                    }
                    if (now - lastNotifWall >= 320L || update.progress >= 0.99f) {
                        lastNotifWall = now
                        val pct = (update.progress * 100).toInt().coerceIn(0, 100)
                        val fpsSnap = update.fps
                        val etaSnap = update.etaSeconds
                        val statusSnap = statusLabel
                        serviceScope.launch {
                            if (isTerminal.get()) return@launch
                            val countNow = runCatching { repository.countActiveOrQueuedExports() }.getOrDefault(1)
                            if (isTerminal.get()) return@launch
                            val qNote = if (countNow > 1) " · ${countNow - 1} queued" else ""
                            updateNotificationOnly(
                                context = this@ExportForegroundService,
                                percent = pct,
                                title = "Exporting ${job.projectName} (${job.ratioLabel})$qNote",
                                subtitle = if (fpsSnap > 0f) {
                                    "$pct% · ${fpsSnap.toInt()} FPS · ETA ${etaSnap}s"
                                } else {
                                    "$pct% · $statusSnap"
                                },
                                activeJobId = job.id,
                            )
                        }
                    }
                }

                isTerminal.set(true)
                val doneJob = activeState.copy(
                    status = ExportJobStatus.COMPLETED,
                    progress = 1f,
                    statusText = "Saved",
                    etaSeconds = 0,
                    outputPath = published.displayPath,
                    outputUri = published.contentUri,
                    errorMessage = null,
                )
                repository.updateExportJob(doneJob)
                postDoneNotification(
                    context = this@ExportForegroundService,
                    title = "Exported ${job.projectName} (${job.ratioLabel})",
                    subtitle = "Tap to view or share in Export Queue",
                    isError = false,
                )
            } catch (_: CancellationException) {
                isTerminal.set(true)
                repository.updateExportJob(
                    activeState.copy(
                        status = ExportJobStatus.CANCELLED,
                        statusText = "Cancelled",
                        etaSeconds = 0,
                        fpsMeasured = 0f,
                        speedMultiplier = 0f,
                    ),
                )
            } catch (e: Exception) {
                isTerminal.set(true)
                Log.e(TAG, "Background export job failed: ${job.id}", e)
                val msg = e.message ?: "Export failed"
                repository.updateExportJob(
                    activeState.copy(
                        status = ExportJobStatus.FAILED,
                        statusText = "Failed",
                        etaSeconds = 0,
                        fpsMeasured = 0f,
                        speedMultiplier = 0f,
                        errorMessage = msg,
                    ),
                )
                postDoneNotification(
                    context = this@ExportForegroundService,
                    title = "Export failed: ${job.projectName}",
                    subtitle = msg,
                    isError = true,
                )
            }
        }
        currentRenderJob = workerJob
        workerJob.join()
        currentRenderJob = null
        currentJobId = null
    }

    private suspend fun maybeStopIfIdle() {
        val remaining = runCatching { repository.countActiveOrQueuedExports() }.getOrDefault(0)
        if (remaining == 0 && !isProcessingQueue.get()) {
            stopServiceGracefully()
        }
    }

    private fun stopServiceGracefully() {
        serviceRunning.set(false)
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching {
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            mgr?.cancel(NOTIFICATION_ID)
        }
        stopSelf()
    }

    override fun onDestroy() {
        serviceRunning.set(false)
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "ExportFgService"
        const val CHANNEL_ID = "sonora_export_channel"
        const val DONE_CHANNEL_ID = "sonora_export_done_channel"
        const val NOTIFICATION_ID = 4102
        const val NOTIFICATION_DONE_ID = 4103

        const val ACTION_START = "com.example.export.START"
        const val ACTION_PROCESS_QUEUE = "com.example.export.PROCESS_QUEUE"
        const val ACTION_CANCEL_JOB = "com.example.export.CANCEL_JOB"
        const val ACTION_CANCEL_ALL = "com.example.export.CANCEL_ALL"
        const val ACTION_RETRY_JOB = "com.example.export.RETRY_JOB"
        const val ACTION_STOP = "com.example.export.STOP"

        const val EXTRA_JOB_ID = "job_id"
        const val EXTRA_OPEN_QUEUE = "open_export_queue"

        private val serviceRunning = AtomicBoolean(false)

        private fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                    val ch = NotificationChannel(
                        CHANNEL_ID,
                        context.getString(R.string.export_channel_name),
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = context.getString(R.string.export_channel_desc)
                    }
                    mgr.createNotificationChannel(ch)
                }
                if (mgr.getNotificationChannel(DONE_CHANNEL_ID) == null) {
                    val doneCh = NotificationChannel(
                        DONE_CHANNEL_ID,
                        "Export Finished",
                        NotificationManager.IMPORTANCE_DEFAULT,
                    ).apply {
                        description = "Notifications when queued exports finish or fail"
                    }
                    mgr.createNotificationChannel(doneCh)
                }
            }
        }

        private fun openQueuePendingIntent(context: Context): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_QUEUE, true)
            }
            return PendingIntent.getActivity(
                context,
                410,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun cancelJobPendingIntent(context: Context, jobId: String): PendingIntent {
            val intent = Intent(context, ExportForegroundService::class.java).apply {
                action = ACTION_CANCEL_JOB
                putExtra(EXTRA_JOB_ID, jobId)
            }
            return PendingIntent.getService(
                context,
                jobId.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun buildProgressNotification(
            context: Context,
            percent: Int,
            title: String,
            subtitle: String,
            activeJobId: String?,
        ) = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_export)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(openQueuePendingIntent(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setProgress(100, percent.coerceIn(0, 100), false)
            .apply {
                if (!activeJobId.isNullOrBlank()) {
                    addAction(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        "Cancel",
                        cancelJobPendingIntent(context, activeJobId),
                    )
                }
            }
            .build()

        private fun updateNotificationOnly(
            context: Context,
            percent: Int,
            title: String,
            subtitle: String,
            activeJobId: String?,
        ) {
            runCatching {
                ensureChannel(context)
                val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                mgr.notify(NOTIFICATION_ID, buildProgressNotification(context, percent, title, subtitle, activeJobId))
            }
        }

        private fun postDoneNotification(
            context: Context,
            title: String,
            subtitle: String,
            isError: Boolean,
        ) {
            runCatching {
                ensureChannel(context)
                val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                val notif = NotificationCompat.Builder(context, DONE_CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_export)
                    .setContentTitle(title)
                    .setContentText(subtitle)
                    .setContentIntent(openQueuePendingIntent(context))
                    .setAutoCancel(true)
                    .setPriority(if (isError) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                    .build()
                mgr.notify(NOTIFICATION_DONE_ID, notif)
            }
        }

        fun enqueueAndStart(context: Context) {
            ensureChannel(context)
            val intent = Intent(context, ExportForegroundService::class.java).apply {
                action = ACTION_PROCESS_QUEUE
            }
            dispatchService(context, intent)
        }

        fun cancelJob(context: Context, jobId: String) {
            val intent = Intent(context, ExportForegroundService::class.java).apply {
                action = ACTION_CANCEL_JOB
                putExtra(EXTRA_JOB_ID, jobId)
            }
            runCatching { context.startService(intent) }
        }

        fun cancelAll(context: Context) {
            val intent = Intent(context, ExportForegroundService::class.java).apply {
                action = ACTION_CANCEL_ALL
            }
            runCatching { context.startService(intent) }
        }

        fun retryJob(context: Context, jobId: String) {
            ensureChannel(context)
            val intent = Intent(context, ExportForegroundService::class.java).apply {
                action = ACTION_RETRY_JOB
                putExtra(EXTRA_JOB_ID, jobId)
            }
            dispatchService(context, intent)
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, ExportForegroundService::class.java))
            }
            runCatching {
                val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                mgr?.cancel(NOTIFICATION_ID)
            }
        }

        private fun dispatchService(context: Context, intent: Intent) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.w(TAG, "startForegroundService failed; attempting startService fallback", e)
                runCatching { context.startService(intent) }
            }
        }
    }
}
