package com.example.data.drive

import android.content.Context
import com.example.data.db.KnowledgeTripleEntity
import com.example.data.db.MemoryBankEntryEntity
import com.example.data.db.SourceDocumentEntity
import com.example.data.settings.TabulaSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class DriveQuotaInfo(
    val accountEmail: String,
    val usageBytes: Long,
    val limitBytes: Long
)

data class DriveFileInfo(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val modifiedTime: String
)

data class ParsedMemoryBankSnapshot(
    val exportedAt: Long,
    val memories: List<MemoryBankEntryEntity>,
    val triples: List<KnowledgeTripleEntity>,
    val documents: List<SourceDocumentEntity>
)

class GoogleDriveMemoryClient(private val context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun localBackupFile(): File {
        val baseDir = File(context.filesDir, "memory_banks").apply { mkdirs() }
        val resolved = File(baseDir, FILE_NAME).canonicalFile
        require(resolved.path.startsWith(baseDir.canonicalPath + File.separator)) {
            "Invalid backup path"
        }
        return resolved
    }

    fun hasDeviceBackup(): Boolean = localBackupFile().exists()

    fun getDeviceBackupSizeBytes(): Long = if (hasDeviceBackup()) localBackupFile().length() else 0L

    suspend fun saveSnapshotToDevice(jsonPayload: String): Long = withContext(Dispatchers.IO) {
        val file = localBackupFile()
        file.writeText(jsonPayload, Charsets.UTF_8)
        System.currentTimeMillis()
    }

    suspend fun readSnapshotFromDevice(): String? = withContext(Dispatchers.IO) {
        val file = localBackupFile()
        if (!file.exists()) null else file.readText(Charsets.UTF_8)
    }

    suspend fun fetchDriveQuota(accessToken: String): Result<DriveQuotaInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/about?fields=storageQuota,user(emailAddress)")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Drive API ${response.code}: ${extractGoogleError(body)}")
                }
                val json = JSONObject(body)
                val email = json.optJSONObject("user")?.optString("emailAddress").orEmpty()
                val quota = json.optJSONObject("storageQuota")
                val usage = quota?.optString("usage")?.toLongOrNull() ?: 0L
                val limit = quota?.optString("limit")?.toLongOrNull() ?: 0L
                DriveQuotaInfo(accountEmail = email, usageBytes = usage, limitBytes = limit)
            }
        }
    }

    suspend fun findMemoryBankFile(accessToken: String): Result<DriveFileInfo?> = withContext(Dispatchers.IO) {
        runCatching {
            val query = URLEncoder.encode("name = '$FILE_NAME' and trashed = false", "UTF-8")
            val url = "https://www.googleapis.com/drive/v3/files?q=$query&spaces=drive&fields=files(id,name,size,modifiedTime)&pageSize=1"
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Drive query ${response.code}: ${extractGoogleError(body)}")
                }
                val files = JSONObject(body).optJSONArray("files") ?: return@runCatching null
                if (files.length() == 0) return@runCatching null
                val f = files.getJSONObject(0)
                DriveFileInfo(
                    id = f.getString("id"),
                    name = f.optString("name", FILE_NAME),
                    sizeBytes = f.optString("size").toLongOrNull() ?: 0L,
                    modifiedTime = f.optString("modifiedTime")
                )
            }
        }
    }

    suspend fun uploadMemoryBank(
        accessToken: String,
        knownFileId: String?,
        jsonPayload: String
    ): Result<DriveFileInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val targetId = knownFileId?.takeIf { it.isNotBlank() }
                ?: findMemoryBankFile(accessToken).getOrNull()?.id

            val request = if (targetId != null) {
                Request.Builder()
                    .url("https://www.googleapis.com/upload/drive/v3/files/$targetId?uploadType=media&fields=id,name,size,modifiedTime")
                    .header("Authorization", "Bearer $accessToken")
                    .patch(jsonPayload.toRequestBody(jsonMediaType))
                    .build()
            } else {
                val metadata = JSONObject()
                    .put("name", FILE_NAME)
                    .put("mimeType", "application/json")
                    .put("description", "Tabula Non-LLM Symbolic AI Memory Bank & Knowledge Graph")
                    .toString()

                val multipart = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addPart(metadata.toRequestBody(jsonMediaType))
                    .addPart(jsonPayload.toRequestBody(jsonMediaType))
                    .build()

                Request.Builder()
                    .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,size,modifiedTime")
                    .header("Authorization", "Bearer $accessToken")
                    .post(multipart)
                    .build()
            }

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Drive upload ${response.code}: ${extractGoogleError(body)}")
                }
                val f = JSONObject(body)
                DriveFileInfo(
                    id = f.getString("id"),
                    name = f.optString("name", FILE_NAME),
                    sizeBytes = f.optString("size").toLongOrNull() ?: jsonPayload.toByteArray().size.toLong(),
                    modifiedTime = f.optString("modifiedTime")
                )
            }
        }
    }

    suspend fun downloadMemoryBank(accessToken: String, fileId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("Drive download ${response.code}: ${extractGoogleError(body)}")
                }
                body
            }
        }
    }

    fun serializeSnapshot(
        settings: TabulaSettings,
        memories: List<MemoryBankEntryEntity>,
        triples: List<KnowledgeTripleEntity>,
        documents: List<SourceDocumentEntity>
    ): String {
        val root = JSONObject()
        root.put("schemaVersion", 1)
        root.put("exportedAt", System.currentTimeMillis())

        val paramsJson = JSONObject()
            .put("capacityPreset", settings.capacityPreset.name)
            .put("maxTriplesCapacity", settings.maxTriplesCapacity)
            .put("maxDocumentsCapacity", settings.maxDocumentsCapacity)
            .put("inferenceHops", settings.inferenceHops)
            .put("crawlDepth", settings.crawlDepth)
            .put("memoryBankLimit", settings.memoryBankLimit)
        root.put("parameters", paramsJson)

        val memArray = JSONArray()
        for (m in memories) {
            memArray.put(
                JSONObject()
                    .put("memoryKey", m.memoryKey)
                    .put("title", m.title)
                    .put("content", m.content)
                    .put("tags", m.tags)
                    .put("category", m.category)
                    .put("importanceScore", m.importanceScore.toDouble())
                    .put("pinned", m.pinned)
                    .put("sourceUrl", m.sourceUrl)
                    .put("retainedTarget", m.retainedTarget)
                    .put("recallCount", m.recallCount)
                    .put("createdAt", m.createdAt)
                    .put("lastRecalledAt", m.lastRecalledAt)
            )
        }
        root.put("memory_bank", memArray)

        val tripleArray = JSONArray()
        for (t in triples) {
            tripleArray.put(
                JSONObject()
                    .put("subject", t.subjectDisplay)
                    .put("predicate", t.predicate)
                    .put("object", t.objectDisplay)
                    .put("confidence", t.confidence.toDouble())
                    .put("reinforcementCount", t.reinforcementCount)
                    .put("sourceType", t.sourceType)
                    .put("sourceUrl", t.sourceUrl)
                    .put("sourceTitle", t.sourceTitle)
                    .put("evidenceSentence", t.evidenceSentence)
            )
        }
        root.put("triples", tripleArray)

        val docArray = JSONArray()
        for (d in documents) {
            docArray.put(
                JSONObject()
                    .put("url", d.url)
                    .put("title", d.title)
                    .put("domain", d.domain)
                    .put("cleanText", d.cleanText)
                    .put("extractedTriplesCount", d.extractedTriplesCount)
                    .put("outboundLinksCount", d.outboundLinksCount)
                    .put("fetchedAt", d.fetchedAt)
            )
        }
        root.put("documents", docArray)

        return root.toString(2)
    }

    fun parseSnapshot(rawJson: String): ParsedMemoryBankSnapshot {
        val root = JSONObject(rawJson)
        val exportedAt = root.optLong("exportedAt", System.currentTimeMillis())

        val memList = mutableListOf<MemoryBankEntryEntity>()
        val memArr = root.optJSONArray("memory_bank") ?: JSONArray()
        for (i in 0 until memArr.length()) {
            val o = memArr.getJSONObject(i)
            memList += MemoryBankEntryEntity(
                memoryKey = o.getString("memoryKey"),
                title = o.getString("title"),
                content = o.getString("content"),
                tags = o.optString("tags"),
                category = o.optString("category", MemoryBankEntryEntity.CATEGORY_CORE_FACT),
                importanceScore = o.optDouble("importanceScore", 0.75).toFloat(),
                pinned = o.optBoolean("pinned", false),
                sourceUrl = o.optString("sourceUrl"),
                retainedTarget = o.optString("retainedTarget", MemoryBankEntryEntity.TARGET_BOTH),
                recallCount = o.optInt("recallCount", 0),
                createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                lastRecalledAt = o.optLong("lastRecalledAt", System.currentTimeMillis())
            )
        }

        val tripleList = mutableListOf<KnowledgeTripleEntity>()
        val tArr = root.optJSONArray("triples") ?: JSONArray()
        for (i in 0 until tArr.length()) {
            val o = tArr.getJSONObject(i)
            val s = o.getString("subject")
            val p = o.getString("predicate")
            val obj = o.getString("object")
            tripleList += KnowledgeTripleEntity(
                subjectKey = s.lowercase().trim(),
                subjectDisplay = s,
                predicate = p,
                objectKey = obj.lowercase().trim(),
                objectDisplay = obj,
                confidence = o.optDouble("confidence", 0.75).toFloat(),
                reinforcementCount = o.optInt("reinforcementCount", 1),
                sourceType = o.optString("sourceType", KnowledgeTripleEntity.SOURCE_WEB_SCRAPE),
                sourceUrl = o.optString("sourceUrl"),
                sourceTitle = o.optString("sourceTitle"),
                evidenceSentence = o.optString("evidenceSentence")
            )
        }

        val docList = mutableListOf<SourceDocumentEntity>()
        val dArr = root.optJSONArray("documents") ?: JSONArray()
        for (i in 0 until dArr.length()) {
            val o = dArr.getJSONObject(i)
            docList += SourceDocumentEntity(
                url = o.getString("url"),
                title = o.getString("title"),
                domain = o.optString("domain", "web"),
                cleanText = o.optString("cleanText"),
                extractedTriplesCount = o.optInt("extractedTriplesCount", 0),
                outboundLinksCount = o.optInt("outboundLinksCount", 0),
                fetchedAt = o.optLong("fetchedAt", System.currentTimeMillis())
            )
        }

        return ParsedMemoryBankSnapshot(
            exportedAt = exportedAt,
            memories = memList,
            triples = tripleList,
            documents = docList
        )
    }

    private fun extractGoogleError(body: String): String {
        return try {
            JSONObject(body).optJSONObject("error")?.optString("message")
                ?.ifBlank { body.take(120) } ?: body.take(120)
        } catch (_: Exception) {
            body.take(120).ifBlank { "Request failed" }
        }
    }

    companion object {
        const val FILE_NAME = "tabula_memory_bank.json"
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
    }
}
