package com.ledgerline.app.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Process
import com.ledgerline.app.BuildConfig
import com.ledgerline.app.data.local.LedgerlineDatabase
import com.ledgerline.app.data.local.entity.AssetClass
import com.ledgerline.app.data.local.entity.ExecutionType
import com.ledgerline.app.data.local.entity.SetupEntity
import com.ledgerline.app.data.local.entity.TagCategory
import com.ledgerline.app.data.local.entity.TradeDirection
import com.ledgerline.app.data.local.entity.TradeEntity
import com.ledgerline.app.data.local.entity.TradeExecutionEntity
import com.ledgerline.app.data.local.entity.TradeStatus
import com.ledgerline.app.domain.missed.MissedTradeCalculator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigDecimal
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class BackupResult(
    val success: Boolean,
    val message: String,
)

@Serializable
private data class BackupManifest(
    val appVersionName: String,
    val appVersionCode: Int,
    val databaseVersion: Int,
    val createdAt: String,
)

/**
 * Full offline backup/restore plus trades CSV import/export.
 *
 * Backup format (single .zip picked by the user):
 * - `manifest.json`   app/db versions + creation time
 * - `ledgerline.db`   the Room database file (+ `-wal`/`-shm` if present)
 * - `screenshots/`    attached chart images from internal storage
 *
 * Restoring replaces the live database file, so the app process is restarted
 * to let Room reopen cleanly against the restored data.
 */
@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: LedgerlineDatabase,
    private val repository: JournalRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val screenshotsDir: File
        get() = File(context.filesDir, "screenshots")

    private val voiceNotesDir: File
        get() = File(context.filesDir, "voice_notes")

    // ---------------- Full backup (ZIP) ----------------

    suspend fun exportBackup(outputUri: Uri): BackupResult = withContext(Dispatchers.IO) {
        runCatching {
            // Best-effort WAL checkpoint so the .db file alone is consistent.
            runCatching {
                database.query("PRAGMA wal_checkpoint(TRUNCATE)", null)?.close()
            }

            val manifest = BackupManifest(
                appVersionName = BuildConfig.VERSION_NAME,
                appVersionCode = BuildConfig.VERSION_CODE,
                databaseVersion = DATABASE_VERSION,
                createdAt = Instant.now().toString(),
            )

            val output = context.contentResolver.openOutputStream(outputUri)
                ?: return@runCatching BackupResult(false, "Could not open the chosen destination.")
            output.use { raw ->
                ZipOutputStream(raw.buffered()).use { zip ->
                    zip.putNextEntry(ZipEntry("manifest.json"))
                    zip.write(json.encodeToString(manifest).toByteArray(Charsets.UTF_8))
                    zip.closeEntry()

                    val dbFile = databaseFile()
                    if (dbFile.exists()) {
                        zip.putNextEntry(ZipEntry(dbFile.name))
                        FileInputStream(dbFile).use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                    listOf("-wal", "-shm").forEach { suffix ->
                        val sidecar = File(dbFile.parentFile, dbFile.name + suffix)
                        if (sidecar.exists()) {
                            zip.putNextEntry(ZipEntry(sidecar.name))
                            FileInputStream(sidecar).use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                    }
                    screenshotsDir.listFiles()?.forEach { shot ->
                        if (shot.isFile) {
                            zip.putNextEntry(ZipEntry("screenshots/" + shot.name))
                            FileInputStream(shot).use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                    }
                    voiceNotesDir.listFiles()?.forEach { note ->
                        if (note.isFile) {
                            zip.putNextEntry(ZipEntry("voice_notes/" + note.name))
                            FileInputStream(note).use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                    }
                }
            }
            BackupResult(true, "Backup saved. It includes your journal database, screenshots and voice notes.")
        }.getOrElse { BackupResult(false, "Backup failed: ${it.message ?: "unknown error"}") }
    }

    suspend fun importBackup(inputUri: Uri): BackupResult = withContext(Dispatchers.IO) {
        runCatching {
            val restoreDir = File(context.cacheDir, "backup-restore").apply { mkdirs() }
            restoreDir.listFiles()?.forEach { it.deleteRecursively() }

            val input = context.contentResolver.openInputStream(inputUri)
                ?: return@runCatching BackupResult(false, "Could not open the chosen file.")
            var foundDatabase = false
            input.use { raw ->
                ZipInputStream(raw.buffered()).use { zip ->
                    var entry = zip.nextEntry
                    while (entry != null) {
                        val name = entry.name
                        // Guard against path-traversal entries in hostile zips.
                        val safeName = name.replace('\\', '/').substringAfterLast("/")
                        val target = when {
                            name.startsWith("screenshots/") ->
                                File(File(restoreDir, "screenshots"), safeName)
                            name.startsWith("voice_notes/") ->
                                File(File(restoreDir, "voice_notes"), safeName)
                            else -> File(restoreDir, safeName)
                        }
                        if (!entry.isDirectory) {
                            target.parentFile?.mkdirs()
                            FileOutputStream(target).use { out -> zip.copyTo(out) }
                            if (safeName == databaseFile().name) foundDatabase = true
                        }
                        entry = zip.nextEntry
                    }
                }
            }

            if (!foundDatabase) {
                return@runCatching BackupResult(
                    false,
                    "That file is not a Ledgerline backup (database missing). Nothing was changed.",
                )
            }

            val restoredDb = File(restoreDir, databaseFile().name)
            val restoredWal = File(restoreDir, databaseFile().name + "-wal")
            val restoredShm = File(restoreDir, databaseFile().name + "-shm")

            database.close()
            val liveDb = databaseFile()
            restoredDb.copyTo(liveDb, overwrite = true)
            // Remove stale sidecars first so they can't corrupt the restore.
            File(liveDb.parentFile, liveDb.name + "-wal").delete()
            File(liveDb.parentFile, liveDb.name + "-shm").delete()
            if (restoredWal.exists()) restoredWal.copyTo(File(liveDb.parentFile, liveDb.name + "-wal"))
            if (restoredShm.exists()) restoredShm.copyTo(File(liveDb.parentFile, liveDb.name + "-shm"))

            val restoredShots = File(restoreDir, "screenshots")
            screenshotsDir.deleteRecursively()
            if (restoredShots.exists()) {
                restoredShots.copyRecursively(screenshotsDir, overwrite = true)
            }

            val restoredVoiceNotes = File(restoreDir, "voice_notes")
            voiceNotesDir.deleteRecursively()
            if (restoredVoiceNotes.exists()) {
                restoredVoiceNotes.copyRecursively(voiceNotesDir, overwrite = true)
            }

            BackupResult(true, "Backup restored. Restarting Ledgerline…")
        }.getOrElse { BackupResult(false, "Restore failed: ${it.message ?: "unknown error"}") }
    }

    /** Restarts the app process so Room reopens against the restored database. */
    fun restartApp() {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
        if (intent != null) context.startActivity(intent)
        Process.killProcess(Process.myPid())
    }

    private fun databaseFile(): File = context.getDatabasePath(LedgerlineDatabase.DATABASE_NAME)

    // ---------------- Trades CSV ----------------

    suspend fun exportTradesCsv(outputUri: Uri): BackupResult = withContext(Dispatchers.IO) {
        runCatching {
            val trades = repository.observeAllTrades().firstOrNull().orEmpty()
            val rows = mutableListOf(CSV_HEADER)
            trades.forEach { details ->
                val trade = details.trade
                val metrics = details.toMetrics()
                rows.add(
                    listOf(
                        trade.symbol,
                        trade.assetClass.name,
                        trade.direction.name,
                        trade.status.name,
                        trade.timeframe,
                        trade.openTime?.toString().orEmpty(),
                        trade.closeTime?.toString().orEmpty(),
                        trade.plannedEntry?.toPlainString().orEmpty(),
                        trade.initialStop?.toPlainString().orEmpty(),
                        trade.target?.toPlainString().orEmpty(),
                        metrics.totalEntryQty.toPlainString(),
                        metrics.avgEntry?.toPlainString().orEmpty(),
                        metrics.totalExitQty.toPlainString(),
                        metrics.avgExit?.toPlainString().orEmpty(),
                        trade.fees.toPlainString(),
                        trade.contractMultiplier.toPlainString(),
                        trade.conversionRate.toPlainString(),
                        metrics.netPnl.toPlainString(),
                        metrics.rMultiple?.toPlainString().orEmpty(),
                        details.setup?.name.orEmpty(),
                        details.tags.joinToString(";") { "${it.category.name}:${it.name}" },
                        trade.notes,
                        trade.nextTimeLine,
                        trade.reviewedAt?.toString().orEmpty(),
                    ),
                )
            }
            val csv = CsvCodec.format(rows)
            val output = context.contentResolver.openOutputStream(outputUri)
                ?: return@runCatching BackupResult(false, "Could not open the chosen destination.")
            output.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
            BackupResult(true, "Exported ${trades.size} trade(s) to CSV.")
        }.getOrElse { BackupResult(false, "CSV export failed: ${it.message ?: "unknown error"}") }
    }

    /** Separate missed-trades CSV (missed trades live in their own table/file). */
    suspend fun exportMissedTradesCsv(outputUri: Uri): BackupResult = withContext(Dispatchers.IO) {
        runCatching {
            val missedTrades = repository.observeMissedTrades().firstOrNull().orEmpty()
            val setupsById = repository.observeSetups().firstOrNull().orEmpty()
                .associateBy { it.id }
            val rows = mutableListOf(MISSED_CSV_HEADER)
            missedTrades.forEach { missed ->
                val hypotheticalR = MissedTradeCalculator.hypotheticalR(
                    entry = missed.entryPrice,
                    stop = missed.stopPrice,
                    target = missed.targetPrice,
                    outcome = missed.outcome,
                )
                rows.add(
                    listOf(
                        missed.symbol,
                        missed.direction.name,
                        setupsById[missed.setupId]?.name.orEmpty(),
                        missed.reason.name,
                        missed.missedAt.toString(),
                        missed.entryPrice?.toPlainString().orEmpty(),
                        missed.stopPrice?.toPlainString().orEmpty(),
                        missed.targetPrice?.toPlainString().orEmpty(),
                        missed.outcome.name,
                        missed.note,
                        hypotheticalR?.toPlainString().orEmpty(),
                    ),
                )
            }
            val csv = CsvCodec.format(rows)
            val output = context.contentResolver.openOutputStream(outputUri)
                ?: return@runCatching BackupResult(false, "Could not open the chosen destination.")
            output.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
            BackupResult(true, "Exported ${missedTrades.size} missed trade(s) to CSV.")
        }.getOrElse { BackupResult(false, "Missed trades CSV export failed: ${it.message ?: "unknown error"}") }
    }

    suspend fun importTradesCsv(inputUri: Uri): BackupResult = withContext(Dispatchers.IO) {
        runCatching {
            val text = context.contentResolver.openInputStream(inputUri)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?: return@runCatching BackupResult(false, "Could not open the chosen file.")
            val records = CsvCodec.parseWithHeader(text)
            if (records.isEmpty()) {
                return@runCatching BackupResult(false, "No trade rows found in that CSV.")
            }

            val accountId = repository.getOrCreateDefaultAccount().id
            val setupsByName = repository.observeSetups().firstOrNull().orEmpty()
                .associateBy { it.name.lowercase() }
                .toMutableMap()
            val tagsByKey = repository.observeTags().firstOrNull().orEmpty()
                .associateBy { "${it.category.name}:${it.name.lowercase()}" }
                .mapValues { it.value.id }
                .toMutableMap()

            var imported = 0
            var skipped = 0
            records.forEach { record ->
                runCatching {
                    val symbol = record["symbol"]?.trim()?.uppercase().orEmpty()
                    require(symbol.isNotEmpty()) { "missing symbol" }

                    val setupName = record["setup"]?.trim().orEmpty()
                    val setupId: Long? = if (setupName.isEmpty()) {
                        null
                    } else {
                        setupsByName[setupName.lowercase()]?.id ?: run {
                            val newId = repository.saveSetup(SetupEntity(name = setupName))
                            setupsByName[setupName.lowercase()] = SetupEntity(id = newId, name = setupName)
                            newId
                        }
                    }

                    val tagIds = mutableListOf<Long>()
                    record["tags"]?.split(";")?.map { it.trim() }?.filter { it.isNotEmpty() }
                        ?.forEach { token ->
                            val parts = token.split(":", limit = 2)
                            val category = if (parts.size == 2) {
                                runCatching { TagCategory.valueOf(parts[0].trim().uppercase()) }
                                    .getOrDefault(TagCategory.EMOTION)
                            } else {
                                TagCategory.EMOTION
                            }
                            val tagName = if (parts.size == 2) parts[1].trim() else parts[0].trim()
                            if (tagName.isEmpty()) return@forEach
                            val key = "${category.name}:${tagName.lowercase()}"
                            val existingId = tagsByKey[key]
                            if (existingId != null) {
                                tagIds.add(existingId)
                            } else {
                                val createdId = repository.createTag(tagName, category)
                                val resolved = if (createdId > 0) createdId else {
                                    repository.observeTags().firstOrNull().orEmpty()
                                        .firstOrNull {
                                            it.category == category &&
                                                it.name.equals(tagName, ignoreCase = true)
                                        }?.id
                                }
                                if (resolved != null) {
                                    tagsByKey[key] = resolved
                                    tagIds.add(resolved)
                                }
                            }
                        }

                    val status = runCatching {
                        TradeStatus.valueOf(record["status"]?.trim()?.uppercase().orEmpty())
                    }.getOrDefault(TradeStatus.CLOSED)

                    val entity = TradeEntity(
                        accountId = accountId,
                        setupId = setupId,
                        symbol = symbol,
                        assetClass = runCatching {
                            AssetClass.valueOf(record["assetClass"]?.trim()?.uppercase().orEmpty())
                        }.getOrDefault(AssetClass.STOCKS),
                        direction = runCatching {
                            TradeDirection.valueOf(record["direction"]?.trim()?.uppercase().orEmpty())
                        }.getOrDefault(TradeDirection.LONG),
                        status = status,
                        plannedEntry = record.decimalOrNull("plannedEntry"),
                        initialStop = record.decimalOrNull("initialStop"),
                        target = record.decimalOrNull("target"),
                        contractMultiplier = record.decimalOrNull("contractMultiplier")
                            ?: BigDecimal.ONE,
                        conversionRate = record.decimalOrNull("conversionRate") ?: BigDecimal.ONE,
                        fees = record.decimalOrNull("fees") ?: BigDecimal.ZERO,
                        openTime = record["openTime"]?.trim()?.takeIf { it.isNotEmpty() }
                            ?.let { runCatching { Instant.parse(it) }.getOrNull() },
                        closeTime = if (status == TradeStatus.CLOSED) {
                            record["closeTime"]?.trim()?.takeIf { it.isNotEmpty() }
                                ?.let { runCatching { Instant.parse(it) }.getOrNull() }
                        } else {
                            null
                        },
                        timeframe = record["timeframe"]?.trim().orEmpty(),
                        notes = record["notes"]?.trim().orEmpty(),
                        nextTimeLine = record["nextTimeLine"]?.trim().orEmpty(),
                        reviewedAt = record["reviewedAt"]?.trim()?.takeIf { it.isNotEmpty() }
                            ?.let { runCatching { Instant.parse(it) }.getOrNull() },
                    )

                    val executions = mutableListOf<TradeExecutionEntity>()
                    val entryQty = record.decimalOrNull("entryQty")
                    val entryPrice = record.decimalOrNull("entryPrice")
                    if (entryQty != null && entryPrice != null &&
                        entryQty > BigDecimal.ZERO && entryPrice > BigDecimal.ZERO
                    ) {
                        executions.add(
                            TradeExecutionEntity(
                                tradeId = 0L,
                                type = ExecutionType.ENTRY,
                                price = entryPrice,
                                quantity = entryQty,
                            ),
                        )
                    }
                    val exitQty = record.decimalOrNull("exitQty")
                    val exitPrice = record.decimalOrNull("exitPrice")
                    if (exitQty != null && exitPrice != null &&
                        exitQty > BigDecimal.ZERO && exitPrice > BigDecimal.ZERO
                    ) {
                        executions.add(
                            TradeExecutionEntity(
                                tradeId = 0L,
                                type = ExecutionType.EXIT,
                                price = exitPrice,
                                quantity = exitQty,
                            ),
                        )
                    }

                    repository.saveTrade(entity, executions, tagIds)
                    imported++
                }.onFailure { skipped++ }
            }

            val suffix = if (skipped > 0) " ($skipped row(s) skipped)" else ""
            BackupResult(true, "Imported $imported trade(s)$suffix.")
        }.getOrElse { BackupResult(false, "CSV import failed: ${it.message ?: "unknown error"}") }
    }

    private fun Map<String, String>.decimalOrNull(key: String): BigDecimal? =
        this[key]?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { runCatching { BigDecimal(it.replace(",", "")) }.getOrNull() }

    private companion object {
        const val DATABASE_VERSION = 5
        val CSV_HEADER = listOf(
            "symbol", "assetClass", "direction", "status", "timeframe",
            "openTime", "closeTime", "plannedEntry", "initialStop", "target",
            "entryQty", "entryPrice", "exitQty", "exitPrice", "fees",
            "contractMultiplier", "conversionRate", "netPnl", "rMultiple",
            "setup", "tags", "notes", "nextTimeLine", "reviewedAt",
        )
        val MISSED_CSV_HEADER = listOf(
            "symbol", "direction", "setup", "reason", "missedAt",
            "entryPrice", "stopPrice", "targetPrice", "outcome", "note",
            "hypotheticalR",
        )
    }
}
