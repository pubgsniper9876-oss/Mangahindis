package com.example.data

import android.util.Base64
import com.example.model.BotFile
import kotlinx.coroutines.delay
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

sealed class GitHubUploadResult {
    data class Success(
        val owner: String,
        val repo: String,
        val repoUrl: String,
        val secretsUrl: String,
        val actionsUrl: String,
        val permissionsUrl: String,
        val uploadedCount: Int,
    ) : GitHubUploadResult()

    data class Error(val message: String) : GitHubUploadResult()
}

/**
 * Uploads all 14 real bot files (including hidden `.github/workflows/bot.yml`,
 * `.gitignore`, `.env.example`, and `state/.gitkeep`) straight to the user's
 * GitHub repository via GitHub's official REST API.
 *
 * Security: Never logs or persists the user's GitHub Personal Access Token.
 */
object GitHubUploader {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    suspend fun uploadAllFiles(
        rawToken: String,
        rawRepoInput: String,
        files: List<BotFile>,
        onProgress: (current: Int, total: Int, label: String) -> Unit,
    ): GitHubUploadResult {
        val token = rawToken.trim()
        if (token.isEmpty()) {
            return GitHubUploadResult.Error("Pehle GitHub Token paste karo.")
        }
        val cleanRepoInput = rawRepoInput.trim().removeSuffix("/")
        if (cleanRepoInput.isEmpty()) {
            return GitHubUploadResult.Error("Repo naam likho (jaise: mangadub-bot).")
        }
        if (files.isEmpty()) {
            return GitHubUploadResult.Error("Bot files abhi load ho rahi hain, 2 second baad try karo.")
        }

        return try {
            // 1. Identify authenticated GitHub user
            onProgress(0, files.size, "GitHub account check ho raha hai...")
            val userReq = baseRequest("https://api.github.com/user", token).get().build()
            val login = client.newCall(userReq).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 401) {
                    return GitHubUploadResult.Error(
                        "GitHub Token galat ya expire hai. '1. Get Token' se naya token banao."
                    )
                }
                if (!resp.isSuccessful) {
                    return GitHubUploadResult.Error(
                        "GitHub login check fail (${resp.code}). Dobara try karo."
                    )
                }
                JSONObject(body).optString("login").trim()
            }

            if (login.isEmpty()) {
                return GitHubUploadResult.Error("GitHub username nahi mila. Token check karo.")
            }

            val (owner, repo) = if (cleanRepoInput.contains("/")) {
                val parts = cleanRepoInput.split("/", limit = 2)
                parts[0].trim() to parts[1].trim()
            } else {
                login to cleanRepoInput
            }

            if (!Regex("""^[A-Za-z0-9._-]+$""").matches(repo)) {
                return GitHubUploadResult.Error(
                    "Repo naam me space ya special symbol mat rakho (jaise: mangadub-bot)."
                )
            }

            // 2. Check if repo exists; if missing, auto-create a PRIVATE repo!
            val repoCheckUrl = "https://api.github.com/repos/$owner/$repo"
            var repoExists = false
            client.newCall(baseRequest(repoCheckUrl, token).get().build()).execute().use { resp ->
                when (resp.code) {
                    200 -> repoExists = true
                    404 -> repoExists = false
                    403 -> return GitHubUploadResult.Error(
                        "Token ko permission nahi hai. 'repo' aur 'workflow' boxes tick karke naya token banao."
                    )
                    else -> return GitHubUploadResult.Error(
                        "Repo check fail (${resp.code}): internet ya repo name check karo."
                    )
                }
            }

            if (!repoExists) {
                if (!owner.equals(login, ignoreCase = true)) {
                    return GitHubUploadResult.Error(
                        "'$owner/$repo' nahi mila. Sirf repo naam likho (jaise: mangadub-bot), main apne aap bana dunga!"
                    )
                }
                onProgress(0, files.size, "Private repo '$repo' bana raha hoon...")
                val createPayload = JSONObject().apply {
                    put("name", repo)
                    put("description", "Free Tesseract OCR Manga/Manhwa Hinglish Telegram Bot")
                    put("private", true)
                    put("auto_init", true)
                }
                val createReq = baseRequest("https://api.github.com/user/repos", token)
                    .post(createPayload.toString().toRequestBody(jsonMediaType))
                    .build()
                client.newCall(createReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val err = runCatching {
                            JSONObject(resp.body?.string().orEmpty()).optString("message")
                        }.getOrNull()
                        return GitHubUploadResult.Error(
                            "Repo nahi ban paya (${resp.code}): ${err ?: "token me 'repo' tick hai kya check karo."}"
                        )
                    }
                }
                // Give GitHub a short moment to initialize the default branch
                delay(1500)
            }

            // 3. Upload every file cleanly (checking existing SHA so re-uploads update safely)
            val orderedFiles = files.sortedBy { if (it.displayPath.startsWith(".github/")) 1 else 0 }
            orderedFiles.forEachIndexed { idx, file ->
                onProgress(idx + 1, orderedFiles.size, "Upload ho raha hai: ${file.displayPath}")
                val encodedPath = file.displayPath
                    .split("/")
                    .joinToString("/") { segment ->
                        java.net.URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
                    }
                val contentUrl = "https://api.github.com/repos/$owner/$repo/contents/$encodedPath"

                val existingSha = client.newCall(baseRequest(contentUrl, token).get().build())
                    .execute()
                    .use { resp ->
                        if (resp.code == 200) {
                            runCatching {
                                JSONObject(resp.body?.string().orEmpty()).optString("sha")
                            }.getOrNull()?.takeIf { it.isNotBlank() }
                        } else {
                            null
                        }
                    }

                val contentBase64 = Base64.encodeToString(
                    file.content.toByteArray(StandardCharsets.UTF_8),
                    Base64.NO_WRAP,
                )
                val payload = JSONObject().apply {
                    put("message", if (existingSha == null) "Add ${file.displayPath}" else "Update ${file.displayPath}")
                    put("content", contentBase64)
                    if (existingSha != null) {
                        put("sha", existingSha)
                    }
                }

                val putReq = baseRequest(contentUrl, token)
                    .put(payload.toString().toRequestBody(jsonMediaType))
                    .build()

                client.newCall(putReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        val apiMsg = runCatching {
                            JSONObject(resp.body?.string().orEmpty()).optString("message")
                        }.getOrNull().orEmpty()
                        val hint = if (file.displayPath.startsWith(".github/") && resp.code in setOf(403, 404)) {
                            " — Token banate waqt 'workflow' checkbox zaroor tick karo!"
                        } else {
                            ""
                        }
                        return GitHubUploadResult.Error(
                            "'${file.displayPath}' upload fail (${resp.code}): $apiMsg$hint"
                        )
                    }
                }
            }

            val repoUrl = "https://github.com/$owner/$repo"
            GitHubUploadResult.Success(
                owner = owner,
                repo = repo,
                repoUrl = repoUrl,
                secretsUrl = "$repoUrl/settings/secrets/actions",
                actionsUrl = "$repoUrl/actions",
                permissionsUrl = "$repoUrl/settings/actions",
                uploadedCount = orderedFiles.size,
            )
        } catch (e: Exception) {
            GitHubUploadResult.Error("Internet ya GitHub error: ${e.message ?: "Unknown error"}")
        }
    }

    private fun baseRequest(url: String, token: String): Request.Builder {
        return Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
            .header("User-Agent", "MangaDubBot-Android")
    }
}
